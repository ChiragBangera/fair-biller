package `in`.fairbiller.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val PHOTO_SIZE = 640
private val photoCache = LruCache<String, ImageBitmap>(40)

private fun photoFile(ctx: Context, name: String) = File(File(ctx.filesDir, "photos"), name)
fun deletePhoto(ctx: Context, name: String?) {
    if (name == null) return
    photoCache.remove(name)
    photoFile(ctx, name).delete()
}

// Shrink the picture, turn it upright and keep a private copy. The original is left alone.
fun keepPhoto(ctx: Context, source: Uri): String {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    fun open() = checkNotNull(ctx.contentResolver.openInputStream(source))
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    val shortest = minOf(bounds.outWidth, bounds.outHeight)
    check(shortest > 0)
    var sample = 1
    while (shortest / (sample * 2) >= PHOTO_SIZE) sample *= 2
    val raw = checkNotNull(open().use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    })
    val turn = when (runCatching { open().use { ExifInterface(it) }
        .getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) }.getOrDefault(0)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    val scale = minOf(1f, PHOTO_SIZE.toFloat() / minOf(raw.width, raw.height))
    val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height,
        Matrix().apply { postScale(scale, scale); postRotate(turn) }, true)
    val name = UUID.randomUUID().toString() + ".jpg"
    val file = photoFile(ctx, name).apply { parentFile!!.mkdirs() }
    file.outputStream().use { check(upright.compress(Bitmap.CompressFormat.JPEG, 85, it)) }
    return name
}

// A missing or damaged picture gives null, and the item falls back to its name.
@Composable fun rememberPhoto(name: String?): ImageBitmap? {
    val ctx = LocalContext.current
    val photo = produceState(name?.let(photoCache::get), name) {
        value = name?.let { photoCache.get(it) ?: withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(photoFile(ctx, it).path)?.asImageBitmap() }.getOrNull()
        }?.also { image -> photoCache.put(it, image) } }
    }
    return photo.value
}

class PhotoSource(val take: () -> Unit, val pick: () -> Unit)

@Composable fun rememberPhotoSource(c: Counter, use: (String) -> Unit): PhotoSource {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(use)
    var pending by rememberSaveable { mutableStateOf("") }
    fun keep(uri: Uri, after: () -> Unit = {}) {
        scope.launch {
            try { latest(withContext(Dispatchers.IO) { keepPhoto(ctx, uri) }) }
            catch (_: Exception) { c.toast("Could not use that photo. Try another one.") }
            finally { after() }
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val shot = File(File(ctx.cacheDir, "camera"), pending)
        if (taken && pending.isNotEmpty()) keep(Uri.fromFile(shot)) { shot.delete() } else shot.delete()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) keep(uri)
    }
    return PhotoSource(take = {
        try {
            pending = UUID.randomUUID().toString() + ".jpg"
            val shot = File(File(ctx.cacheDir, "camera").apply { mkdirs() }, pending)
            camera.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".files", shot))
        } catch (_: Exception) { c.toast("Could not open the camera.") }
    }, pick = {
        try { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        catch (_: Exception) { c.toast("Could not open your photos.") }
    })
}
