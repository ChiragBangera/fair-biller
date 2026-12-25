package `in`.fairbiller.app

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.material3.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

fun paymentQr(data: String): Bitmap {
    val size = 768
    val matrix = QRCodeWriter().encode(data, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size*size) { if(matrix[it%size,it/size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
    return Bitmap.createBitmap(pixels,size,size,Bitmap.Config.RGB_565)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun CashPage(c: Counter) {
    val total=c.draft.total
    val given=c.cashGiven
    val suggestions=remember(total) { cashSuggestions(total) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp,Alignment.CenterVertically)) {
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Payments,null,Modifier.clip(CircleShape).background(Sun).padding(26.dp).size(64.dp),tint=Ink)
                Spacer(Modifier.height(20.dp))
                Text("Take",style=titleStyle)
                Amount(money(total),Modifier.fillMaxWidth(),max=64)
            }
            Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("Giving change?",style=h3,color=Muted)
                Hint("Tap what the customer gave.",align=TextAlign.Center)
                FlowRow(Modifier.fillMaxWidth(),
                    horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally),
                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { amount ->
                        Tag(money(amount),given==amount) { c.cashGiven = if(given==amount) null else amount }
                    }
                }
                if(given!=null) {
                    Panel {
                        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            HRow {
                                Text("Customer gave "+money(given),Modifier.weight(1f),style=h3)
                                TextButton({ c.cashGiven=null },Modifier.heightIn(min=48.dp)) {
                                    Text("Clear",color=Red,fontWeight=Bold)
                                }
                            }
                            when {
                                given<total -> {
                                    Hint("Short by",color=Red)
                                    Amount(money(total-given),Modifier.fillMaxWidth(),color=Red,max=48)
                                }
                                given==total -> Text("No change",Modifier.fillMaxWidth(),style=titleStyle,color=Green,
                                    textAlign=TextAlign.Center)
                                else -> {
                                    Hint("Give back",Modifier.fillMaxWidth(),align=TextAlign.Center)
                                    Amount(money(given-total),Modifier.fillMaxWidth(),color=Green,max=48)
                                }
                            }
                        }
                    }
                }
            }
        }
        Footer { BigAction("Money received",Icons.Rounded.Check,enabled=!c.busy && c.draft.valid) { c.record(null) } }
    }
}

// Keep the screen awake and at full brightness so the code scans outdoors.
@Composable private fun BrightScreen() {
    val view=LocalView.current
    DisposableEffect(view) {
        val window=(view.context as? Activity)?.window
        val brightness=window?.attributes?.screenBrightness
        val awake=view.keepScreenOn
        view.keepScreenOn=true
        window?.attributes=window?.attributes?.apply { screenBrightness=1f }
        onDispose {
            view.keepScreenOn=awake
            if(brightness!=null) window.attributes=window.attributes.apply { screenBrightness=brightness }
        }
    }
}

@Composable fun QrPage(c: Counter) {
    val bank=c.payBank
    val total=c.draft.total
    if(bank==null || total<=0) {
        LaunchedEffect(Unit) { c.page=Page.REVIEW }
        return
    }
    BrightScreen()
    val code=remember(bank,total,c.reference) { paymentQr(upiUri(bank,total,c.reference)).asImageBitmap() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp,Alignment.CenterVertically)) {
            Amount(money(total),Modifier.fillMaxWidth())
            Image(code,"UPI QR for "+money(total),Modifier.widthIn(max=340.dp).fillMaxWidth().aspectRatio(1f)
                .clip(corners).background(White),filterQuality=FilterQuality.None)
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Text(bank.payee,style=h3,textAlign=TextAlign.Center)
                Hint(bank.upi,align=TextAlign.Center)
            }
            if(c.setup.banks.size>1) SmallAction(bank.label+"  ·  Change",Icons.Rounded.AccountBalance) { c.sheet=Sheet.PAY_BANK }
            Text("Check your "+bank.label+" app for the money.",Modifier.padding(bottom=8.dp),textAlign=TextAlign.Center)
        }
        Footer { BigAction("Money received",Icons.Rounded.Check,enabled=!c.busy && c.draft.valid) { c.record(bank) } }
    }
}

@Composable fun PayBankForm(c: Counter) {
    SheetHeading("Which bank?",c)
    c.setup.banks.forEach { bank ->
        Choice(bank.label,bank==c.payBank,bank.upi) {
            c.payBank=bank
            c.reference=referenceId()
            c.sheet=null
        }
    }
    Action("Add bank",Icons.Rounded.Add,Modifier.fillMaxWidth(),outline=true) { c.editBank() }
}
