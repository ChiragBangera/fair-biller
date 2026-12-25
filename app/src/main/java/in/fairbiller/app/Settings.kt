package `in`.fairbiller.app

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*

@Composable fun Choice(label: String, selected: Boolean, subtitle: String = "", tap: () -> Unit) {
    HRow(Modifier.clip(controlShape).background(if(selected) Mint else White)
        .selectable(selected,role=Role.RadioButton,onClick=tap).heightIn(min=64.dp).padding(14.dp,8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label,style=h3,color=if(selected) Green else Ink)
            if(subtitle.isNotEmpty()) Hint(subtitle)
        }
        RadioButton(selected,onClick=null)
    }
}
@Composable fun EventForm(c: Counter) {
    var adding by remember { mutableStateOf(c.setup.events.isEmpty()) }
    var editing by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val target = editing
    if (target != null) {
        if (removing) {
            SheetHeading("Remove event?",c)
            Text(target + " will be removed from the event list. Old bills keep it.")
            Action("Yes, remove event",Icons.Rounded.DeleteOutline,Modifier.fillMaxWidth().heightIn(min=68.dp),danger=true) {
                c.removeEvent(target)
            }
            Action("Keep event",modifier=Modifier.fillMaxWidth(),outline=true) { removing=false }
            return
        }
        SheetHeading("Change event",c)
        val normalized = proper(name)
        val taken = (c.setup.events.filter { it != target } + listOf("No Event","All Events")).contains(normalized)
        Field(name,"Event name") {name=it}
        if(taken) Hint("You already have this name.",color=Red)
        BigAction("Save name",Icons.Rounded.Check,enabled=normalized.isNotEmpty() && normalized!=target && !taken && !c.busy) {
            c.renameEvent(target,normalized)
        }
        Action("Cancel",modifier=Modifier.fillMaxWidth(),outline=true) { editing=null; removing=false }
        TextButton({removing=true},Modifier.fillMaxWidth().heightIn(min=56.dp)) {
            Text("Remove event",color=Red,fontWeight=Bold)
        }
        return
    }
    SheetHeading("Which event?",c)
    if(adding) {
        val normalized = proper(name)
        val taken = (c.setup.events+listOf("No Event","All Events")).contains(normalized)
        Field(name,"Event name") {name=it}
        if(taken) Hint("You already have this name.",color=Red)
        BigAction("Add event",Icons.Rounded.Add,
            enabled=normalized.isNotEmpty() && !taken && !c.busy) {
            c.update(c.setup.copy(events=listOf(normalized)+c.setup.events,event=normalized))
        }
    } else Action("New event",Icons.Rounded.Add,Modifier.fillMaxWidth(),outline=true) {adding=true}
    (listOf("") + c.setup.events).forEach { event ->
        if(event.isBlank()) {
            Choice("No event",c.setup.event.isBlank()) { c.update(c.setup.copy(event="")) }
        } else HRow {
            Box(Modifier.weight(1f)) {
                Choice(event,event==c.setup.event) { c.update(c.setup.copy(event=event)) }
            }
            IconButton({editing=event; name=event; removing=false},Modifier.size(56.dp)) {
                Icon(Icons.Rounded.Edit,"Change "+event,Modifier.size(26.dp),tint=Green)
            }
        }
    }
}

@Composable fun Settings(c: Counter) {
    var name by rememberSaveable { mutableStateOf(c.setup.stall) }
    // Any way out of this page keeps the stall name, not only Done.
    val latest by rememberUpdatedState(name)
    DisposableEffect(Unit) { onDispose { c.keepStall(latest) } }
    FlowPage(bottom={Footer { BigAction("Done",Icons.Rounded.Check) { c.showNewBill() } }}) {
        Panel {
            Field(name,"Stall name",limit=60) {name=it}
            Hint("Printed on every bill.")
        }
        Panel {
            HRow {
                Icon(Icons.Rounded.AccountBalance,null,Modifier.size(30.dp),tint=Green)
                Text("Banks for QR",style=h3)
            }
            if(c.setup.banks.isEmpty()) Hint("Add your UPI ID to take QR payments.")
            c.setup.banks.forEachIndexed { i, bank ->
                HorizontalDivider(color=Hairline)
                HRow(Modifier.clickable(role=Role.Button) {c.editBank(bank)}.heightIn(min=68.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(bank.label,style=h3)
                        Hint(bank.upi)
                        if(i==0 && c.setup.banks.size>1) Hint("Used first",color=Green)
                    }
                    Icon(Icons.Rounded.Edit,"Change "+bank.label,Modifier.size(26.dp),tint=Muted)
                }
            }
            Action("Add bank",Icons.Rounded.Add,Modifier.fillMaxWidth(),outline=true) {c.editBank()}
        }
        Panel {
            HRow(Modifier.clickable(role=Role.Button) {c.sheet=Sheet.EVENT}.heightIn(min=60.dp)) {
                Icon(Icons.Rounded.Storefront,null,Modifier.size(30.dp),tint=Green)
                Column(Modifier.weight(1f)) {
                    Text("Event",style=h3)
                    Hint(c.setup.event.ifEmpty { "No event" })
                }
                Icon(Icons.Rounded.ChevronRight,null,Modifier.size(28.dp),tint=Muted)
            }
            HorizontalDivider(color=Hairline)
            HRow(Modifier.toggleable(c.setup.useCategories,enabled=!c.busy,role=Role.Switch) {
                c.update(c.setup.copy(useCategories=it))
            }.heightIn(min=60.dp)) {
                Icon(Icons.Rounded.GridView,null,Modifier.size(30.dp),tint=Green)
                Text("Item groups", Modifier.weight(1f), style=h3)
                Switch(checked=c.setup.useCategories, onCheckedChange=null, enabled=!c.busy)
            }
        }
        UpdateSettings(c)
        Hint("Bills stay only on this phone. Save your sales as a PDF before you change phones.")
    }
}
@Composable fun BankForm(c: Counter) {
    val old = c.editingBank
    val banks = c.setup.banks
    val fixed = banks.isEmpty() || banks.first()==old
    var label by rememberSaveable { mutableStateOf(old?.label ?: "") }
    var payee by rememberSaveable { mutableStateOf(old?.payee ?: c.setup.stall) }
    var id by rememberSaveable { mutableStateOf(old?.upi ?: "") }
    var primary by remember { mutableStateOf(fixed) }
    var remove by remember { mutableStateOf(false) }
    val address = id.trim().lowercase()
    val valid = Regex("[a-z0-9._-]+@[a-z0-9.-]+").matches(address)
    val duplicate = banks.any { it!=old && it.upi==address }
    SheetHeading(if(remove) "Remove "+old?.label+"?" else if(old==null) "Add bank" else "Change bank",c)
    if(remove && old!=null) {
        Text("You will not see it when taking money. Old bills stay the same.")
        Action("Remove",modifier=Modifier.fillMaxWidth(),danger=true) { c.update(c.setup.copy(banks=banks-old)) }
        Action("Keep it",modifier=Modifier.fillMaxWidth(),outline=true) { remove=false }
        return
    }
    Field(label,"Bank name") {label=it}
    Field(payee,"Your name on UPI") {payee=it}
    Field(id,"UPI ID",type=KeyboardType.Email,limit=80) {id=it}
    when {
        duplicate -> Hint("You already have this UPI ID.",color=Red)
        !valid && address.isNotEmpty() -> Hint("It should look like name@bank",color=Red)
        else -> Hint("Check every letter. Money goes to this ID.")
    }
    if(!fixed) HRow(Modifier.toggleable(primary,enabled=!fixed,role=Role.Checkbox) {primary=it}.heightIn(min=60.dp)) {
        Checkbox(primary,onCheckedChange=null,enabled=!fixed)
        Text("Use this bank first",style=h3)
    }
    Column {
        BigAction("Save bank",Icons.Rounded.Check,enabled=valid && !duplicate && payee.isNotBlank() && label.isNotBlank() && !c.busy) {
            val bank = Bank(label.trim(),payee.trim(),address)
            val remaining = banks.filterNot { it==old }
            c.update(c.setup.copy(banks=if(primary) listOf(bank)+remaining else remaining+bank)) {
                // Adding a bank while taking money goes straight on to its QR.
                if(c.page==Page.REVIEW || c.page==Page.QR) {
                    c.payBank=bank
                    c.reference=referenceId()
                    c.page=Page.QR
                }
            }
        }
        if(old!=null) TextButton({remove=true},Modifier.fillMaxWidth().heightIn(min=56.dp)) {
            Text("Remove bank",color=Red,fontWeight=Bold)
        }
    }
}
