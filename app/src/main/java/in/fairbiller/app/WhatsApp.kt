package `in`.fairbiller.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

// Text only: WhatsApp has no reliable way to open a number's chat with a file attached.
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
