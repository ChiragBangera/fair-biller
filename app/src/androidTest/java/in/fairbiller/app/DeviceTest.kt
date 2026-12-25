package `in`.fairbiller.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun tap(t:String) {compose.onNode(hasText(t) and hasClickAction()).performClick()}
    private fun scrollTap(t:String) {compose.onNode(hasText(t) and hasClickAction()).performScrollTo().performClick()}
    private fun icon(t:String) {compose.onNodeWithContentDescription(t).performClick()}
    private fun key(digits:String) {digits.forEach {
        compose.onNode(hasText(it.toString()) and hasClickAction() and hasAnyAncestor(hasTestTag("keypad"))).performScrollTo().performClick() }}
    private fun type(label:String, text:String) {compose.onNodeWithText(label).performTextInput(text)}
    private fun open(name:String=referenceId()): Counter {
        lateinit var c:Counter
        compose.runOnUiThread { c=Counter(ctx.applicationContext as Application,Ledger(ctx,name)) }
        return c
    }
    private fun start(scale: Float = 1f): Counter {
        val c=open()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,scale)) { FairBiller(c) }
        }
        compose.waitUntil(20000) {c.ready}
        return c
    }
    private fun setup(c: Counter, value: Setup) {
        compose.runOnIdle { c.update(value) }
        compose.waitUntil(20000) { c.setup==value && !c.busy }
    }
    private fun bill(c: Counter, sale: Sale) {
        compose.runOnIdle { c.draft=sale; c.checkout() }
        compose.waitForIdle()
    }
    private fun paid(c: Counter, count: Int = 1) =
        compose.waitUntil(20000) { c.bills.size==count && !c.busy && c.page==Page.RECEIPT }

    @Test fun cashSaleFromFirstItemToSales() {
        val c=start()
        compose.onNodeWithText("What do you sell?").assertExists()
        for((i,name) in listOf("saree","kurti").withIndex()) {
            tap("Add item")
            type("Item name",name)
            scrollTap("Save item")
            compose.waitUntil(20000) { c.setup.items.size==i+1 && c.sheet==null && !c.busy }
        }
        assertEquals(listOf("Saree","Kurti"),c.setup.items.map {it.name})
        assertNotEquals(c.setup.items[0].color,c.setup.items[1].color)
        compose.onNodeWithText("Bill").assertDoesNotExist()
        tap("Menu"); tap("Event")
        type("Event name","winter fair")
        scrollTap("Add event")
        compose.waitUntil(20000) {c.setup.event=="Winter Fair" && !c.busy}
        tap("Saree"); key("1200"); scrollTap("Add")
        tap("Kurti"); key("250"); scrollTap("Add")
        tap("Bill")
        tap("Discount"); key("30"); scrollTap("Save")
        assertEquals(142000L,c.draft.total)
        tap("Cash")
        assertTrue(c.bills.isEmpty())
        compose.onNodeWithText("Take").assertIsDisplayed()
        compose.onAllNodesWithText("₹1,420").onFirst().assertIsDisplayed()
        tap("Money received")
        paid(c)
        compose.onNodeWithText("Paid").assertIsDisplayed()
        val saved=c.bills.first()
        assertEquals(142000L,saved.sale.total)
        assertEquals(3000L,saved.sale.saved)
        assertEquals("Winter Fair",saved.event)
        assertEquals("Cash",saved.payment)
        tap("Next customer")
        compose.onNodeWithText("Winter Fair").assertExists()
        tap("Bills")
        icon("Open bill "+saved.code)
        compose.onNodeWithText("Share PDF").assertExists()
        icon("Back")
        tap("Sales")
        compose.onAllNodesWithText("₹1,420").assertCountEquals(2) // Total and Cash.
        compose.onNodeWithText("₹0").assertExists()
        tap("More")
        scrollTap("Export PDF")
        tap("Item by item")
        compose.onNodeWithText("Save PDF").assertExists()
    }

    @Test fun qrAsksForBankOnceThenTakesPayment() {
        val c=start()
        bill(c,Sale(listOf(Line("Honey",34500))))
        tap("QR")
        type("Bank name","SBI"); type("Your name on UPI","Vendor"); type("UPI ID","vendor@bank")
        scrollTap("Save bank")
        compose.waitUntil(20000) { c.page==Page.QR && !c.busy }
        val qr=compose.onNodeWithContentDescription("UPI QR for ₹345")
        val box=qr.getUnclippedBoundsInRoot()
        assertEquals("QR is not square",(box.right-box.left).value,(box.bottom-box.top).value,1f)
        assertTrue("QR is only ${box.right-box.left} wide",box.right-box.left>=280.dp)
        assertEquals("QR is cut off",box,qr.getBoundsInRoot())
        compose.onNodeWithText("Check your SBI app for the money.").assertExists()
        icon("Back")
        assertEquals(Page.REVIEW,c.page)
        assertTrue(c.bills.isEmpty())
        tap("QR"); tap("Money received")
        paid(c)
        assertEquals("UPI",c.bills.first().payment)
        assertEquals("vendor@bank",c.bills.first().bank?.upi)
    }

    @Test fun changingBankUsesANewReference() {
        val c=start()
        val banks=listOf(Bank("First","Vendor","first@bank"),Bank("Second","Vendor","second@bank"))
        setup(c,Setup(banks=banks))
        bill(c,Sale(listOf(Line("Honey",34500))))
        tap("QR")
        val before=c.reference
        scrollTap("First  ·  Change")
        tap("Second")
        assertEquals(banks[1],c.payBank)
        assertNotEquals(before,c.reference)
        tap("Money received")
        paid(c)
        assertEquals("second@bank",c.bills.first().bank?.upi)
    }

    @Test fun billLinesAreChangedOneAtATime() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",59900),Line("Kurti",88800),Line("Saree",22200))))
        compose.onNodeWithTag("line-2").performScrollTo().performClick()
        compose.onNodeWithTag("price").assertTextEquals("₹222")
        key("590") // The first key replaces the old price.
        icon("Increase quantity of Saree")
        scrollTap("Save")
        assertEquals(listOf(59900L to 1,88800L to 1,59000L to 2),c.draft.lines.map {it.price to it.qty})
        compose.onNodeWithTag("line-0").performScrollTo().performClick()
        scrollTap("Remove")
        assertEquals(listOf("Kurti","Saree"),c.draft.lines.map {it.name})
        tap("Undo")
        assertEquals(3,c.draft.lines.size)
    }

    @Test fun discountCannotPassTheBill() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",100000))))
        tap("Discount"); key("1500")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        icon("Percent")
        repeat(2) { icon("Backspace") }
        compose.onNodeWithText("Customer pays ₹850").assertExists()
        scrollTap("Save")
        assertEquals(85000L,c.draft.total)
        // Making the bill smaller afterwards must not allow a negative payment.
        compose.runOnIdle { c.draft=c.draft.copy(discount=Discount(200000)) }
        compose.onNode(hasText("Cash") and hasClickAction()).assertIsNotEnabled()
        compose.onNode(hasText("QR") and hasClickAction()).assertIsNotEnabled()
    }

    @Test fun freeBillNeedsNoPayment() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",100000)),Discount(10000,true)))
        compose.onNodeWithText("Cash").assertDoesNotExist()
        tap("Save bill")
        paid(c)
        assertEquals("Free",c.bills.first().payment)
    }

    @Test fun clearedBillComesBackWithUndo() {
        val c=start()
        val original=Sale(listOf(Line("Saree",59900,2)),Discount(1500),"Asha","9876543210")
        bill(c,original)
        tap("Clear"); tap("Clear bill")
        assertEquals(Sale(),c.draft)
        assertEquals(Page.SHOP,c.page)
        tap("Undo")
        assertEquals(original,c.draft)
        assertEquals(Page.REVIEW,c.page)
    }

    @Test fun recentPriceFillsInOneTap() {
        val c=start()
        setup(c,Setup(items=listOf(Item("Honey"))))
        bill(c,Sale(listOf(Line("Honey",25000))))
        compose.runOnIdle { c.record(null) }
        paid(c)
        tap("Next customer"); tap("Honey")
        icon("Usual price ₹250")
        scrollTap("Add")
        assertEquals(listOf(Line("Honey",25000)),c.draft.lines)
    }

    @Test fun unfinishedBillSurvivesTheAppClosing() {
        val name=referenceId()
        val sale=Sale(listOf(Line("Saree",59900,2)),Discount(1500),"Asha","9876543210")
        val first=open(name)
        compose.waitUntil(20000) { first.ready }
        compose.runOnIdle { first.draft=sale }
        compose.waitUntil(20000) { Ledger(ctx,name).use { it.loadDraft() }==sale }
        val second=open(name)
        compose.waitUntil(20000) { second.ready }
        assertEquals(sale,second.draft)
        // Once paid, it must not come back.
        compose.runOnIdle { second.checkout(); second.record(null) }
        compose.waitUntil(20000) { second.bills.size==1 && !second.busy }
        val third=open(name)
        compose.waitUntil(20000) { third.ready }
        assertEquals(Sale(),third.draft)
        assertEquals(1,third.bills.size)
        ctx.deleteDatabase(name)
    }

    @Test fun whatsAppAsksForAMissingNumberAndKeepsIt() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",59000))))
        compose.runOnIdle { c.record(null) }
        paid(c)
        compose.onNodeWithText("Change number").assertDoesNotExist()
        tap("Share on WhatsApp")
        compose.onNodeWithText("Open WhatsApp").assertIsNotEnabled()
        type("Mobile number","1234567890")
        compose.onNodeWithText("Check this number.").assertExists()
        compose.onNodeWithText("Mobile number").performTextReplacement("98765 43210")
        compose.onNodeWithText("Open WhatsApp").assertIsEnabled()
        // Save the number without leaving the app for WhatsApp.
        compose.runOnIdle { c.setPhone(c.activeBill!!,"98765 43210") {} }
        compose.waitUntil(20000) { c.sheet==null && !c.busy }
        assertEquals("98765 43210",c.bills.first().sale.phone)
        assertEquals(59000L,c.bills.first().sale.total)
        val uri=whatsAppMessage(c.bills.first()).data!!
        assertEquals("wa.me",uri.host)
        assertEquals("/919876543210",uri.path)
        assertEquals(c.bills.first().receiptText(),uri.getQueryParameter("text"))
        compose.onNodeWithText("Change number").assertExists()
        compose.onNodeWithText("Send as text").assertExists()
    }

    @Test fun whatsAppGetsThePdfForTheCustomersChat() {
        val bill=Bill(Sale(listOf(Line("Saree",59000)),customer="Asha",phone="98765 43210"),
            "Winter Fair","Lakshmi Stores","Cash",billNo="LS-WF-2026-0001")
        val file=savedPdf(ctx,Document.Receipt(bill))
        val uri=pdfUri(ctx,file)
        val intent=whatsAppPdf(bill,uri)
        assertEquals(Intent.ACTION_SEND,intent.action)
        assertEquals("application/pdf",intent.type)
        assertEquals("919876543210@s.whatsapp.net",intent.getStringExtra("jid"))
        assertEquals(bill.caption(),intent.getStringExtra(Intent.EXTRA_TEXT))
        @Suppress("DEPRECATION") val sent=intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        assertEquals(uri,sent)
        // WhatsApp can read the file only with both of these.
        assertEquals(uri,intent.clipData!!.getItemAt(0).uri)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION!=0)
        assertEquals("Bill-LS-WF-2026-0001.pdf",file.name)
        ctx.contentResolver.openFileDescriptor(uri,"r")!!.use { fd -> PdfRenderer(fd).use { assertEquals(1,it.pageCount) } }
        // The phone's share list has no customer to open.
        assertNull(pdfShare(uri).getStringExtra("jid"))
        assertThrows(IllegalArgumentException::class.java) { whatsAppPdf(bill.copy(sale=bill.sale.copy(phone="123")),uri) }
    }

    @Test fun ledgerUpdatesAndDeletesBills() {
        val name=referenceId()
        Ledger(ctx,name).use { db ->
            val first=db.record(Bill(Sale(listOf(Line("Saree",59900)),customer="Asha",phone="9876543210"),
                "Winter Fair","Lakshmi Stores","Cash",timestamp="2026-12-23T10:00:00"))
            val second=db.record(Bill(Sale(listOf(Line("Kurti",25000)),customer="Ravi"),
                "Winter Fair","Lakshmi Stores","Cash",timestamp="2026-12-23T11:00:00"))
            val edited=first.copy(sale=Sale(listOf(Line("Saree",65000,2)),Discount(5000),customer="Asha",phone="9876543210"),
                event="Diwali",payment="UPI",bank=Bank("SBI","Lakshmi","ls@bank"))
            assertEquals(edited,db.updateBill(edited))
            assertEquals(listOf(second,edited),db.listBills())
            assertTrue(runCatching { db.updateBill(edited.copy(sale=edited.sale.copy(lines=emptyList()))) }.isFailure)
            db.deleteBill(second)
            assertEquals(listOf(edited),db.listBills())
            assertTrue(runCatching { db.deleteBill(second) }.isFailure)
        }
        ctx.deleteDatabase(name)
    }

    @Test fun deletedBillNumbersAreNotReused() {
        val name=referenceId()
        fun bill()=Bill(Sale(listOf(Line("Bag",100))),"Winter Fair","Lakshmi Stores","Cash",timestamp="2026-12-23T10:00:00")
        Ledger(ctx,name).use { db ->
            val first=db.record(bill())
            val second=db.record(bill())
            assertEquals("LS-WF-2026-0001",first.code)
            assertEquals("LS-WF-2026-0002",second.code)
            db.deleteBill(second)
            assertEquals("LS-WF-2026-0003",db.record(bill()).code)
        }
        Ledger(ctx,name).use { db ->
            assertEquals("LS-WF-2026-0004",db.record(bill()).code)
            assertEquals(listOf("LS-WF-2026-0004","LS-WF-2026-0003","LS-WF-2026-0001"),db.listBills().map { it.code })
        }
        ctx.deleteDatabase(name)
    }

    @Test fun upgradeFromV2AddsSeriesTableAndKeepsBills() {
        val name=referenceId()
        fun bill()=Bill(Sale(listOf(Line("Bag",12500))),"Market","Stall","Cash",timestamp="2026-12-23T10:00:00")
        Ledger(ctx,name).use { db ->
            val first=db.record(bill())
            assertEquals("STA-MAR-2026-0001",first.code)
            db.writableDatabase.execSQL("DROP TABLE series")
            db.writableDatabase.version=2
        }
        Ledger(ctx,name).use { db ->
            assertEquals(1,db.listBills().size)
            val next=db.record(bill())
            assertEquals("STA-MAR-2026-0002",next.code)
            assertNotNull(db.readableDatabase.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='series'",null).use {
                if(it.moveToFirst()) it.getString(0) else null
            })
        }
        ctx.deleteDatabase(name)
    }

    @Test fun renamingEventUpdatesBillsAndKeepsBillNumbers() {
        val name=referenceId()
        val setup=Setup(events=listOf("Winter Fair","Diwali"),event="Winter Fair")
        Ledger(ctx,name).use { db ->
            db.saveSetup(setup)
            val first=db.record(Bill(Sale(listOf(Line("Saree",59000))),"Winter Fair","Lakshmi Stores","Cash",timestamp="2026-12-23T10:00:00"))
            val second=db.record(Bill(Sale(listOf(Line("Kurti",25000))),"Diwali","Lakshmi Stores","Cash",timestamp="2026-12-23T11:00:00"))
            val renamed=setup.copy(events=listOf("Winter Carnival","Diwali"),event="Winter Carnival")
            val list=db.renameEvent(renamed,"Winter Fair","Winter Carnival")
            assertEquals(listOf(second,first.copy(event="Winter Carnival")),list)
            assertEquals(first.billNo,list.last().billNo)
        }
        Ledger(ctx,name).use { db ->
            assertEquals(listOf("Winter Carnival","Diwali"),db.loadSetup().events)
            assertEquals("Winter Carnival",db.loadSetup().event)
            assertEquals(listOf("Diwali","Winter Carnival"),db.listBills().map { it.event })
            assertEquals(listOf("LS-DIW-2026-0001","LS-WF-2026-0001"),db.listBills().map { it.code })
        }
        ctx.deleteDatabase(name)
    }

    @Test fun shareAppIntentCarriesLatestDownloadLink() {
        val intent=appShareIntent()
        assertEquals(Intent.ACTION_SEND,intent.action)
        assertEquals("text/plain",intent.type)
        assertEquals(appShareMessage(),intent.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue(intent.getStringExtra(Intent.EXTRA_TEXT)!!.contains("releases/latest"))
    }

    @Test fun billNumbersCountWithinShopEventAndYear() {
        val name=referenceId()
        fun paid(stall: String, event: String, year: Int=2026)=
            Bill(Sale(listOf(Line("Bag",100))),event,stall,"Cash",timestamp="$year-12-22T10:00:00")
        Ledger(ctx,name).use {
            // A bill made before this numbering stays as it was.
            it.writableDatabase.execSQL("INSERT INTO bills(ref,content) VALUES('old',?)",
                arrayOf(com.google.gson.Gson().toJson(paid("Lakshmi Stores","Winter Fair"))))
            fun next(stall: String, event: String, year: Int=2026)=it.record(paid(stall,event,year)).code
            assertEquals("LS-WF-2026-0001",next("Lakshmi Stores","Winter Fair"))
            assertEquals("LS-WF-2026-0002",next("Lakshmi Stores","Winter Fair"))
            assertEquals("LS-DIW-2026-0001",next("Lakshmi Stores","Diwali"))
            assertEquals("LS-WF-2027-0001",next("Lakshmi Stores","Winter Fair",2027))
            assertEquals("LS-2026-0001",next("Lakshmi Stores",""))
            // Another event with the same initials shares the count, so no number repeats.
            assertEquals("LS-WF-2026-0003",next("Lakshmi Stores","Wedding Fair"))
        }
        Ledger(ctx,name).use {
            assertEquals("LS-WF-2026-0004",it.record(paid("Lakshmi Stores","Winter Fair")).code)
            assertEquals("#0001",it.listBills().last().code)
            assertEquals(8,it.listBills().map(Bill::code).toSet().size)
        }
        ctx.deleteDatabase(name)
    }

    private fun offer(c: Counter, version: String) = compose.runOnIdle { c.updates.found("""{"tag_name":"v$version","assets":[{
        "name":"Fair-Biller-$version.apk","size":10,"digest":"sha256:${"a".repeat(64)}",
        "browser_download_url":"https://github.com/ChiragBangera/fair-biller/releases/download/v$version/Fair-Biller-$version.apk"}]}""") }

    @Test fun updateIsOfferedBetweenSalesOnly() {
        ctx.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().clear().commit()
        val c=start(2f)
        offer(c,c.updates.current)
        compose.onNodeWithText("Update ready").assertDoesNotExist()
        offer(c,"99.0")
        compose.onNodeWithText("Update ready").assertIsDisplayed()
        compose.runOnIdle { c.draft=Sale(listOf(Line("Bag",100))) }
        compose.onNodeWithText("Update ready").assertDoesNotExist()
        compose.runOnIdle { c.draft=Sale() }
        scrollTap("Later")
        compose.onNodeWithText("Update ready").assertDoesNotExist()
        // It stays available in Settings.
        compose.runOnIdle { c.page=Page.SETTINGS }
        compose.onNodeWithText("Update").performScrollTo().assertHasClickAction()
        ctx.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun phoneSavedOnABillIsStored() {
        val name=referenceId()
        val saved=Ledger(ctx,name).use {
            val bill=it.record(Bill(Sale(listOf(Line("Bag",12500))),"Market","Stall","Cash"))
            it.setPhone(bill," 9876543210 ")
        }
        Ledger(ctx,name).use { assertEquals(listOf(saved),it.listBills()) }
        assertEquals("9876543210",saved.sale.phone)
        ctx.deleteDatabase(name)
    }

    @Test fun photosAreShrunkAndMissingOnesFallBackToTheName() {
        val source=File(ctx.cacheDir,"big.jpg")
        source.outputStream().use {
            android.graphics.Bitmap.createBitmap(3000,2000,android.graphics.Bitmap.Config.ARGB_8888)
                .compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it)
        }
        val name=keepPhoto(ctx,android.net.Uri.fromFile(source))
        val kept=File(File(ctx.filesDir,"photos"),name)
        val image=android.graphics.BitmapFactory.decodeFile(kept.path)
        assertEquals(640,minOf(image.width,image.height))
        source.writeText("not a picture")
        assertTrue(runCatching { keepPhoto(ctx,android.net.Uri.fromFile(source)) }.isFailure)
        val c=start()
        setup(c,Setup(items=listOf(Item("Pickle",photo=name),Item("Ghost",1,photo="gone.jpg"))))
        compose.onNodeWithText("Pickle").assertIsDisplayed()
        compose.onNodeWithText("Ghost").assertIsDisplayed()
        deletePhoto(ctx,name)
        assertFalse(kept.exists())
    }

    @Test fun largestTextKeepsPaymentReachable() {
        val c=start(2f)
        val bank=Bank("SBI","Vendor","vendor@bank")
        setup(c,Setup(items=listOf(Item("Embroidered Kurta")),banks=listOf(bank)))
        tap("Embroidered Kurta"); key("1200"); scrollTap("Add")
        tap("Bill")
        val root=compose.onRoot().getUnclippedBoundsInRoot()
        for(label in listOf("Cash","QR")) {
            val b=compose.onNode(hasText(label) and hasClickAction()).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$label is off screen",b.bottom<=root.bottom && b.right<=root.right)
        }
        tap("QR")
        compose.onNodeWithText("Money received").assertIsDisplayed()
        compose.onNodeWithContentDescription("UPI QR for ₹1,200").performScrollTo().assertIsDisplayed()
    }

    @Test fun controlsAreLargeEnough() {
        val c=start()
        setup(c,Setup(items=listOf(Item("Saree",group="Clothing")),useCategories=true))
        fun tall(text:String) {
            val b=compose.onNode(hasText(text) and hasClickAction()).getUnclippedBoundsInRoot()
            assertTrue("$text is only ${b.bottom-b.top} tall",b.bottom-b.top>=56.dp)
        }
        listOf("Menu","All items","Clothing","Saree","Add item","Sell","Bills","Sales").forEach(::tall)
        bill(c,Sale(listOf(Line("Saree",59000))))
        listOf("Clear","Discount","Customer","Cash","QR").forEach(::tall)
    }

    @Test fun groupsAreOptional() {
        val c=start()
        setup(c,Setup(items=listOf(Item("Belt"),Item("Mango",1,"Fruit"))))
        compose.onNodeWithText("Fruit").assertDoesNotExist()
        tap("Menu"); tap("Settings"); scrollTap("Item groups")
        compose.waitUntil(20000) { c.setup.useCategories && !c.busy }
        tap("Done"); tap("Fruit")
        compose.onNodeWithText("Belt").assertDoesNotExist()
        compose.onNodeWithText("Mango").assertExists()
    }

    @Test fun stallNameIsKeptWithoutDone() {
        val c=start()
        compose.runOnIdle { c.page=Page.SETTINGS }
        type("Stall name","Lakshmi Stores")
        icon("Back")
        compose.waitUntil(20000) { c.setup.stall=="Lakshmi Stores" && !c.busy }
    }

    @Test fun stallNameWaitsForASaveInProgress() {
        val c=start()
        compose.runOnUiThread {
            c.update(Setup(event="Winter Fair"))
            assertTrue(c.busy)
            c.keepStall("Lakshmi Stores")
        }
        compose.waitUntil(20000) { c.setup.stall=="Lakshmi Stores" && !c.busy }
        assertEquals("Winter Fair",c.setup.event)
    }

    @Test fun salesGroupByItemAndRate() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",59900,10)),Discount(1000,true)))
        compose.runOnIdle { c.record(null) }
        paid(c)
        bill(c,Sale(listOf(Line("Saree",59900,2),Line("Saree",65000,1))))
        compose.runOnIdle { c.record(null) }
        paid(c,2)
        compose.runOnIdle { c.page=Page.REPORTS; c.moreSales=true }
        GroupBy.entries.forEach { compose.onNodeWithText(it.label).performScrollTo().assertIsDisplayed() }
        scrollTap("Item & rate")
        compose.onNodeWithText("₹599 each").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("₹6,589").assertExists()
        compose.onNodeWithText("12 pieces  ·  Discount ₹599").assertExists()
        compose.onNodeWithText("₹650 each").assertExists()
        compose.onNodeWithText("1 piece").assertExists()
    }

    @Test fun upgradePreservesCatalogAndPaidBills() {
        val name=referenceId()
        val bill=Bill(Sale(listOf(Line("Bag",12500))),"Market","Stall","Cash")
        Ledger(ctx,name).use {
            it.record(bill)
            val previous="""{"items":[{"name":"Saree","group":"Clothing","sample":true},
                {"name":"Bag","group":"Other"},{"name":"Apple","group":"Produce"}]}"""
            it.writableDatabase.execSQL("INSERT INTO setup VALUES (1,?)",arrayOf(previous))
            it.writableDatabase.version=1
        }
        Ledger(ctx,name).use {
            val setup=it.loadSetup()
            assertFalse(setup.useCategories)
            assertEquals(listOf("Saree","Bag","Apple"),setup.items.map{item -> item.name})
            assertEquals(listOf("Clothing","","Produce"),setup.items.map{item -> item.group})
            assertEquals(emptyList<String>(),setup.categories)
            assertEquals(listOf("Clothing","Produce"),setup.copy(useCategories=true).categories)
            assertEquals(bill.copy(number=1,billNo=billSeries(bill.stall,bill.event,bill.date.year)+"0001"),it.listBills().single())
        }
        ctx.deleteDatabase(name)
    }

    @Test fun qrRoundTripAndLocalStorage() {
        val bank=Bank("First","Vendor Name","sample@bank")
        val payload=upiUri(bank,123456,referenceId())
        val qr=paymentQr(payload)
        val pixels=IntArray(qr.width*qr.height)
        qr.getPixels(pixels,0,qr.width,0,0,qr.width,qr.height)
        val decoded=QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(qr.width,qr.height,pixels))))
        assertEquals(payload,decoded.text)
        assertTrue(decoded.text.contains("am=1234.56"))
        val database=referenceId()
        val bill=Bill(Sale(listOf(Line("Item",123456))),"Fair","Stall","UPI",bank)
        val setup=Setup(banks=listOf(bank))
        Ledger(ctx,database).use {
            it.saveSetup(setup)
            it.record(bill)
            assertTrue(runCatching { it.record(bill) }.isFailure)
        }
        Ledger(ctx,database).use {
            assertEquals(setup,it.loadSetup())
            assertEquals(listOf(bill.copy(number=1,billNo=billSeries(bill.stall,bill.event,bill.date.year)+"0001")),it.listBills())
        }
        ctx.deleteDatabase(database)
    }

    @Test fun paidBillCanBeEditedAndKeepsItsNumber() {
        val c=start()
        val sbi=Bank("SBI","Lakshmi","ls@bank")
        setup(c,Setup(items=listOf(Item("Saree"),Item("Kurti")),events=listOf("Winter Fair","Diwali"),
            event="Winter Fair",stall="Lakshmi Stores",banks=listOf(sbi)))
        bill(c,Sale(listOf(Line("Saree",59900))))
        compose.runOnIdle { c.record(null) }
        paid(c)
        val original=c.bills.single()
        assertNotNull(original.billNo)
        compose.onNodeWithText("Edit bill").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(Page.REVIEW,c.page)
        assertNotNull(c.editingBill)
        compose.onNodeWithText("Edit bill").assertExists()
        compose.onNodeWithTag("line-0").performScrollTo().performClick()
        compose.waitForIdle()
        key("650")
        scrollTap("Save")
        compose.waitForIdle()
        assertEquals(65000L,c.draft.lines.single().price)
        compose.onNodeWithText("Add items").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(Page.SHOP,c.page)
        tap("Kurti"); key("200"); scrollTap("Add")
        compose.waitForIdle()
        assertEquals(2,c.draft.lines.size)
        tap("Bill")
        compose.waitForIdle()
        assertEquals(Page.REVIEW,c.page)
        compose.onNodeWithTag("discount-button").performScrollTo().performClick()
        compose.waitForIdle(); key("50"); scrollTap("Save"); compose.waitForIdle()
        compose.onNodeWithTag("customer-button").performScrollTo().performClick()
        compose.waitForIdle()
        type("Mobile number","9876543210"); type("Name","Asha"); scrollTap("Done")
        compose.waitForIdle()
        compose.onNodeWithTag("edit-event").performScrollTo().performClick()
        compose.waitForIdle(); tap("Diwali"); compose.waitForIdle()
        scrollTap("UPI"); compose.waitForIdle()
        assertEquals("UPI",c.editPay)
        compose.onNodeWithText("Save changes").performClick()
        compose.waitUntil(20000) { c.page==Page.RECEIPT && c.editingBill==null && !c.busy }
        val saved=c.bills.single()
        assertEquals(original.number,saved.number)
        assertEquals(original.billNo,saved.billNo)
        assertEquals(original.timestamp,saved.timestamp)
        assertEquals(80000L,saved.sale.total)
        assertEquals("Asha",saved.sale.customer)
        assertEquals("9876543210",saved.sale.phone)
        assertEquals("Diwali",saved.event)
        assertEquals("UPI",saved.payment)
        assertEquals(sbi,saved.bank)
        assertEquals(2,saved.sale.lines.size)
        assertEquals(saved,c.activeBill)
        compose.onNodeWithText("Edit bill").performScrollTo().assertExists()
        compose.onNodeWithText("Asha  ·  9876543210").assertExists()
    }

    @Test fun editingBillCanBeDiscardedAndKeepsDraft() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",59900))))
        compose.runOnIdle { c.record(null) }
        paid(c)
        val original=c.bills.single()
        val pending=Sale(listOf(Line("Honey",25000)))
        compose.runOnIdle { c.draft=pending; c.open(original) }
        compose.waitForIdle()
        compose.onNodeWithText("Edit bill").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(original.sale,c.draft)
        compose.onNodeWithTag("line-0").performScrollTo().performClick()
        compose.waitForIdle()
        scrollTap("Remove")
        compose.waitForIdle()
        assertEquals(1,c.draft.lines.size)
        assertNotNull(c.sheet)
        key("700")
        scrollTap("Save")
        compose.waitForIdle()
        assertEquals(70000L,c.draft.lines.single().price)
        icon("Back"); compose.waitForIdle()
        compose.onNodeWithText("Discard changes?").assertExists()
        tap("Keep editing"); compose.waitForIdle()
        assertEquals(Page.REVIEW,c.page)
        assertNotNull(c.editingBill)
        compose.onNodeWithText("Edit bill").assertExists()
        icon("Back"); compose.waitForIdle()
        tap("Discard changes")
        compose.waitUntil(20000) { c.page==Page.RECEIPT && c.editingBill==null && !c.busy }
        assertEquals(listOf(original),c.bills)
        assertEquals(original,c.activeBill)
        assertEquals(pending,c.draft)
        compose.onNodeWithText("Edit bill").performScrollTo().assertExists()
    }

    @Test fun paidBillCanBeDeleted() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",59000))))
        compose.runOnIdle { c.record(null) }
        paid(c)
        val first=c.bills.single()
        compose.runOnIdle { c.showNewBill() }
        bill(c,Sale(listOf(Line("Kurti",25000))))
        compose.runOnIdle { c.record(null) }
        paid(c,2)
        val second=c.bills.first()
        compose.runOnIdle { c.open(second) }
        compose.waitForIdle()
        compose.onNodeWithText("Delete bill").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Delete this bill?").assertExists()
        tap("Keep bill"); compose.waitForIdle()
        assertEquals(2,c.bills.size)
        assertEquals(Page.RECEIPT,c.page)
        compose.onNodeWithText("Delete bill").performScrollTo().performClick()
        compose.waitForIdle()
        tap("Yes, delete bill")
        compose.waitUntil(20000) { c.bills.size==1 && !c.busy && c.page==Page.HISTORY }
        assertEquals(listOf(first),c.bills)
        assertNull(c.activeBill)
        compose.onNodeWithText("Kurti").assertDoesNotExist()
        compose.onNodeWithText("Saree").assertExists()
        tap("Sales"); compose.waitForIdle()
        compose.onAllNodesWithText("₹590").assertCountEquals(2)
        compose.onNodeWithText("₹250").assertDoesNotExist()
    }

    @Test fun eventsCanBeRenamedAndRemoved() {
        val c=start()
        setup(c,Setup(events=listOf("Winter Fair","Diwali"),event="Winter Fair",stall="Lakshmi Stores"))
        bill(c,Sale(listOf(Line("Saree",59000))))
        compose.runOnIdle { c.record(null) }
        paid(c)
        val winter=c.bills.single()
        val winterNo=winter.billNo
        compose.runOnIdle { c.showNewBill() }
        compose.waitUntil(20000) { !c.busy && c.page==Page.SHOP }
        compose.runOnIdle { c.update(c.setup.copy(event="Diwali")) }
        compose.waitUntil(20000) { c.setup.event=="Diwali" && !c.busy }
        bill(c,Sale(listOf(Line("Kurti",25000))))
        compose.runOnIdle { c.record(null) }
        paid(c,2)
        assertEquals(listOf("Diwali","Winter Fair"),c.bills.map { it.event })
        compose.runOnIdle { c.showNewBill() }
        compose.waitForIdle()
        tap("Menu"); tap("Event"); compose.waitForIdle()
        icon("Change Winter Fair"); compose.waitForIdle()
        compose.onNodeWithText("Event name").performTextReplacement("Winter Carnival")
        compose.waitForIdle()
        compose.onNodeWithText("Event name").assertTextContains("Winter Carnival")
        compose.onNodeWithText("Save name").assertIsEnabled()
        scrollTap("Save name")
        compose.waitUntil(20000) { c.setup.events==listOf("Winter Carnival","Diwali") && !c.busy && c.sheet==null }
        assertEquals(listOf("Winter Carnival","Diwali"),c.setup.events)
        assertEquals("Diwali",c.setup.event)
        assertEquals(listOf("Diwali","Winter Carnival"),c.bills.map { it.event })
        assertEquals(winterNo,c.bills.last().billNo)
        tap("Menu"); tap("Event"); compose.waitForIdle()
        icon("Change Diwali"); compose.waitForIdle()
        scrollTap("Remove event"); compose.waitForIdle()
        compose.onNodeWithText("Remove event?").assertExists()
        tap("Yes, remove event")
        compose.waitUntil(20000) { c.setup.events==listOf("Winter Carnival") && !c.busy && c.sheet==null }
        assertEquals("",c.setup.event)
        assertEquals(listOf("Diwali","Winter Carnival"),c.bills.map { it.event })
        assertEquals(listOf("Winter Carnival","Diwali"),allEventNames(c.setup.events,c.bills))
    }

    @Test fun shareAppButtonLivesInMenuAndSettings() {
        val c=start()
        tap("Menu")
        compose.onNodeWithText("Share app").assertExists()
        icon("Close"); compose.waitForIdle()
        compose.runOnIdle { c.page=Page.SETTINGS }
        compose.waitForIdle()
        compose.onNodeWithText("Share app").performScrollTo().assertExists()
    }

    @Test fun cashChangeHelperSuggestsIndianAmounts() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",59000))))
        tap("Cash"); compose.waitForIdle()
        assertEquals(Page.CASH,c.page)
        compose.onNodeWithText("Money received").assertIsDisplayed()
        for(label in listOf("₹590","₹600","₹700","₹1,000"))
            compose.onNode(hasText(label) and hasClickAction()).assertExists()
        for(label in listOf("₹800","₹900","₹2,000","Other amount"))
            compose.onNodeWithText(label).assertDoesNotExist()
        compose.onNode(hasText("₹700") and hasClickAction()).performClick(); compose.waitForIdle()
        assertEquals(70000L,c.cashGiven)
        compose.onNodeWithText("Customer gave ₹700").assertExists()
        compose.onNodeWithText("Give back").assertExists()
        compose.onNodeWithText("₹110").assertExists()
        compose.onNode(hasText("₹600") and hasClickAction()).performClick(); compose.waitForIdle()
        compose.onNodeWithText("Customer gave ₹600").assertExists()
        compose.onNodeWithText("₹10").assertExists()
        compose.onNode(hasText("₹1,000") and hasClickAction()).performClick(); compose.waitForIdle()
        compose.onNodeWithText("Customer gave ₹1,000").assertExists()
        compose.onNodeWithText("₹410").assertExists()
        compose.onNode(hasText("₹1,000") and hasClickAction()).performClick(); compose.waitForIdle()
        assertNull(c.cashGiven)
        compose.onNodeWithText("Give back").assertDoesNotExist()
        compose.onNode(hasText("₹590") and hasClickAction()).performClick(); compose.waitForIdle()
        compose.onNodeWithText("No change").assertExists()
        compose.onNode(hasText("₹600") and hasClickAction()).performClick(); compose.waitForIdle()
        tap("Money received")
        paid(c)
        assertEquals("Cash",c.bills.first().payment)
        assertEquals(59000L,c.bills.first().sale.total)
        assertNull(c.cashGiven)
    }

    @Test fun cashHelperShowsExactAndLargerTenders() {
        val c=start()
        bill(c,Sale(listOf(Line("Saree",142000))))
        tap("Cash"); compose.waitForIdle()
        for(label in listOf("₹1,420","₹1,500"))
            compose.onNode(hasText(label) and hasClickAction()).assertExists()
        for(label in listOf("₹1,600","₹2,000"))
            compose.onNodeWithText(label).assertDoesNotExist()
        compose.onNode(hasText("₹1,500") and hasClickAction()).performClick(); compose.waitForIdle()
        compose.onNodeWithText("Customer gave ₹1,500").assertExists()
        compose.onNodeWithText("₹80").assertExists()
        compose.onNode(hasText("₹1,420") and hasClickAction()).performClick(); compose.waitForIdle()
        compose.onNodeWithText("No change").assertExists()
        icon("Back"); compose.waitForIdle()
        assertEquals(Page.REVIEW,c.page)
        assertNull(c.cashGiven)
        tap("Cash"); compose.waitForIdle()
        compose.onNode(hasText("₹1,500") and hasClickAction()).performClick(); compose.waitForIdle()
        compose.onNodeWithText("₹80").assertExists()
        tap("Money received")
        paid(c)
        assertEquals("Cash",c.bills.first().payment)
    }

    @Test fun exportPages() {
        val bills=(1..55).map {
            Bill(Sale(listOf(Line("Saree",120000,1,Discount(1000,true)),Line("Pickle",25000)),
                Discount(3000), "Asha","9999999999"), "Winter Market","Market Stall","Cash",number=it.toLong())
        }
        listOf(Document.Receipt(bills.first()),Document.Report(bills,Filter(),"Market Stall",true),
            Document.Report(bills,Filter(),"Market Stall",false)).forEachIndexed { i,doc ->
            val file=File(ctx.cacheDir,"sample$i.pdf")
            file.outputStream().use {renderPdf(doc,it)}
            PdfRenderer(ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)).use {
                if(i==0) assertEquals(1,it.pageCount) else assertTrue(it.pageCount>1)
            }
        }
    }
}
