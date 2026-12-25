package `in`.fairbiller.app

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.LocalDate

@Composable fun Filters(c: Counter) {
    if(c.sheet==Sheet.FILTER_EVENT) {
        SheetHeading("Which event?",c)
        (listOf(null,"")+allEventNames(c.setup.events,c.bills)).forEach { name ->
            Choice(name?.ifBlank { "No event" } ?: "All events",c.filter.event==name) {
                c.filter=c.filter.copy(event=name)
                c.sheet=null
            }
        }
        return
    }
    val ctx=LocalContext.current
    var f by remember { mutableStateOf(c.filter) }
    fun pick(day: LocalDate, set: (LocalDate)->Unit) {
        DatePickerDialog(ctx,{ _,y,m,d -> set(LocalDate.of(y,m+1,d)) },day.year,day.monthValue-1,day.dayOfMonth).show()
    }
    SheetHeading("Which days?",c)
    Period.entries.forEach { p ->
        Choice(p.label,f.period==p) {
            f=f.copy(period=p)
            if(p!=Period.PICK && p!=Period.RANGE) {c.filter=f;c.sheet=null}
        }
    }
    if(f.period==Period.PICK) {
        HRow {
            IconButton({f=f.copy(start=f.start.minusMonths(1))},Modifier.size(60.dp)) {Icon(Icons.Rounded.ChevronLeft,"Previous month")}
            Text(f.start.format(monthFmt),Modifier.weight(1f),style=h3,textAlign=TextAlign.Center)
            IconButton({f=f.copy(start=f.start.plusMonths(1))},Modifier.size(60.dp)) {Icon(Icons.Rounded.ChevronRight,"Next month")}
        }
    }
    if(f.period==Period.RANGE) {
        HRow {
            Action("From\n"+f.start.format(dateFmt),modifier=Modifier.weight(1f),outline=true) {pick(f.start){f=f.copy(start=it)}}
            Action("To\n"+f.end.format(dateFmt),modifier=Modifier.weight(1f),outline=true) {pick(f.end){f=f.copy(end=it)}}
        }
        if(f.start>f.end) Hint("The last day is before the first day.",color=Red)
    }
    if(f.period in listOf(Period.PICK,Period.RANGE)) BigAction("Show",
        enabled=f.period==Period.PICK || f.start<=f.end) { c.filter=f;c.sheet=null }
}

@Composable private fun filterBills(c: Counter, reports: Boolean): List<Bill> {
    val now = LocalDate.now()
    val query = if(reports) "" else c.historyQuery.trim()
    return remember(c.bills,c.filter,now,query) {
        c.bills.filter { b ->
            c.filter.matches(b,now) && (query.isEmpty() || b.code.contains(query,true) ||
                b.sale.lines.any { it.name.contains(query,true) } || b.sale.customer.contains(query,true) ||
                b.sale.phone.contains(query) || b.event.contains(query,true))
        }
    }
}
@Composable private fun FilterButton(text: String, icon: ImageVector, active: Boolean,
                                     modifier: Modifier, tap: () -> Unit) {
    Surface(onClick=tap, modifier=modifier.heightIn(min=60.dp), shape=controlShape,
        border=BorderStroke(1.5.dp,if(active) Green else FieldEdge),
        color=if(active) Mint else White,contentColor=Green) {
        Row(Modifier.padding(horizontal=12.dp,vertical=8.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(icon,null,Modifier.size(24.dp))
            Text(text,Modifier.weight(1f),fontWeight=Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ExpandMore,null,Modifier.size(24.dp))
        }
    }
}
@Composable private fun Selectors(c: Counter) {
    val filter=c.filter
    FilterButton(filter.label,Icons.Rounded.DateRange,filter.period!=Period.ALL,Modifier.fillMaxWidth()) { c.sheet=Sheet.FILTER_DATE }
    FilterButton(filter.eventLabel,Icons.Rounded.Storefront,filter.event!=null,Modifier.fillMaxWidth()) { c.sheet=Sheet.FILTER_EVENT }
}

private fun dayName(day: LocalDate, today: LocalDate) = when(day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> day.format(dateFmt)
}
private fun payIcon(payment: String) = if(payment=="UPI") Icons.Rounded.QrCode2 else Icons.Rounded.Payments

@Composable private fun HistoryCard(b: Bill, open: () -> Unit) {
    Surface(onClick=open,color=White,contentColor=Ink,shape=corners) {
        HRow(Modifier.padding(16.dp,14.dp)) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Text(money(b.sale.total),style=titleStyle)
                Text(b.sale.lines.joinToString(", "){it.name+if(it.qty>1)" × "+it.qty else ""},
                    maxLines=2,overflow=TextOverflow.Ellipsis)
                val who=b.sale.customer.ifBlank { b.sale.phone }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    Icon(payIcon(b.payment),null,Modifier.size(22.dp),tint=Green)
                    Hint(listOf(b.payment,b.time.format(timeFmt),who).filter(String::isNotBlank).joinToString("  ·  "))
                }
            }
            Icon(Icons.Rounded.ChevronRight,"Open bill "+b.code,Modifier.size(30.dp),tint=Muted)
        }
    }
}

@Composable fun BillsPage(c: Counter) {
    val bills=filterBills(c,false)
    val list=rememberLazyListState()
    val today=LocalDate.now()
    val days=remember(bills) { bills.groupBy {it.date} }
    val narrowed=c.filter!=Filter() || c.historyQuery.isNotBlank()
    LaunchedEffect(c.filter,c.historyQuery) {list.scrollToItem(0)}
    LazyColumn(Modifier.fillMaxSize().imePadding(),state=list,contentPadding=PaddingValues(16.dp,6.dp,16.dp,16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(c.finding) item(key="find") {
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Search(c.historyQuery,"Item, name or bill number") {c.historyQuery=it}
                Selectors(c)
            }
        }
        if(narrowed && bills.isNotEmpty()) item(key="narrowed") {
            HRow {
                Text(units(bills.size,"bill")+" found",Modifier.weight(1f),fontWeight=Bold)
                TextButton({c.filter=Filter();c.historyQuery=""},Modifier.heightIn(min=56.dp)) { Text("Show all",fontWeight=Bold) }
            }
        }
        days.forEach { (day,sales) ->
            item(key=day.toString()) {
                HRow(Modifier.padding(top=6.dp)) {
                    Text(dayName(day,today),Modifier.weight(1f),style=h3)
                    Text(money(sales.sumOf {it.sale.total}),color=Muted,fontWeight=Bold)
                }
            }
            items(sales,key={it.number}) { b -> HistoryCard(b) {c.open(b)} }
        }
        if(bills.isEmpty()) item(key="none") {
            if(c.bills.isEmpty()) Empty(Icons.AutoMirrored.Rounded.ReceiptLong,"No bills yet","Paid bills show here.")
            else Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
                Empty(Icons.Rounded.SearchOff,"Nothing found","Try another name or date.")
                Action("Show all",outline=true) {c.filter=Filter();c.historyQuery=""}
            }
        }
    }
}

@Composable private fun MoneyCard(label: String, amount: Long, icon: ImageVector, modifier: Modifier, cash: Boolean) {
    Surface(modifier.semantics(mergeDescendants=true) {},shape=corners,color=if(cash) Sun else Mint,contentColor=Ink) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Icon(icon,null,Modifier.size(28.dp))
                Text(label,fontWeight=Bold)
            }
            Amount(money(amount),max=28)
        }
    }
}

@Composable fun SalesPage(c: Counter) {
    val bills=filterBills(c,true)
    val taken=remember(bills) { takings(bills) }
    val quick=listOf("Today" to Period.TODAY,"Week" to Period.WEEK,"Month" to Period.MONTH)
    val chosen=quick.firstOrNull {it.second==c.filter.period}?.first.orEmpty()
    FlowPage {
        SwitchBar(quick.map {it.first},chosen) { name -> c.filter=c.filter.copy(period=quick.first {it.first==name}.second) }
        Column(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            val place=c.filter.event?.let {c.filter.eventLabel}
            val label=listOfNotNull(c.filter.label.takeIf {chosen.isEmpty()},place).joinToString("  ·  ")
            if(label.isNotEmpty()) Text(label,color=Muted,textAlign=TextAlign.Center)
            Amount(money(bills.sumOf {it.sale.total}),Modifier.fillMaxWidth(),max=60)
            Text(units(bills.size,"bill")+"  ·  "+units(bills.sumOf {it.sale.qty}),color=Muted)
        }
        val cards: @Composable (Modifier) -> Unit = { mod ->
            MoneyCard("Cash",taken.cash,Icons.Rounded.Payments,mod,true)
            MoneyCard("UPI",taken.upi,Icons.Rounded.QrCode2,mod,false)
        }
        if(compactLayout()) cards(Modifier.fillMaxWidth()) else HRow { cards(Modifier.weight(1f)) }
        Action(if(c.moreSales) "Less" else "More",if(c.moreSales) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            Modifier.fillMaxWidth(),outline=true) { c.moreSales=!c.moreSales }
        if(c.moreSales) SalesDetails(c,bills)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun SalesDetails(c: Counter, bills: List<Bill>) {
    Selectors(c)
    if(bills.isEmpty()) {
        Empty(Icons.AutoMirrored.Rounded.ReceiptLong,"No sales here","Try other dates or another event.")
        return
    }
    Action("Export PDF",Icons.Rounded.Download,Modifier.fillMaxWidth(),outline=true) { c.sheet=Sheet.EXPORT }
    TotalRow("Discounts given",money(bills.sumOf {it.sale.saved}))
    Text("Sales by",style=h3)
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        GroupBy.entries.forEach { group -> Tag(group.label,c.grouping==group) { c.grouping=group } }
    }
    val rows=remember(bills,c.grouping) { summarize(bills,c.grouping) }
    val max=(rows.maxOfOrNull {it.total} ?: 0L).coerceAtLeast(1)
    val counted=c.grouping==GroupBy.ITEM || c.grouping==GroupBy.RATE
    rows.forEach { row ->
        Panel {
            HRow {
                Column(Modifier.weight(1f)) {
                    Text(row.name,style=h3)
                    row.rate?.let { Hint(money(it)+" each") }
                }
                Text(money(row.total),style=h3)
            }
            Box(Modifier.fillMaxWidth().height(10.dp).clip(corners).background(Mint)) {
                Box(Modifier.fillMaxWidth(row.total.toFloat()/max).fillMaxHeight().clip(corners).background(Green))
            }
            Hint(units(row.count,if(counted) "piece" else "bill")+if(row.saved>0) "  ·  Discount "+money(row.saved) else "")
        }
    }
}

@Composable fun Export(c: Counter) {
    val bills=filterBills(c,true)
    var byItem by remember { mutableStateOf(false) }
    val doc=remember(byItem,bills,c.filter) {Document.Report(bills,c.filter,c.setup.stall,byItem)}
    val save=savePdf(c,doc)
    SheetHeading("Export PDF",c)
    Hint(c.filter.label+"  ·  "+c.filter.eventLabel)
    Choice("Bill by bill",!byItem,"One row per bill with date, total discount and total.") {byItem=false}
    Choice("Item by item",byItem,"Each line includes its share of the total discount.") {byItem=true}
    BigAction("Save PDF",Icons.Rounded.Download,click=save)
}
