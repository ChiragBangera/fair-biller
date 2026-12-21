package `in`.fairbiller.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

private fun press(value: String, key: String): String {
    val next = when {
        key=="⌫" -> value.dropLast(1)
        key=="." && value.isEmpty() -> "0."
        value=="0" && key!="." -> key
        else -> value+key
    }
    return if(validInput.matches(next)) next else value
}

@Composable private fun Keypad(press: (String) -> Unit) {
    val feedback=keyTap()
    val tall=LocalConfiguration.current.screenHeightDp>=760
    Column(Modifier.testTag("keypad"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf("123","456","789",".0⌫").forEach { digits ->
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                digits.forEach { ch ->
                    Surface({feedback();press(ch.toString())},Modifier.weight(1f).heightIn(min=if(tall) 62.dp else 56.dp),
                        shape=controlShape,color=Paper,border=BorderStroke(1.dp,Hairline)) {
                        Box(contentAlignment=Alignment.Center) {
                            if(ch=='⌫') Icon(Icons.AutoMirrored.Rounded.Backspace,"Backspace",Modifier.size(30.dp),tint=Ink)
                            else Text(ch.toString(),style=titleStyle.copy(fontSize=28.sp))
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Quantity(qty: Int, item: String, update: (Int) -> Unit) {
    val feedback=keyTap()
    val key: @Composable (Boolean, Boolean) -> Unit = { more, enabled ->
        Surface({feedback();update(if(more) qty+1 else qty-1)},Modifier.size(64.dp,60.dp),enabled=enabled,
            shape=controlShape,color=if(enabled) Mint else Paper,contentColor=if(enabled) Green else FieldEdge) {
            Box(contentAlignment=Alignment.Center) {
                Icon(if(more) Icons.Rounded.Add else Icons.Rounded.Remove,
                    (if(more) "Increase" else "Decrease")+" quantity of $item",Modifier.size(32.dp))
            }
        }
    }
    HRow {
        Text("How many?",Modifier.weight(1f),style=h3)
        key(false,qty>1)
        Text(qty.toString(),Modifier.widthIn(min=44.dp).semantics { liveRegion=LiveRegionMode.Polite },
            textAlign=TextAlign.Center,style=titleStyle)
        key(true,qty<999)
    }
}

// One number screen for a new item and for changing one already on the bill.
@Composable fun Entry(c: Counter) {
    val item = c.product ?: return
    val index = c.editLine
    val old = index?.let { c.draft.lines.getOrNull(it) }
    var price by rememberSaveable { mutableStateOf(old?.let { amountText(it.price) } ?: "") }
    // The first key replaces the old price instead of adding digits to it.
    var untouched by rememberSaveable { mutableStateOf(old!=null) }
    var qty by rememberSaveable { mutableIntStateOf(old?.qty ?: 1) }
    val line = old?.copy(price=parse(price),qty=qty) ?: Line(item.name,parse(price),qty)
    val usual = remember(c.bills,item) { recentPrices(c.bills,item.name) }
    Surface(Modifier.fillMaxWidth(),color=item.tint,contentColor=Ink,shape=corners) {
        Column(Modifier.padding(start=18.dp,end=8.dp,top=8.dp,bottom=12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(item.name,Modifier.weight(1f),style=titleStyle)
                IconButton(c::back,Modifier.size(56.dp)) { Icon(Icons.Rounded.Close,"Close",Modifier.size(30.dp)) }
            }
            Amount(typedMoney(price),Modifier.fillMaxWidth().padding(end=10.dp).testTag("price").semantics { liveRegion=LiveRegionMode.Polite },
                color=if(price.isEmpty()) Ink.copy(alpha=.6f) else Ink,max=54)
        }
    }
    if(usual.isNotEmpty()) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        usual.forEach { amount ->
            val chosen=parse(price)==amount
            Surface({price=amountText(amount);untouched=true},Modifier.weight(1f).heightIn(min=56.dp)
                    .semantics { contentDescription="Usual price "+money(amount); selected=chosen },
                shape=controlShape,color=if(chosen) Mint else White,contentColor=Green,
                border=BorderStroke(if(chosen) 2.5.dp else 1.5.dp,if(chosen) Green else FieldEdge)) {
                Box(Modifier.padding(6.dp),contentAlignment=Alignment.Center) { Amount(money(amount),color=Green,max=20) }
            }
        }
    }
    Quantity(qty,item.name) {qty=it}
    Keypad { key ->
        price=press(if(untouched && key!="⌫") "" else price,key)
        untouched=false
    }
    if(index==null || old==null) BigAction("Add"+if(line.valid && qty>1) "  "+money(line.gross) else "",Icons.Rounded.Add,
        enabled=line.valid) { c.addLine(line) }
    else HRow {
        Action("Remove",Icons.Rounded.DeleteOutline,Modifier.heightIn(min=68.dp),outline=true,danger=true) { c.removeLine(index) }
        BigAction("Save",Icons.Rounded.Check,Modifier.weight(1f),enabled=line.valid) { c.replaceLine(index,line) }
    }
}

@Composable fun DiscountForm(c: Counter) {
    val base=c.draft.subtotal
    val old=c.draft.discount
    var value by rememberSaveable { mutableStateOf(amountText(old.value)) }
    var untouched by rememberSaveable { mutableStateOf(old.value>0) }
    var percent by rememberSaveable { mutableStateOf(old.percent) }
    val discount=Discount(parse(value),percent)
    val ok=discount.valid(base)
    SheetHeading("Discount",c)
    HRow {
        listOf(false,true).forEach { choice ->
            val on=percent==choice
            Surface({percent=choice},Modifier.weight(1f).heightIn(min=60.dp).semantics {
                    selected=on; contentDescription=if(choice) "Percent" else "Rupees" },
                shape=controlShape,color=if(on) Green else White,contentColor=if(on) White else Ink,
                border=if(on) null else BorderStroke(1.5.dp,FieldEdge)) {
                Box(contentAlignment=Alignment.Center) { Text(if(choice) "%" else "₹",style=titleStyle) }
            }
        }
    }
    Amount(if(percent) value.ifEmpty { "0" }+"%" else typedMoney(value),Modifier.fillMaxWidth().testTag("discount"),
        color=if(ok) Ink else Red)
    Hint(if(!ok) "The most you can take off is "+(if(percent) "100%" else money(base))
        else "Customer pays "+money(base-discount.off(base)),Modifier.fillMaxWidth(),if(ok) Muted else Red,TextAlign.Center)
    Keypad { key ->
        value=press(if(untouched && key!="⌫") "" else value,key)
        untouched=false
    }
    BigAction("Save",Icons.Rounded.Check,enabled=ok) { c.draft=c.draft.copy(discount=discount); c.sheet=null }
}

@Composable fun Amounts(sale: Sale) {
    TotalRow("Items",money(sale.gross))
    if(sale.gross>sale.subtotal) TotalRow("Item discounts","−"+money(sale.gross-sale.subtotal),color=Green)
    if(sale.billOff>0) TotalRow("Discount"+if(sale.discount.percent) " ("+sale.discount.label()+")" else "",
        "−"+money(sale.billOff),color=Green)
    TearLine()
    TotalRow("Total",money(sale.total),true)
}

@Composable fun ReceiptLines(sale: Sale) {
    sale.lines.forEachIndexed { i, line ->
        if (i != 0) HorizontalDivider(color=Hairline)
        HRow {
            val below=compactLayout()
            Column(Modifier.weight(1f)) {
                Text(line.name,fontWeight=Bold)
                Hint(line.qty.toString()+" × "+money(line.price))
                if(line.saving>0) Hint("Item discount "+line.discount.label(),color=Green)
                if(below) Text(money(line.subtotal),fontWeight=Bold)
            }
            if(!below) Text(money(line.subtotal),fontWeight=Bold)
        }
    }
}
