package `in`.fairbiller.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*

class MainActivity : ComponentActivity() {
    private val counter by viewModels<Counter>()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Reopening from the launcher returns to billing without clearing the current sale.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            counter.showNewBill()
        }
    }

    override fun onStart() {
        super.onStart()
        counter.updates.onOpen()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT))
        setContent {
            MaterialTheme(typography = type, colorScheme = lightColorScheme(primary = Green, onPrimary = White,
                primaryContainer = Mint, onPrimaryContainer = Ink, background = Paper, onBackground = Ink,
                onSurface = Ink, onSurfaceVariant = Muted, surface = White, surfaceContainerLow = White,
                surfaceContainerHighest = Hairline, outline = FieldEdge, error = Red)) {
                FairBiller(counter)
            }
        }
    }
}

private val tabs = listOf(Triple(Page.SHOP, "Sell", Icons.Rounded.Storefront),
    Triple(Page.HISTORY,"Bills",Icons.AutoMirrored.Rounded.ReceiptLong), Triple(Page.REPORTS,"Sales",Icons.Rounded.CurrencyRupee))

@Composable private fun Header(c: Counter) {
    val tab = tabs.any { it.first == c.page }
    val edit = c.editingBill
    val title = when (c.page) {
        Page.SHOP -> when {
            edit != null -> "Add items"
            c.editing -> "Change items"
            else -> "Tap an item"
        }
        Page.REVIEW -> if (edit != null) "Edit bill" else "Bill"
        Page.CASH -> "Cash"
        Page.QR -> "Scan to pay"
        Page.HISTORY -> "Bills"
        Page.REPORTS -> "Sales"
        Page.SETTINGS -> "Settings"
        Page.RECEIPT -> if (c.newReceipt) "" else "Bill"
    }
    Row(Modifier.fillMaxWidth().background(Paper).statusBarsPadding().heightIn(min = 72.dp)
        .padding(start = if(tab || c.newReceipt && c.page==Page.RECEIPT) 18.dp else 4.dp,end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!tab && !(c.page == Page.RECEIPT && c.newReceipt)) IconButton(onClick = c::back,Modifier.size(60.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Back",Modifier.size(32.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title,style = titleStyle,maxLines = 2,overflow = TextOverflow.Ellipsis)
            if (edit != null && (c.page == Page.SHOP || c.page == Page.REVIEW))
                Hint(edit.code + "  ·  " + c.editEvent.ifBlank { "No event" },color=Green)
            else if (c.page == Page.SHOP && !c.editing && c.setup.event.isNotEmpty())
                Hint(c.setup.event,color=Green)
        }
        when {
            !c.ready -> {}
            edit != null && c.page == Page.SHOP -> SmallAction("Done",Icons.Rounded.Check,true) { c.page=Page.REVIEW }
            edit != null && c.page == Page.REVIEW -> {}
            c.page == Page.SHOP && c.editing -> SmallAction("Done",Icons.Rounded.Check,true) { c.editing=false }
            c.page == Page.SHOP && c.searching -> SmallAction("Close",Icons.Rounded.Close) { c.back() }
            c.page == Page.SHOP -> SmallAction("Menu",Icons.Rounded.Menu) { c.sheet=Sheet.MENU }
            c.page == Page.REVIEW -> SmallAction("Clear",Icons.Rounded.DeleteOutline,tone=Red) { c.sheet=Sheet.CLEAR }
            c.page == Page.HISTORY && c.bills.isNotEmpty() ->
                SmallAction("Find",Icons.Rounded.Search,c.finding) { c.finding=!c.finding }
        }
    }
}

@Composable private fun TabBar(c: Counter) {
    Row(Modifier.fillMaxWidth().background(White).selectableGroup().navigationBarsPadding().padding(6.dp),
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        tabs.forEach { (page, label, icon) ->
            val selected = c.page == page
            val tint = if(selected) Green else Muted
            Column(Modifier.weight(1f).clip(controlShape).background(if(selected) Mint else White)
                .selectable(selected, role=Role.Tab) {
                    if (page == Page.SHOP) c.showNewBill() else { c.stopEditing(); c.page=page; c.editing=false }
                }.padding(vertical=8.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                Icon(icon,null,Modifier.size(28.dp), tint=tint)
                Text(label, style=smallStyle.copy(fontWeight=Bold), color=tint, maxLines=1)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun FairBiller(c: Counter) {
    // On the first screen Back leaves the app. The unfinished bill is already saved.
    BackHandler(enabled = c.page != Page.SHOP || c.editing || c.searching || c.editingBill != null) { c.back() }
    Scaffold(topBar = {Header(c)},containerColor = Paper,contentColor = Ink,bottomBar = {
        if (tabs.any { it.first == c.page }) TabBar(c)
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (!c.ready) Box(Modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
                if (c.busy) CircularProgressIndicator() else Action("Try again",click=c::load)
            } else key(c.page) {
                when(c.page) {
                    Page.SHOP -> Catalog(c)
                    Page.REVIEW -> Review(c)
                    Page.CASH -> CashPage(c)
                    Page.QR -> QrPage(c)
                    Page.SETTINGS -> Settings(c)
                    Page.RECEIPT -> Receipt(c,c.activeBill!!)
                    Page.HISTORY -> BillsPage(c)
                    Page.REPORTS -> SalesPage(c)
                }
            }
        }
    }
    val sheet = c.sheet
    if(sheet != null) key(sheet) {
        ModalBottomSheet(onDismissRequest = c::back, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = White, contentColor = Ink, shape = RoundedCornerShape(topStart=28.dp, topEnd=28.dp), dragHandle = null, contentWindowInsets = {WindowInsets.navigationBars}) {
            Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                when(sheet) {
                    Sheet.LINE -> Entry(c)
                    Sheet.MENU -> Menu(c)
                    Sheet.EVENT -> EventForm(c)
                    Sheet.BANK -> BankForm(c)
                    Sheet.PAY_BANK -> PayBankForm(c)
                    Sheet.ITEM -> ItemForm(c)
                    Sheet.DISCOUNT -> DiscountForm(c)
                    Sheet.CUSTOMER -> CustomerForm(c)
                    Sheet.WHATSAPP -> WhatsAppForm(c)
                    Sheet.CLEAR -> {
                        SheetHeading("Clear this bill?",c)
                        Action("Clear bill",Icons.Rounded.DeleteOutline,Modifier.fillMaxWidth().heightIn(min=68.dp),danger=true,click=c::clearBill)
                        Action("Keep it",modifier=Modifier.fillMaxWidth(),outline=true,click=c::back)
                    }
                    Sheet.BILL_EVENT -> BillEventForm(c)
                    Sheet.DELETE_BILL -> DeleteBillSheet(c)
                    Sheet.DISCARD -> DiscardEditSheet(c)
                    Sheet.FILTER_DATE,Sheet.FILTER_EVENT -> Filters(c)
                    Sheet.EXPORT -> Export(c)
                }
            }
        }
    }
}
@Composable fun SheetHeading(title: String, c: Counter) {
    HRow {
        Text(title,Modifier.weight(1f),style = titleStyle)
        SoftIcon(Icons.Rounded.Close,"Close",click=c::back)
    }
}
