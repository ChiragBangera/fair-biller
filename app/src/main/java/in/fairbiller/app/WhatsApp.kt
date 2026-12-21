package `in`.fairbiller.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri

fun whatsAppMessage(bill: Bill): Intent {
    val number = requireNotNull(whatsAppNumber(bill.sale.phone))
    val uri = Uri.Builder().scheme("https").authority("wa.me").appendPath(number)
        .appendQueryParameter("text", bill.receiptText()).build()
    return Intent(Intent.ACTION_VIEW, uri)
}

// Ask WhatsApp to open the customer's chat with the bill attached. If the number is not in the
// phone's contacts, WhatsApp falls back to its own chat picker.
fun whatsAppPdfShare(uri: Uri, phone: String): Intent {
    val number = requireNotNull(whatsAppNumber(phone)) { "Enter a valid mobile number" }
    return Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra("jid", number + "@s.whatsapp.net")
        clipData = ClipData.newRawUri("Bill PDF", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

// Without WhatsApp, the same words can still go by SMS or any other app.
fun shareText(bill: Bill): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, bill.receiptText())
}

fun sendBill(ctx: Context, c: Counter, bill: Bill) = openWhatsApp(ctx, c, whatsAppMessage(bill), shareText(bill))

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
