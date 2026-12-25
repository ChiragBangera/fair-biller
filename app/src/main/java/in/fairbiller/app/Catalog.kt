package `in`.fairbiller.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

// Dark text is at least 8:1 on every one of these. Order matters: saved items point to a position.
private val tileColors = listOf(
    Color(0xffff9fb0), Color(0xffffd54a), Color(0xff9fd0ff), Color(0xff74dcb8),
    Color(0xffc9b6ff), Color(0xffffab70), Color(0xffc5e85c), Color(0xffe3d3bd)
)
val Item.tint get() = tileColors[color.mod(tileColors.size)]
private val tileShape = RoundedCornerShape(20.dp)
private val tileHeight = 120.dp

@Composable fun ColorMark(item: Item?) {
    if (item == null) return
    val photo = rememberPhoto(item.photo)
    val mark = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
    if (photo != null) Image(photo,null,mark,contentScale=ContentScale.Crop)
    else Box(mark.background(item.tint))
}

@Composable private fun ItemTile(p: Item, count: Int, editing: Boolean, click: () -> Unit) {
    val feedback = keyTap()
    val photo = rememberPhoto(p.photo)
    val picked = count>0 && !editing
    Surface(onClick={feedback(); click()},modifier=Modifier.fillMaxWidth().semantics {
            if(picked) stateDescription = units(count)+" in bill"
        },shape=tileShape,color=p.tint,contentColor=Ink,border=if(picked) BorderStroke(3.dp,Ink) else null) {
        Box(contentAlignment=Alignment.Center) {
            // A long word gets smaller letters instead of breaking in the middle.
            val longWord = p.name.split(' ').maxOf { it.length } > 10
            val name: @Composable (Modifier, Int) -> Unit = { mod, lines ->
                Text(p.name,mod,style=h3.copy(fontSize=if(longWord) 18.sp else 22.sp),textAlign=TextAlign.Center,
                    maxLines=lines,overflow=TextOverflow.Ellipsis)
            }
            if (photo != null) Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Image(photo,null,Modifier.fillMaxWidth().height(tileHeight-44.dp),contentScale=ContentScale.Crop)
                Box(Modifier.heightIn(min=44.dp).padding(horizontal=8.dp,vertical=6.dp),contentAlignment=Alignment.Center) {
                    name(Modifier,2)
                }
            } else Box(Modifier.fillMaxWidth().heightIn(min=tileHeight),contentAlignment=Alignment.Center) {
                name(Modifier.padding(horizontal=10.dp,vertical=16.dp),3)
            }
            if(editing || picked) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(50))
                .background(Ink).defaultMinSize(32.dp,32.dp).padding(horizontal=8.dp),contentAlignment=Alignment.Center) {
                if(editing) Icon(Icons.Rounded.Edit,null,Modifier.size(18.dp),tint=White)
                else Text(count.toString(),style=baseStyle.copy(fontWeight=Bold),color=White)
            }
        }
    }
}

@Composable private fun AddTile(click: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min=tileHeight).clip(tileShape).clickable(role=Role.Button,onClick=click)
        .drawBehind {
            drawRoundRect(Green,style=Stroke(2.5.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(),7.dp.toPx()))),
                cornerRadius=CornerRadius(20.dp.toPx()))
        }.padding(10.dp),contentAlignment=Alignment.Center) {
        Column(horizontalAlignment=Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Add,null,Modifier.size(36.dp),tint=Green)
            Text("Add item",color=Green,style=h3,textAlign=TextAlign.Center)
        }
    }
}

@Composable fun Field(value: String, label: String, modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Text,
                     limit: Int = 48, auto: Boolean = false, onDone: (() -> Unit)? = null, change: (String) -> Unit) {
    val requester = remember { FocusRequester() }
    OutlinedTextField(value,{if (it.length <= limit) change(it)},modifier.fillMaxWidth().focusRequester(requester),
        label = {Text(label)},shape=controlShape,singleLine=true,textStyle=h3,
        colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=FieldEdge,unfocusedLabelColor=Muted,
            focusedContainerColor=White,unfocusedContainerColor=White),
        keyboardOptions=KeyboardOptions(keyboardType=type,
            imeAction=if(onDone == null) ImeAction.Default else ImeAction.Done,
            capitalization=if(type==KeyboardType.Text) KeyboardCapitalization.Words else KeyboardCapitalization.None),
        keyboardActions=if(onDone == null) KeyboardActions.Default else KeyboardActions(onDone={onDone()}))
    if(auto) LaunchedEffect(Unit) { requester.requestFocus() }
}
@Composable fun Search(value: String, hint: String, auto: Boolean = false, change: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    OutlinedTextField(value, change, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint },
        placeholder = {Text(hint, color=Muted)}, shape=controlShape, singleLine = true, textStyle=h3,
        colors=OutlinedTextFieldDefaults.colors(unfocusedBorderColor=FieldEdge, focusedContainerColor=White,unfocusedContainerColor=White),
        leadingIcon={Icon(Icons.Rounded.Search,null,Modifier.size(28.dp),tint=Muted)},
        trailingIcon={if(value.isNotEmpty()) IconButton({change("")}) {Icon(Icons.Rounded.Close,"Clear search")}})
    if(auto) LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable fun Catalog(c: Counter) {
    val categories = c.setup.categories
    val focus = LocalFocusManager.current
    val visible = c.setup.items.filter {
        (categories.isEmpty() || c.category.isEmpty() || it.group==c.category) && it.name.contains(c.query.trim(),true)
    }
    val grid=rememberLazyGridState()
    val counts=remember(c.draft.lines) { c.draft.lines.groupBy {it.name}.mapValues { (_,lines) -> lines.sumOf {it.qty} } }
    LaunchedEffect(c.query,c.category) { grid.scrollToItem(0) }
    fun add() { focus.clearFocus(); c.product=null; c.sheet=Sheet.ITEM }
    Column(Modifier.fillMaxSize().imePadding()) {
        if(c.searching) Box(Modifier.padding(16.dp,4.dp,16.dp,8.dp)) {
            Search(c.query,"Search items",true) { c.query=it }
        }
        if(categories.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=6.dp),
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            (listOf("")+categories).forEach { g -> Tag(g.ifEmpty { "All items" },c.category==g) {c.category=g} }
        }
        LazyVerticalGrid(GridCells.Fixed(if(oneColumn()) 1 else 2),Modifier.weight(1f),state=grid,
            contentPadding=PaddingValues(16.dp,6.dp,16.dp,16.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp), horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(showsUpdate(c)) item(span={GridItemSpan(maxLineSpan)}) { UpdateNotice(c.updates) }
            if(c.setup.items.isEmpty()) item(span={GridItemSpan(maxLineSpan)}) {
                Empty(Icons.Rounded.Storefront,"What do you sell?","Add each item once. Then tap it to sell.")
            } else if(visible.isEmpty()) item(span={GridItemSpan(maxLineSpan)}) {
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    Empty(Icons.Rounded.SearchOff,"Nothing found","Try another name.")
                    Action("Show all items",outline=true) { c.category="";c.query="";c.searching=false }
                }
            }
            items(visible,key={it.name}) { p ->
                ItemTile(p,counts[p.name]?:0,c.editing) {
                    focus.clearFocus()
                    if(c.editing) { c.product=p; c.sheet=Sheet.ITEM }
                    else { c.query=""; c.searching=false; c.sell(p) }
                }
            }
            if(c.query.isBlank()) item(key="+",span=if(c.setup.items.isEmpty()) {{GridItemSpan(maxLineSpan)}} else null) { AddTile(::add) }
        }
        SellDock(c)
    }
}

// The bill so far and the way to it. Nothing shows until there is something to pay for.
@Composable private fun SellDock(c: Counter) {
    val bill=c.draft
    if(bill.lines.isEmpty() && c.lastChange==null) return
    val feedback=keyTap()
    Column(Modifier.fillMaxWidth().padding(16.dp,4.dp,16.dp,12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        UndoBar(c)
        if(bill.lines.isNotEmpty()) Button({feedback(); c.checkout()},Modifier.fillMaxWidth().heightIn(min=72.dp),shape=corners,
            enabled=!c.busy,contentPadding=PaddingValues(horizontal=20.dp,vertical=10.dp)) {
            val total=if(bill.lines.all {it.valid}) money(bill.total) else "—"
            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterStart) { Amount(total,color=White,max=30) }
            Text("Bill",style=h3.copy(fontSize=22.sp))
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward,null,Modifier.size(30.dp))
        }
    }
}

@Composable fun MenuRow(label: String, icon: ImageVector, detail: String = "", click: () -> Unit) {
    HRow(Modifier.clip(controlShape).clickable(role=Role.Button,onClick=click).background(Paper).heightIn(min=68.dp).padding(16.dp,8.dp)) {
        Icon(icon,null,Modifier.size(30.dp),tint=Green)
        Column(Modifier.weight(1f)) {
            Text(label,style=h3)
            if(detail.isNotEmpty()) Hint(detail)
        }
        Icon(Icons.Rounded.ChevronRight,null,Modifier.size(28.dp),tint=Muted)
    }
}

@Composable fun Menu(c: Counter) {
    val ctx=LocalContext.current
    SheetHeading("Menu",c)
    if(c.setup.items.isNotEmpty()) {
        MenuRow("Search items",Icons.Rounded.Search) { c.sheet=null; c.query=""; c.searching=true }
        MenuRow("Change items",Icons.Rounded.Edit,"Name, photo or remove") { c.sheet=null; c.query=""; c.searching=false; c.editing=true }
    }
    MenuRow("Event",Icons.Rounded.Storefront,c.setup.event.ifBlank { "No event" }) { c.sheet=Sheet.EVENT }
    MenuRow("Share app",Icons.Rounded.Share,"Send download link") { c.sheet=null; shareApp(ctx) }
    MenuRow("Settings",Icons.Rounded.Settings,"Bank, stall name") { c.sheet=null; c.editing=false; c.page=Page.SETTINGS }
}

@Composable fun ItemForm(c: Counter) {
    val old = c.product
    val ctx = LocalContext.current
    var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
    var group by rememberSaveable { mutableStateOf(old?.group.orEmpty()) }
    var photo by rememberSaveable { mutableStateOf(old?.photo) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // A photo that is replaced before saving is never used, so do not keep it.
    fun usePhoto(next: String?) { if(photo!=old?.photo) deletePhoto(ctx,photo); photo=next }
    val source = rememberPhotoSource(c) { usePhoto(it) }
    val normalized = proper(name)
    val duplicate = c.setup.items.any { it != old && it.name==normalized }
    SheetHeading(if(deleting) "Remove "+old?.name+"?" else if(old==null) "Add item" else "Change item",c)
    if(deleting) {
        Text("Old bills will still show it.")
        Action("Remove",Icons.Rounded.DeleteOutline,Modifier.fillMaxWidth(),danger=true) {
            c.update(c.setup.copy(items=c.setup.items.filterNot { it==old })) {
                deletePhoto(ctx,old?.photo)
                c.category=""; c.query=""; c.editing=false
            }
        }
        Action("Keep it",modifier=Modifier.fillMaxWidth(),outline=true) { deleting=false }
        return
    }
    val canSave = normalized.isNotEmpty() && !duplicate && !c.busy
    fun saveItem() {
        if(!canSave) return
        val color=old?.color ?: ((c.setup.items.maxOfOrNull {it.color} ?: -1)+1)
        val item=Item(normalized,color,proper(group),photo)
        val updated=if(old==null) c.setup.items+item else c.setup.items.map { if(it==old) item else it }
        c.update(c.setup.copy(items=updated)) {
            if(old?.photo!=item.photo) deletePhoto(ctx,old?.photo)
            if(c.editingBill==null) c.showNewBill() else c.sheet=null
        }
    }
    Field(name,"Item name",auto=old==null,onDone=::saveItem) { name=it }
    if(duplicate) Hint("You already have $normalized.",color=Red)
    val picture=rememberPhoto(photo)
    if(picture!=null) HRow {
        Image(picture,"Photo of the item",Modifier.size(96.dp).clip(controlShape),contentScale=ContentScale.Crop)
        SmallAction("Remove photo",Icons.Rounded.Close,tone=Red) { usePhoto(null) }
    } else {
        val buttons: @Composable (Modifier) -> Unit = { mod ->
            Action("Take photo",Icons.Rounded.PhotoCamera,mod,outline=true) { focus.clearFocus(); source.take() }
            Action("My photos",Icons.Rounded.PhotoLibrary,mod,outline=true) { focus.clearFocus(); source.pick() }
        }
        if(compactLayout()) buttons(Modifier.fillMaxWidth()) else HRow { buttons(Modifier.weight(1f)) }
    }
    if (c.setup.useCategories) {
        Field(group,"Group (optional)",limit=24,onDone=::saveItem) { group=it }
        val categories=c.setup.categories
        if(categories.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            categories.forEach { g ->
                Tag(g,proper(group)==g) {group=if(proper(group)==g) "" else g}
            }
        }
    }
    BigAction("Save item",Icons.Rounded.Check,enabled=canSave,click=::saveItem)
    if(old!=null) TextButton({deleting=true},Modifier.fillMaxWidth().heightIn(min=56.dp)) {
        Icon(Icons.Rounded.DeleteOutline,null,Modifier.size(24.dp),tint=Red)
        Spacer(Modifier.width(8.dp))
        Text("Remove item",color=Red,fontWeight=Bold)
    }
}
