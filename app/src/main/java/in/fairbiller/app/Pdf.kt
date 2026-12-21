package `in`.fairbiller.app

import android.content.ClipData
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.LocalDate

sealed class Document(val filename: String) {
    class Receipt(val bill: Bill) : Document("Bill-${bill.number}-${bill.date}.pdf")
    class Report(val bills: List<Bill>, val filter: Filter, val stall: String, val byItem: Boolean) :
        Document("Sales-" + (if (byItem) "items" else "bills") + "-${LocalDate.now()}.pdf")
}

@Composable fun savePdf(c: Counter, doc: Document): () -> Unit {
    val scope=rememberCoroutineScope()
    val ctx=LocalContext.current
    val launch=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if(uri!=null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(ctx.contentResolver.openOutputStream(uri)).use { renderPdf(doc,it) }
                }
                c.sheet=null
                c.toast("PDF saved")
            } catch (e: Exception) { c.toast("Could not save PDF. Check the folder and free space.") }
        }
    }
    return { launch.launch(doc.filename) }
}

@Composable fun sharePdf(c: Counter, doc: Document, whatsAppPhone: String? = null): () -> Unit {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    return {
        scope.launch {
            try {
                val file=withContext(Dispatchers.IO) {
                    val dir=File(ctx.cacheDir,"receipts").apply {mkdirs()}
                    dir.listFiles()?.filter { it.lastModified()<System.currentTimeMillis()-86400000L }?.forEach {it.delete()}
                    File(dir,doc.filename).also {file -> file.outputStream().use {renderPdf(doc,it)}}
                }
                val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".files",file)
                val send=Intent(Intent.ACTION_SEND).apply {
                    type="application/pdf"
                    putExtra(Intent.EXTRA_STREAM,uri)
                    clipData=ClipData.newRawUri("Bill PDF",uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val number=whatsAppPhone?.let(::whatsAppNumber)
                if (number != null) openWhatsApp(ctx, c, whatsAppPdfShare(uri, number), fallback = send)
                else ctx.startActivity(Intent.createChooser(send,"Share bill"))
            } catch (e: Exception) { c.toast("Could not share. Try saving the PDF instead.") }
        }
    }
}

fun renderPdf(doc: Document, output: OutputStream) {
    val pdf = PdfDocument()
    try {
        val report = doc as? Document.Report
        val b = (doc as? Document.Receipt)?.bill
        val width = if(report!=null) 842 else 595
        val height = if(report!=null) 595 else 842
        val margin = 32f
        val right = width - margin
        val ink = Color.rgb(19,44,37)
        val green = Color.rgb(10,70,59)
        val light = Color.rgb(228,241,236)
        val muted = Color.rgb(68,94,85)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        var page: PdfDocument.Page?=null
        var y=0f
        var num=0
        fun printText(text:String,x:Float, baseline:Float, size:Float=10f, bold:Boolean=false, color:Int=ink, end:Boolean=false) {
            paint.color=color
            paint.textSize=size
            paint.typeface=if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.textAlign=if(end) Paint.Align.RIGHT else Paint.Align.LEFT
            page!!.canvas.drawText(text,x,baseline,paint)
        }
        fun bar(top:Float, h:Float, color:Int) {
            paint.color=color
            page!!.canvas.drawRect(margin,top,right,top+h,paint)
        }
        val itemReport=report?.byItem==true
        val headers=when {
            b!=null -> listOf("Item","Qty","Price","Item discount","Amount")
            itemReport -> listOf("Date & time","Bill","Event","Item","Qty","Price","Item discount","Net sales")
            else -> listOf("Date & time","Bill","Event","Customer","Mode","Gross","Item discount","Net sales")
        }
        val widths=when {
            b!=null -> listOf(199,44,92,94,102)
            itemReport -> listOf(91,58,125,148,38,94,106,118)
            else -> listOf(91,58,119,125,67,100,100,118)
        }
        val alignFrom=if(b!=null) 1 else if(itemReport) 4 else 5
        fun wrap(text:String,max:Float,size:Float=10f):List<String> {
            paint.textSize=size
            paint.typeface=Typeface.DEFAULT
            return text.split('\n').flatMap { line ->
                var rest=line
                buildList {
                    do {
                        var take=paint.breakText(rest,true,max,null).coerceAtLeast(1).coerceAtMost(rest.length)
                        if(take<rest.length) {
                            val space=rest.lastIndexOf(' ',take)
                            if(space>0) take=space
                        }
                        add(rest.take(take))
                        rest=rest.drop(take).trimStart()
                    } while(rest.isNotEmpty())
                }
            }
        }
        fun begin() {
            page?.let {pdf.finishPage(it)}
            page=pdf.startPage(PdfDocument.PageInfo.Builder(width,height,++num).create())
            printText("Fair Biller",margin,height-20f,9f,true,green)
            printText("Page $num",right,height-20f,9f,false,muted,true)
            bar(height-35f,1f,light)
            val title=if(b!=null) "Bill "+b.code else if(itemReport) "Item sales" else "Bill sales"
            printText(title,margin,49f,20f,true,green)
            printText(if(b!=null) "PAID  /  "+b.payment else "INR",right,49f,11f,true,green,true)
            y=69f
            val details=if(b!=null) listOf(b.stall,b.date.format(dateFmt)+"   "+b.time.format(timeFmt),
                b.event,listOf(b.sale.customer,b.sale.phone).filter {it.isNotBlank()}.joinToString("   "))
                else listOf(report!!.stall,report.filter.label+"   /   "+report.filter.eventLabel,
                    if(itemReport) "Item discount includes each item's share of the total discount." else "")
            details.filter {it.isNotBlank()}.forEach { str ->
                wrap(str,right-margin,11f).forEach {printText(it,margin,y,11f,false,muted); y+=15f}
            }
            y+=4f
            bar(y,24f,green)
            var x=margin
            headers.forEachIndexed { i,h ->
                val end=i>=alignFrom
                printText(h,if(end) x+widths[i]-7f else x+7f,y+16f,10f,true,Color.WHITE,end)
                x+=widths[i]
            }
            y+=24f
        }
        var rowsLeft = when {
            b != null -> b.sale.lines.size
            itemReport -> report.bills.sumOf { it.sale.lines.size }
            else -> report!!.bills.size
        }
        fun row(values: List<String>) {
            val cells=values.mapIndexed {i,v -> wrap(v,widths[i]-14f)}
            val h=cells.maxOf {it.size}*13f+13
            // Move the final row with its totals instead of printing a page of empty headings.
            val reserve = if (--rowsLeft > 0) 0 else if (b != null) 126 else 72
            if(y+h+reserve>height-44) begin()
            var x=margin
            cells.forEachIndexed {i,lines ->
                lines.forEachIndexed {j,text ->
                    val end=i>=alignFrom
                    printText(text,if(end) x+widths[i]-7f else x+7f,y+16f+j*13,10f,false,ink,end)
                }
                x+=widths[i]
            }
            y+=h
            bar(y,1f,light)
        }
        fun summary(values: List<Pair<String,Long>>) {
            if(y+values.size*27+18>height-44) begin()
            y+=12f
            values.forEachIndexed { i,(label,value) ->
                val last=i==values.lastIndex
                if(last) bar(y,27f,light)
                printText(label,margin+7f,y+18f,12f,last,green)
                printText(money(value),right-7f,y+18f,12f,true,green,true)
                y+=27f
            }
        }
        begin()
        if(b!=null) {
            val s=b.sale
            s.lines.forEach {
                row(listOf(it.name,it.qty.toString(),money(it.price),money(it.saving),money(it.subtotal)))
            }
            summary(listOf("Gross" to s.gross,"Item discounts" to s.gross-s.subtotal,
                "Total discount" to s.billOff,"Total paid" to s.total))
        } else if(report!=null) {
            for (bill in report.bills) {
                val common=listOf(bill.date.format(dateFmt)+"\n"+bill.time.format(timeFmt),bill.code,bill.event.ifBlank{"No event"})
                val s=bill.sale
                if(itemReport) {
                    val shares=s.allocations()
                    s.lines.forEachIndexed { i,line ->
                        row(common+listOf(line.name,line.qty.toString(),money(line.price),
                            money(line.saving+shares[i]),money(line.subtotal-shares[i])))
                    }
                } else row(common+listOf(s.customer.ifBlank{"—"},bill.payment,money(s.gross),money(s.saved),money(s.total)))
            }
            summary(listOf("Total discounts" to report.bills.sumOf{it.sale.saved},
                "Total sales" to report.bills.sumOf{it.sale.total}))
        }
        pdf.finishPage(page!!)
        pdf.writeTo(output)
    } finally {
        pdf.close()
    }
}
