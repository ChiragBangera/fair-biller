package `in`.fairbiller.app

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

// Green is always the next step. Marigold is always cash. Red only removes things.
val Green = Color(0xff00573f)
val Mint = Color(0xffd5f2e3)
val Sun = Color(0xffffc233)
val Ink = Color(0xff10241e)
val Muted = Color(0xff4a5c55)
val Hairline = Color(0xffd3ddd6)
val FieldEdge = Color(0xff7c9187)
val Paper = Color(0xfff5f8f4)
val Red = Color(0xffa3212f)
val White = Color.White
val Bold = FontWeight.Bold
val corners = RoundedCornerShape(20.dp)
val controlShape = RoundedCornerShape(16.dp)

@OptIn(ExperimentalTextApi::class)
private val sans = FontFamily(*listOf(400,500,600,700,800).map {
    Font(R.font.dmsans, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
}.toTypedArray())
val baseStyle = TextStyle(fontFamily=sans, fontSize=18.sp, lineHeight=25.sp, fontWeight=FontWeight.Medium,
    fontFeatureSettings="tnum")
val smallStyle = baseStyle.copy(fontSize=16.sp, lineHeight=22.sp)
val h3 = baseStyle.copy(fontSize=20.sp, lineHeight=26.sp, fontWeight=Bold,letterSpacing=(-.2).sp)
val titleStyle = baseStyle.copy(fontSize=26.sp, lineHeight=32.sp, fontWeight=FontWeight.ExtraBold,
    letterSpacing=(-.5).sp)
val amountStyle = titleStyle.copy(fontSize=46.sp, lineHeight=54.sp, letterSpacing=(-1.2).sp)
val type = Typography(bodyLarge=baseStyle, bodyMedium=smallStyle, bodySmall=smallStyle,
    labelLarge=baseStyle.copy(fontWeight=Bold),titleLarge=titleStyle,titleMedium=h3)

// Screen width in letters rather than pixels. Large text makes a wide phone behave like a narrow one.
@Composable private fun roomyWidth() = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
@Composable fun compactLayout() = roomyWidth() < 330
@Composable fun oneColumn() = roomyWidth() < 240

@Composable fun keyTap(): () -> Unit {
    val view=LocalView.current
    return { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
}

@Composable fun Action(label: String, icon: ImageVector? = null, modifier: Modifier = Modifier,
                       enabled: Boolean = true, outline: Boolean = false, danger: Boolean = false,
                       click: () -> Unit) {
    val tone = if (danger) Red else Green
    Button(onClick = click, enabled = enabled, modifier = modifier.heightIn(min = 60.dp),
        shape = controlShape, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if(outline) White else tone,
            contentColor = if(outline) tone else White, disabledContainerColor=Hairline, disabledContentColor=Muted),
        border = if (outline) BorderStroke(1.5.dp, FieldEdge) else null) {
        if (icon != null) { Icon(icon, null, Modifier.size(24.dp)); Spacer(Modifier.width(8.dp)) }
        Text(label, style=baseStyle.copy(fontWeight=Bold), textAlign=TextAlign.Center)
    }
}

// The one next step on a screen.
@Composable fun BigAction(label: String, icon: ImageVector? = null, modifier: Modifier = Modifier.fillMaxWidth(),
                          enabled: Boolean = true, cash: Boolean = false, click: () -> Unit) {
    val feedback=keyTap()
    Button(onClick = {feedback(); click()}, enabled = enabled, modifier = modifier.heightIn(min = 68.dp),
        shape = corners, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if(cash) Sun else Green,
            contentColor = if(cash) Ink else White, disabledContainerColor=Hairline, disabledContentColor=Muted)) {
        if (icon != null) { Icon(icon, null, Modifier.size(30.dp)); Spacer(Modifier.width(10.dp)) }
        Text(label, style=h3.copy(fontSize=22.sp,lineHeight=28.sp), textAlign=TextAlign.Center)
    }
}

@Composable fun SoftIcon(icon: ImageVector, label: String, click: () -> Unit) {
    Surface(onClick=click,modifier=Modifier.size(56.dp),shape=controlShape,color=White,border=BorderStroke(1.dp,FieldEdge)) {
        Box(contentAlignment=Alignment.Center) { Icon(icon,label,Modifier.size(28.dp),tint=Ink) }
    }
}

// A quiet control with a word beside its icon. Icons alone are never the only clue.
@Composable fun SmallAction(label: String, icon: ImageVector, active: Boolean = false, tone: Color = Green, click: () -> Unit) {
    Surface(onClick=click,shape=controlShape,color=if(active) Mint else White,contentColor=tone,
        border=BorderStroke(1.5.dp,if(active) Green else FieldEdge)) {
        Row(Modifier.heightIn(min=56.dp).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(icon,null,Modifier.size(24.dp))
            Text(label,fontWeight=Bold,maxLines=1)
        }
    }
}

@Composable fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape=corners, color=White) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}
@Composable fun HRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(10.dp),content=content)
}
@Composable fun Tag(label: String, selected: Boolean, click: () -> Unit) {
    Surface(onClick=click,shape=controlShape,
        modifier=Modifier.semantics { this.selected=selected },
        color=if(selected) Green else White,contentColor=if(selected) White else Ink,
        border=if(selected) null else BorderStroke(1.dp,FieldEdge)) {
        Box(Modifier.heightIn(min=56.dp).padding(horizontal=18.dp),contentAlignment=Alignment.Center) {
            Text(label,fontWeight=if(selected) Bold else FontWeight.Medium,maxLines=1)
        }
    }
}
@Composable fun Hint(text: String, modifier: Modifier = Modifier, color: Color = Muted, align: TextAlign? = null) {
    Text(text,modifier,style=smallStyle,color=color,textAlign=align)
}
// Shrink long amounts so every digit stays on one line.
@Composable fun Amount(value: String, modifier: Modifier = Modifier, color: Color = Ink, max: Int = 46) {
    BasicText(value,modifier,style=amountStyle.copy(color=color,textAlign=TextAlign.Center),maxLines=1,softWrap=false,
        autoSize=TextAutoSize.StepBased(minFontSize=18.sp,maxFontSize=max.sp,stepSize=1.sp))
}
@Composable fun TotalRow(label: String, value: String, strong: Boolean = false, color: Color = Ink) {
    HRow {
        Text(label,Modifier.weight(1f),color=if(strong) Ink else Muted,style=if(strong) h3 else baseStyle)
        Text(value,style=if(strong) titleStyle else baseStyle.copy(fontWeight=Bold),color=color)
    }
}

@Composable fun Empty(icon: ImageVector, title: String, help: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=36.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Icon(icon,null, Modifier.clip(corners).background(Mint).padding(20.dp).size(44.dp),tint=Green)
        Text(title,style=h3,textAlign=TextAlign.Center)
        Text(help,color=Muted,textAlign=TextAlign.Center)
    }
}

@Composable fun FlowPage(bottom: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp), content=content)
        bottom()
    }
}

@Composable fun Footer(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Paper).padding(16.dp,10.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
}

@Composable fun TearLine() {
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        drawLine(FieldEdge,Offset(0f,center.y),Offset(size.width,center.y),1.dp.toPx(),
            pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),4.dp.toPx())))
    }
}

fun units(n: Int, noun: String = "item") = "$n $noun" + if(n==1) "" else "s"

@Composable fun UndoBar(c: Counter, onlyRemovals: Boolean = false) {
    val change = c.lastChange?.takeIf { !onlyRemovals || it.removed } ?: return
    HRow(Modifier.clip(controlShape).background(White).padding(start=14.dp)) {
        Text(change.text,Modifier.weight(1f).semantics { liveRegion=LiveRegionMode.Polite },
            maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=Bold)
        TextButton(c::undoChange,Modifier.heightIn(min=56.dp)) {
            Icon(Icons.AutoMirrored.Rounded.Undo,null,Modifier.size(24.dp))
            Spacer(Modifier.width(6.dp))
            Text("Undo",fontWeight=Bold)
        }
    }
}

@Composable fun SwitchBar(options: List<String>, value: String, select: (String) -> Unit) {
    val stacked = compactLayout() && options.size > 2
    val cell: @Composable (String, Modifier) -> Unit = { name, mod ->
        val active = value==name
        Box(mod.heightIn(min=56.dp).clip(controlShape).background(if(active) Green else White)
            .selectable(active,role=Role.Tab) {select(name)}.padding(horizontal=4.dp,vertical=6.dp),
            contentAlignment=Alignment.Center) {
            Text(name,color=if(active) White else Ink,fontWeight=Bold,textAlign=TextAlign.Center)
        }
    }
    if(stacked) Column(Modifier.selectableGroup(),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        options.forEach { cell(it,Modifier.fillMaxWidth()) }
    } else HRow(Modifier.selectableGroup()) { options.forEach { cell(it,Modifier.weight(1f)) } }
}
