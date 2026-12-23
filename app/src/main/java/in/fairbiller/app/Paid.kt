package `in`.fairbiller.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

@Composable fun Receipt(c: Counter, b: Bill) {
    val doc = remember(b) { Document.Receipt(b) }
    val save = savePdf(c,doc)
    val share = sharePdf(c,doc)
    val ctx = LocalContext.current
    FlowPage(bottom={ if(c.newReceipt) Footer {
        BigAction("Next customer",Icons.AutoMirrored.Rounded.ArrowForward) { c.showNewBill() }
    } }) {
        Column(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Check,null,Modifier.clip(CircleShape).background(Green).padding(16.dp).size(56.dp),tint=White)
            Spacer(Modifier.height(10.dp))
            Text("Paid",style=titleStyle,color=Green)
            Amount(money(b.sale.total),Modifier.fillMaxWidth(),max=56)
        }
        // One tap when the number is known. Otherwise ask for it first.
        Action("Share on WhatsApp",Icons.AutoMirrored.Rounded.Chat,Modifier.fillMaxWidth().heightIn(min=68.dp),outline=true) {
            if(whatsAppNumber(b.sale.phone)!=null) sendBill(ctx,c,b) else c.sheet=Sheet.WHATSAPP
        }
        val pdf: @Composable (Modifier) -> Unit = { mod ->
            Action("Share PDF",Icons.Rounded.Share,mod,outline=true,click=share)
            Action("Save PDF",Icons.Rounded.Download,mod,outline=true,click=save)
        }
        if(compactLayout()) pdf(Modifier.fillMaxWidth()) else HRow { pdf(Modifier.weight(1f)) }
        Panel {
            Text("Bill "+b.code,style=h3)
            Column {
                Hint(b.date.format(dateFmt)+"  ·  "+b.time.format(timeFmt))
                Hint(listOf(b.payment,b.bank?.label.orEmpty(),b.bank?.upi.orEmpty()).filter(String::isNotBlank).joinToString("  ·  "))
                listOf(listOf(b.stall,b.event),listOf(b.sale.customer,b.sale.phone)).forEach { part ->
                    val text=part.filter(String::isNotBlank).joinToString("  ·  ")
                    if(text.isNotEmpty()) Hint(text)
                }
            }
            TearLine()
            ReceiptLines(b.sale)
            if(b.sale.saved>0) {
                TearLine()
                Amounts(b.sale)
            }
        }
        if(whatsAppNumber(b.sale.phone)!=null) {
            val more: @Composable (Modifier) -> Unit = { mod ->
                TextButton({sendText(ctx,c,b)},mod.heightIn(min=56.dp)) { Text("Send as text",fontWeight=Bold) }
                TextButton({c.sheet=Sheet.WHATSAPP},mod.heightIn(min=56.dp)) { Text("Change number",fontWeight=Bold) }
            }
            if(compactLayout()) more(Modifier.fillMaxWidth()) else HRow { more(Modifier.weight(1f)) }
        }
    }
}

@Composable fun WhatsAppForm(c: Counter) {
    val bill=c.activeBill ?: return
    val ctx=LocalContext.current
    var phone by rememberSaveable { mutableStateOf(bill.sale.phone) }
    val valid=whatsAppNumber(phone)!=null
    fun send() { if(valid && !c.busy) c.setPhone(bill,phone) { sendBill(ctx,c,it) } }
    SheetHeading("Customer's number",c)
    Field(phone,"Mobile number",type=KeyboardType.Phone,limit=24,auto=true,onDone=::send) { phone=it }
    Hint(if(phone.count(Char::isDigit)>=10 && !valid) "Check this number." else "WhatsApp opens with the bill ready. You tap Send.",
        color=if(phone.count(Char::isDigit)>=10 && !valid) Red else Muted)
    BigAction("Open WhatsApp",Icons.AutoMirrored.Rounded.Chat,enabled=valid && !c.busy,click=::send)
}
