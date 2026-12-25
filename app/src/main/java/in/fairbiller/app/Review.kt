package `in`.fairbiller.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

@Composable private fun BillLine(c: Counter, index: Int, line: Line) {
    HRow(Modifier.clickable(onClickLabel="Change "+line.name,role=Role.Button) { c.edit(index) }
        .heightIn(min=72.dp).padding(horizontal=14.dp,vertical=8.dp).testTag("line-$index")) {
        val amount=if(line.valid) money(line.subtotal) else "—"
        val below=compactLayout()
        ColorMark(c.setup.items.firstOrNull {it.name==line.name})
        Column(Modifier.weight(1f)) {
            Text(line.name,style=h3)
            if(line.qty>1) Hint(line.qty.toString()+" × "+money(line.price))
            // With large text the amount goes under the name, so neither is broken up.
            if(below) Text(amount,style=h3,color=Green)
        }
        if(!below) Text(amount,style=h3,textAlign=TextAlign.End)
        Icon(Icons.Rounded.Edit,null,Modifier.size(22.dp),tint=Muted)
    }
}

// What is being bought, how much, and two ways to pay. Everything else is optional and stays small.
@Composable fun Review(c: Counter) {
    val sale = c.draft
    val editing = c.editingBill
    LaunchedEffect(Unit) { if(editing==null) c.preparePayment() }
    val ready=sale.valid && !c.busy
    val sideBySide=LocalConfiguration.current.screenHeightDp<760
    FlowPage(bottom={
        Footer {
            UndoBar(c,onlyRemovals=editing==null)
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants=true) { liveRegion=LiveRegionMode.Polite },
                horizontalAlignment=Alignment.CenterHorizontally) {
                if(!sale.valid) Hint(if(sale.lines.isEmpty()) "Add at least one item." else "The discount is more than the bill.",color=Red)
                else if(sale.saved>0) Hint(money(sale.gross)+" − "+money(sale.saved)+" off",color=Green)
                Amount(if(sale.valid) money(sale.total) else "—",Modifier.fillMaxWidth())
            }
            if(editing!=null) BigAction("Save changes",Icons.Rounded.Check,enabled=ready) { c.saveBillEdit() }
            else if(sale.valid && sale.total==0L) BigAction("Save bill",Icons.Rounded.Check,enabled=ready) { c.record(null) }
            else {
                val buttons: @Composable (Modifier) -> Unit = { mod ->
                    BigAction("Cash",Icons.Rounded.Payments,mod,enabled=ready,cash=true) { c.page=Page.CASH }
                    BigAction("QR",Icons.Rounded.QrCode2,mod,enabled=ready) {
                        if(c.payBank==null) c.editBank() else c.page=Page.QR
                    }
                }
                if(sideBySide) HRow { buttons(Modifier.weight(1f)) } else buttons(Modifier.fillMaxWidth())
            }
        }
    }) {
        if(editing!=null) {
            Panel {
                Text("Bill "+editing.code,style=h3)
                Action("Event  ·  "+c.editEvent.ifBlank { "No event" },Icons.Rounded.Storefront,
                    Modifier.fillMaxWidth().testTag("edit-event"),outline=true) { c.sheet=Sheet.BILL_EVENT }
                if(sale.valid && sale.total>0L) {
                    Text("Payment",style=h3)
                    Surface(color=Paper,shape=controlShape) {
                        Box(Modifier.padding(4.dp)) {
                            SwitchBar(listOf("Cash","UPI"),c.editPay) { method -> c.chooseEditPay(method) }
                        }
                    }
                } else if(sale.valid) Hint("Free bill — no payment.")
            }
        }
        Surface(shape=corners,color=White) {
            Column {
                sale.lines.forEachIndexed { index, line ->
                    if(index>0) HorizontalDivider(color=Hairline)
                    BillLine(c,index,line)
                }
            }
        }
        if(editing!=null) Action("Add items",Icons.Rounded.Add,Modifier.fillMaxWidth(),outline=true) { c.page=Page.SHOP }
        val extras: @Composable (Modifier) -> Unit = { mod ->
            Action(if(sale.discount.value>0) "−"+sale.discount.label() else "Discount",Icons.Rounded.LocalOffer,
                mod.testTag("discount-button"),outline=true) { c.sheet=Sheet.DISCOUNT }
            Action(sale.customer.ifBlank { sale.phone }.ifBlank { "Customer" },Icons.Rounded.Person,
                mod.testTag("customer-button"),outline=true) { c.sheet=Sheet.CUSTOMER }
        }
        if(compactLayout()) extras(Modifier.fillMaxWidth()) else HRow { extras(Modifier.weight(1f)) }
    }
}

@Composable fun BillEventForm(c: Counter) {
    c.editingBill ?: return
    SheetHeading("Event",c)
    val options=(listOf("")+allEventNames(c.setup.events+listOf(c.editEvent),c.bills)).distinct()
    options.forEach { name ->
        Choice(name.ifBlank { "No event" },c.editEvent==name) {
            c.updateEditEvent(name)
            c.sheet=null
        }
    }
}

@Composable fun DiscardEditSheet(c: Counter) {
    val bill=c.editingBill ?: return
    SheetHeading("Discard changes?",c)
    Text("Your changes to bill "+bill.code+" will be lost.")
    Action("Discard changes",Icons.Rounded.DeleteOutline,Modifier.fillMaxWidth().heightIn(min=68.dp),danger=true) {
        c.discardEdit()
    }
    Action("Keep editing",modifier=Modifier.fillMaxWidth(),outline=true) { c.back() }
}

@Composable fun CustomerForm(c: Counter) {
    val sale=c.draft
    SheetHeading("Customer",c)
    Field(sale.phone,"Mobile number",type=KeyboardType.Phone,limit=24,auto=sale.phone.isEmpty()) {
        c.draft=c.draft.copy(phone=it)
    }
    if(sale.phone.length>=10 && whatsAppNumber(sale.phone)==null) Hint("Check this number.",color=Red)
    Field(sale.customer,"Name") { c.draft=c.draft.copy(customer=it) }
    BigAction("Done",Icons.Rounded.Check) { c.sheet=null }
    if(sale.phone.isNotBlank() || sale.customer.isNotBlank()) TextButton({
        c.draft=c.draft.copy(customer="",phone=""); c.sheet=null
    },Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text("Remove customer",color=Red,fontWeight=Bold) }
}
