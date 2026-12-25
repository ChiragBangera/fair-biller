package `in`.fairbiller.app

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LATEST = "https://api.github.com/repos/ChiragBangera/fair-biller/releases/latest"
private const val DOWNLOADS = "https://github.com/ChiragBangera/fair-biller/releases/download/"
private const val DAY = 86_400_000L
private const val MAX_APK = 100_000_000L

data class Release(val version: String, val url: String, val size: Long, val sha256: String)

// Anything unexpected means no update. The app must never offer a file from somewhere else.
fun readRelease(json: String): Release? = runCatching {
    val root = JsonParser.parseString(json).asJsonObject
    if (listOf("draft","prerelease").any { root.get(it)?.asBoolean == true }) return null
    val version = root.get("tag_name").asString.removePrefix("v")
    val apk = root.getAsJsonArray("assets").map { it.asJsonObject }.single { it.get("name").asString.endsWith(".apk") }
    Release(version,apk.get("browser_download_url").asString,apk.get("size").asLong,
        apk.get("digest").asString.removePrefix("sha256:")).takeIf {
        version.matches(Regex("[0-9]+([.][0-9]+){0,3}")) && it.url.startsWith(DOWNLOADS) &&
            it.sha256.matches(Regex("[0-9a-f]{64}")) && it.size in 1..MAX_APK
    }
}.getOrNull()

fun isNewer(version: String, current: String): Boolean {
    fun parts(text: String) = text.split('.').map { it.toIntOrNull() ?: 0 }
    val a = parts(version)
    val b = parts(current)
    for (i in 0 until maxOf(a.size,b.size)) {
        val difference = (a.getOrElse(i) { 0 }).compareTo(b.getOrElse(i) { 0 })
        if (difference != 0) return difference > 0
    }
    return false
}
fun checkDue(last: Long, now: Long) = now - last >= DAY || now < last

class Updates(private val app: Application, private val scope: CoroutineScope) {
    private val saved = app.getSharedPreferences("updates",Context.MODE_PRIVATE)
    private val folder = File(app.cacheDir,"updates")
    private val installed = app.packageManager.getPackageInfo(app.packageName,0)
    val current = installed.versionName.orEmpty()
    var release by mutableStateOf<Release?>(null)
        private set
    var later by mutableStateOf(false)
        private set
    var progress by mutableStateOf<Int?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var problem by mutableStateOf("")
        private set
    var checked by mutableStateOf(false)
        private set

    // Set while Android asks whether this app may install updates.
    private var waiting = false

    // Quiet when offline. A found update is remembered until it is installed.
    fun onOpen() {
        if (waiting && !needsPermission) {
            // Back from allowing it, so carry on without a second tap.
            waiting = false
            update()
            return
        }
        val now = System.currentTimeMillis()
        if (release == null) saved.getString("release",null)?.let(::found)
        later = !checkDue(saved.getLong("later",0),now)
        if (checkDue(saved.getLong("checked",0),now)) check(quiet=true)
    }
    fun check(quiet: Boolean = false) {
        if (checking || progress != null) return
        checking = true
        problem = ""
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) {
                    open(LATEST).run { try { inputStream.bufferedReader().readText() } finally { disconnect() } }
                }
                if (readRelease(answer) == null) throw IOException("Unexpected answer")
                saved.edit { putLong("checked",System.currentTimeMillis()); putString("release",answer) }
                found(answer)
                checked = true
            } catch (_: IOException) {
                if (!quiet) problem = "Could not check. See if the internet is on."
            } finally { checking = false }
        }
    }
    fun found(answer: String) { release = readRelease(answer)?.takeIf { isNewer(it.version,current) } }
    fun notNow() {
        saved.edit { putLong("later",System.currentTimeMillis()) }
        later = true
    }
    fun update() {
        val wanted = release ?: return
        if (progress != null) return
        progress = 0
        problem = ""
        scope.launch {
            try {
                val apk = withContext(Dispatchers.IO) { fetch(wanted) }
                waiting = needsPermission
                app.startActivity(Intent(Intent.ACTION_VIEW)
                    .setDataAndType(FileProvider.getUriForFile(app,app.packageName+".files",apk),"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: IOException) {
                problem = "Could not download. See if the internet is on, then try again."
            } catch (_: Exception) {
                problem = "This update could not be opened. Your bills are safe."
            } finally { progress = null }
        }
    }
    val needsPermission get() = !app.packageManager.canRequestPackageInstalls()

    private fun open(address: String) = (URL(address).openConnection() as HttpsURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 15_000
        // The default would name the phone's model.
        setRequestProperty("User-Agent","FairBiller")
    }
    private suspend fun fetch(wanted: Release): File {
        val apk = File(folder.apply { mkdirs() },"Fair-Biller-"+wanted.version+".apk")
        folder.listFiles()?.filter { it != apk }?.forEach(File::delete)
        if (!apk.exists() || hash(apk) != wanted.sha256) {
            apk.delete()
            val part = File(folder,"download.part")
            val connection = open(wanted.url)
            try {
                connection.inputStream.use { input -> part.outputStream().use { output ->
                    val buffer = ByteArray(32_768)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > wanted.size) throw IOException("Too large")
                        output.write(buffer,0,count)
                        progress = (total * 100 / wanted.size).toInt()
                        currentCoroutineContext().ensureActive()
                    }
                } }
            } finally { connection.disconnect() }
            if (hash(part) != wanted.sha256 || !part.renameTo(apk)) { part.delete(); throw IOException("Damaged download") }
        }
        // Android also refuses any update that is not signed with this app's own key.
        val info = app.packageManager.getPackageArchiveInfo(apk.path,0)
        if (info == null || info.packageName != app.packageName ||
            PackageInfoCompat.getLongVersionCode(info) <= PackageInfoCompat.getLongVersionCode(installed))
            throw IllegalStateException("Not an update for this app")
        return apk
    }
    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32_768)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer,0,count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

// Shown on Sell between customers, never during a sale.
fun showsUpdate(c: Counter) = c.updates.release != null && !c.updates.later && !c.editing && !c.searching && c.draft == Sale()
@Composable fun UpdateNotice(updates: Updates) {
    val release = updates.release ?: return
    Surface(Modifier.fillMaxWidth(),shape=corners,color=Mint,contentColor=Ink) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            HRow {
                if (!oneColumn()) Icon(Icons.Rounded.SystemUpdate,null,
                    Modifier.clip(CircleShape).background(Green).padding(10.dp).size(28.dp),tint=White)
                Column(Modifier.weight(1f)) {
                    Text("Update ready",style=h3)
                    Hint("Version "+release.version+". Your items and bills stay.",color=Ink)
                }
            }
            UpdateSteps(updates) { mod ->
                Action("Later",modifier=mod,outline=true,click=updates::notNow)
            }
        }
    }
}
@Composable private fun UpdateSteps(updates: Updates, extra: @Composable ((Modifier) -> Unit)? = null) {
    val progress = updates.progress
    if (progress != null) {
        LinearProgressIndicator({progress/100f},Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)),
            color=Green,trackColor=White,drawStopIndicator={})
        Text("Downloading  $progress%",fontWeight=Bold,color=Green)
        return
    }
    if (updates.problem.isNotEmpty()) Hint(updates.problem,Modifier.semantics { liveRegion=LiveRegionMode.Polite },color=Red)
    else if (updates.needsPermission) Hint("First time only: tap Settings, turn on “Allow from this source”, then go back.",color=Ink)
    val update: @Composable (Modifier) -> Unit = { mod ->
        Action("Update",Icons.Rounded.Download,mod,click=updates::update)
    }
    if (extra == null) update(Modifier.fillMaxWidth())
    else if (compactLayout()) { update(Modifier.fillMaxWidth()); extra(Modifier.fillMaxWidth()) }
    else HRow { extra(Modifier.weight(1f)); update(Modifier.weight(1f)) }
}
@Composable fun UpdateSettings(c: Counter) {
    val updates = c.updates
    val ctx = LocalContext.current
    val release = updates.release
    Panel {
        HRow {
            Icon(Icons.Rounded.SystemUpdate,null,Modifier.size(30.dp),tint=Green)
            Column(Modifier.weight(1f)) {
                Text(if (release != null) "Update ready" else "App version",style=h3)
                Hint(when {
                    release != null -> "Version "+release.version+". You have "+updates.current+"."
                    updates.checked -> updates.current+"  ·  This is the newest"
                    else -> updates.current
                })
            }
        }
        if (release != null) UpdateSteps(updates)
        else {
            if (updates.problem.isNotEmpty()) Hint(updates.problem,color=Red)
            Action(if (updates.checking) "Checking…" else "Check for update",Icons.Rounded.Refresh,Modifier.fillMaxWidth(),
                enabled=!updates.checking,outline=true) { updates.check() }
        }
        Action("Share app",Icons.Rounded.Share,Modifier.fillMaxWidth(),outline=true) { shareApp(ctx) }
    }
}
