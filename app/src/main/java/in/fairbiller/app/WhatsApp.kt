package `in`.fairbiller.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The PDF, on the customer's own chat. "jid" is WhatsApp's name for a chat. It is not a documented setting:
// if WhatsApp does not know the number, it may show its list instead, and Send as text still opens the chat.
fun whatsAppPdf(bill: Bill, uri: Uri): Intent {
    val number = requireNotNull(whatsAppNumber(bill.sale.phone))
    return pdfShare(uri).putExtra("jid", "$number@s.whatsapp.net").putExtra(Intent.EXTRA_TEXT, bill.caption())
}

// Words only. This opens a chat with any number.
fun whatsAppMessage(bill: Bill): Intent {
    val number = requireNotNull(whatsAppNumber(bill.sale.phone))
    val uri = Uri.Builder().scheme("https").authority("wa.me").appendPath(number)
        .appendQueryParameter("text", bill.receiptText()).build()
    return Intent(Intent.ACTION_VIEW, uri)
}

// Without WhatsApp, the same words can still go by SMS or any other app.
fun shareText(bill: Bill): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, bill.receiptText(marks = false))
}

fun appShareIntent(): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_SUBJECT, "Fair Biller")
    putExtra(Intent.EXTRA_TEXT, appShareMessage())
}

// The phone's own share list sends the link; the app itself needs no internet permission for it.
fun shareApp(ctx: Context): Boolean = try {
    ctx.startActivity(Intent.createChooser(appShareIntent(), "Share Fair Biller"))
    true
} catch (_: Exception) { false }

fun sendText(ctx: Context, c: Counter, bill: Bill) = openWhatsApp(ctx, c, whatsAppMessage(bill), shareText(bill))

fun sendBill(ctx: Context, c: Counter, bill: Bill) {
    // A second tap while the PDF is being made must not open WhatsApp twice.
    if (c.sending) return
    c.sending = true
    c.viewModelScope.launch {
        try {
            val uri = withContext(Dispatchers.IO) { pdfUri(ctx, savedPdf(ctx, Document.Receipt(bill))) }
            openWhatsApp(ctx, c, whatsAppPdf(bill, uri), pdfShare(uri))
        } catch (_: Exception) {
            c.toast("Could not make the PDF. Try Send as text.")
        } finally {
            c.sending = false
        }
    }
}

// Only open a composer or chat. Never submit a message or hand the customer's details to a browser.
fun openWhatsApp(ctx: Context, c: Counter, intent: Intent, fallback: Intent): Boolean {
    for (target in listOf("com.whatsapp", "com.whatsapp.w4b")) {
        try {
            ctx.startActivity(Intent(intent).setPackage(target))
            return true
        } catch (_: ActivityNotFoundException) {
            // Try the other WhatsApp edition.
        } catch (_: SecurityException) {
            // Locked or restricted. Try the other edition, then the share list.
        }
    }
    try {
        ctx.startActivity(Intent.createChooser(fallback, "Share bill"))
        c.toast("WhatsApp is not on this phone. Choose another app.")
        return true
    } catch (_: Exception) {
        c.toast("Could not open an app to share this bill.")
    }
    return false
}
