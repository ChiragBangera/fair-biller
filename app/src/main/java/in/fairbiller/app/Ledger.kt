package `in`.fairbiller.app

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Ledger(context: Context, name: String = "fair-biller.db") : SQLiteOpenHelper(context, name, null, 3) {
    private val json = Gson()
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE setup (id INTEGER PRIMARY KEY, content TEXT NOT NULL)")
        db.execSQL("CREATE TABLE bills (id INTEGER PRIMARY KEY AUTOINCREMENT, ref TEXT UNIQUE NOT NULL, content TEXT NOT NULL)")
        db.execSQL("CREATE TABLE series (name TEXT PRIMARY KEY, last INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) {
            // Version 1 used "Other" for a blank category.
            val previous = readSetup(db)
            val items = previous.items.map {
                if (it.group == "Other") it.copy(group = "") else it
            }
            db.execSQL("UPDATE setup SET content=? WHERE id=1", arrayOf(json.toJson(previous.copy(items = items))))
        }
        if (old < 3) {
            // Version 3 remembers the last bill number of each series, so deleted numbers are never reused.
            db.execSQL("CREATE TABLE IF NOT EXISTS series (name TEXT PRIMARY KEY, last INTEGER NOT NULL)")
        }
    }

    fun loadSetup() = readSetup(readableDatabase)
    private fun readSetup(db: SQLiteDatabase) = db.rawQuery("SELECT content FROM setup WHERE id=1",null).use {
        if (it.moveToFirst()) json.fromJson(it.getString(0), Setup::class.java) else Setup()
    }
    fun saveSetup(setup: Setup) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO setup(id,content) VALUES(1,?)",arrayOf(json.toJson(setup)))
    }
    // The unfinished bill sits beside the setup row, so it needs no new table.
    fun saveDraft(sale: Sale) {
        if (sale == Sale()) writableDatabase.execSQL("DELETE FROM setup WHERE id=2")
        else writableDatabase.execSQL("INSERT OR REPLACE INTO setup(id,content) VALUES(2,?)",arrayOf(json.toJson(sale)))
    }
    fun loadDraft(): Sale = readableDatabase.rawQuery("SELECT content FROM setup WHERE id=2",null).use {
        if (it.moveToFirst()) runCatching { json.fromJson(it.getString(0), Sale::class.java) }.getOrNull() ?: Sale() else Sale()
    }
    fun setPhone(bill: Bill, phone: String): Bill {
        val updated = bill.copy(sale = bill.sale.copy(phone = phone.trim()))
        writableDatabase.execSQL("UPDATE bills SET content=? WHERE id=?",arrayOf<Any>(json.toJson(updated),bill.number))
        return updated
    }
    fun updateBill(bill: Bill): Bill {
        require(bill.sale.valid) { "Enter valid prices and quantities" }
        val changed = writableDatabase.update("bills", ContentValues().apply { put("content", json.toJson(bill)) },
            "id=?", arrayOf(bill.number.toString()))
        require(changed == 1) { "Bill not found" }
        return bill
    }
    fun deleteBill(bill: Bill) {
        val removed = writableDatabase.delete("bills", "id=?", arrayOf(bill.number.toString()))
        require(removed == 1) { "Bill not found" }
    }
    fun renameEvent(setup: Setup, old: String, newName: String): List<Bill> {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("INSERT OR REPLACE INTO setup(id,content) VALUES(1,?)", arrayOf(json.toJson(setup)))
            val stored = db.rawQuery("SELECT id,content FROM bills ORDER BY id DESC", null).use {
                buildList<Pair<Long,String>> { while (it.moveToNext()) add(it.getLong(0) to it.getString(1)) }
            }
            val bills = stored.map { (id, content) ->
                val bill = json.fromJson(content, Bill::class.java)
                if (bill.event == old) {
                    val changed = bill.copy(event = newName)
                    db.execSQL("UPDATE bills SET content=? WHERE id=?", arrayOf<Any>(json.toJson(changed), id))
                    changed.copy(number = id)
                } else bill.copy(number = id)
            }
            db.setTransactionSuccessful()
            return bills
        } finally { db.endTransaction() }
    }
    fun listBills() = readableDatabase.rawQuery("SELECT id,content FROM bills ORDER BY id DESC",null).use {
        buildList {
            while(it.moveToNext()) add(json.fromJson(it.getString(1), Bill::class.java).copy(number = it.getLong(0)))
        }
    }
    fun record(bill: Bill): Bill {
        require(bill.sale.valid)
        val db = writableDatabase
        // Save the bill and clear the draft together, so a crash can never bring a paid bill back as unpaid.
        db.beginTransaction()
        try {
            val numbered = bill.copy(billNo = nextBillNo(db,bill))
            val id = db.insertOrThrow("bills",null,ContentValues().apply {
                put("ref",bill.reference)
                put("content",json.toJson(numbered))
            })
            db.execSQL("DELETE FROM setup WHERE id=2")
            db.setTransactionSuccessful()
            return numbered.copy(number = id)
        } finally { db.endTransaction() }
    }
    // Counts by the printed series, so two names with the same initials can never share a number.
    // The last number is remembered separately, so a deleted bill's number is never given out again.
    // Quotes inside names are escaped in the JSON, so only the real field matches.
    private fun nextBillNo(db: SQLiteDatabase, bill: Bill): String {
        val series = billSeries(bill.stall,bill.event,bill.date.year)
        val lastBill = db.rawQuery("SELECT content FROM bills WHERE content LIKE ? ORDER BY id DESC LIMIT 1",
            arrayOf("%\"billNo\":\"" + series + "%")).use {
            if (it.moveToFirst()) json.fromJson(it.getString(0), Bill::class.java).code.substringAfterLast('-').toIntOrNull() ?: 0 else 0
        }
        val remembered = db.rawQuery("SELECT last FROM series WHERE name=?", arrayOf(series)).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        val next = maxOf(lastBill, remembered) + 1
        db.execSQL("INSERT OR REPLACE INTO series(name,last) VALUES(?,?)", arrayOf<Any>(series, next))
        return series + next.toString().padStart(4,'0')
    }
}
enum class Page { SHOP, REVIEW, CASH, QR, HISTORY, REPORTS, RECEIPT, SETTINGS }
enum class Sheet { LINE, MENU, EVENT, BILL_EVENT, ITEM, BANK, PAY_BANK, DISCOUNT, CUSTOMER, WHATSAPP, CLEAR, DELETE_BILL, DISCARD, FILTER_DATE, FILTER_EVENT, EXPORT }
data class BillChange(val previous: Sale, val text: String, val removed: Boolean)

class Counter @JvmOverloads constructor(app: Application, private val db: Ledger = Ledger(app)) : AndroidViewModel(app) {
    var setup by mutableStateOf(Setup())
        private set
    var bills by mutableStateOf<List<Bill>>(emptyList())
        private set
    var lastChange by mutableStateOf<BillChange?>(null)
        private set
    var editingBill by mutableStateOf<Bill?>(null)
        private set
    var editEvent by mutableStateOf("")
        private set
    var editPay by mutableStateOf("Cash")
        private set
    var cashGiven by mutableStateOf<Long?>(null)
    private var editSale by mutableStateOf(Sale())
    private var editBank by mutableStateOf<Bank?>(null)
    private var sale by mutableStateOf(Sale())
    // One write at a time, in order. A late draft save must not land after its bill is paid.
    private val storage = Dispatchers.IO.limitedParallelism(1)
    var draft: Sale
        get() = if (editingBill != null) editSale else sale
        set(value) {
            if (editingBill != null) {
                if (editSale == value) return
                lastChange = null
                editSale = value
                return
            }
            if (sale == value) return
            lastChange = null
            cashGiven = null
            sale = value
            if (ready) viewModelScope.launch(storage) { runCatching { db.saveDraft(value) } }
        }
    var page by mutableStateOf(Page.SHOP)
    var sheet by mutableStateOf<Sheet?>(null)
    var activeBill by mutableStateOf<Bill?>(null)
    var newReceipt by mutableStateOf(false)
    var product by mutableStateOf<Item?>(null)
    var editLine by mutableStateOf<Int?>(null)
    var editingBank by mutableStateOf<Bank?>(null)
    var payBank by mutableStateOf<Bank?>(null)
    var reference = ""
    var historyFilter by mutableStateOf(Filter())
    var reportFilter by mutableStateOf(Filter(Period.TODAY))
    var filter: Filter
        get() = if (page == Page.REPORTS) reportFilter else historyFilter
        set(value) { if(page == Page.REPORTS) reportFilter = value else historyFilter = value }
    var busy by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set
    var sending = false
    var editing by mutableStateOf(false)
    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    var category by mutableStateOf("")
    var historyQuery by mutableStateOf("")
    var finding by mutableStateOf(false)
    var moreSales by mutableStateOf(false)
    var grouping by mutableStateOf(GroupBy.ITEM)

    val updates = Updates(app, viewModelScope)

    init { load() }
    fun toast(message: String) = Toast.makeText(getApplication(),message,Toast.LENGTH_LONG).show()
    private fun <T> write(action: () -> T, done: (T) -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try { done(withContext(storage) { action() }) }
            catch (error: Exception) { toast("Could not access saved data. Check your free space and try again.") }
            finally { busy = false }
        }
    }
    fun load() = write({Triple(db.loadSetup(),db.listBills(),db.loadDraft())}) {
        setup = it.first
        bills = it.second
        if (sale == Sale()) sale = it.third
        ready = true
    }
    fun update(value: Setup, done: () -> Unit = {}) {
        write({db.saveSetup(value)}) {
            setup = value
            if (page in paying && payBank != null && payBank !in value.banks) {
                payBank = value.banks.firstOrNull()
                reference = referenceId()
            }
            if (category !in value.categories) category = ""
            sheet = null
            done()
        }
    }
    // Called on the way out of Settings, so wait for a save in progress rather than dropping the name.
    fun keepStall(name: String) {
        if (name.trim() == setup.stall) return
        viewModelScope.launch {
            while (busy) delay(50)
            update(setup.copy(stall = name.trim()))
        }
    }
    private fun clearEdit() {
        editingBill = null
        editSale = Sale()
        editEvent = ""
        editPay = "Cash"
        editBank = null
    }
    fun stopEditing() {
        if (editingBill != null) {
            clearEdit()
            lastChange = null
            sheet = null
        }
    }
    fun startEdit(bill: Bill) {
        if (busy) return
        editingBill = bill
        editSale = bill.sale
        editEvent = bill.event
        editPay = if (bill.payment == "UPI") "UPI" else "Cash"
        editBank = bill.bank
        activeBill = bill
        newReceipt = false
        lastChange = null
        editing = false
        searching = false
        query = ""
        category = ""
        sheet = null
        page = Page.REVIEW
    }
    fun updateEditEvent(event: String) { editEvent = event }
    fun chooseEditPay(method: String): Boolean {
        if (method == "UPI") {
            val bank = editBank ?: setup.banks.firstOrNull()
            if (bank == null) {
                toast("Add a bank in Settings to use UPI.")
                return false
            }
            editBank = bank
        }
        editPay = method
        return true
    }
    private fun chosenBank(): Bank? =
        if (draft.total > 0L && editPay == "UPI") editBank ?: setup.banks.firstOrNull() else null
    private fun chosenMethod(): String = when {
        draft.total == 0L -> "Free"
        editPay == "UPI" -> "UPI"
        else -> "Cash"
    }
    private fun editChanged(): Boolean {
        val original = editingBill ?: return false
        val samePay = chosenMethod() == original.payment && chosenBank() == original.bank
        return draft != original.sale || editEvent != original.event || !samePay
    }
    fun saveBillEdit() {
        val original = editingBill ?: return
        if (busy) return
        val sale = draft.copy(customer = draft.customer.trim(), phone = draft.phone.trim())
        if (!sale.valid) return
        val method = if (sale.total == 0L) "Free" else if (editPay == "UPI") "UPI" else "Cash"
        val bank = if (method == "UPI") editBank ?: setup.banks.firstOrNull() else null
        if (method == "UPI" && bank == null) {
            toast("Add a bank in Settings to use UPI.")
            return
        }
        val updated = original.copy(sale = sale, event = editEvent, payment = method, bank = bank)
        write({ db.updateBill(updated) }) {
            bills = bills.map { if (it.number == updated.number) updated else it }
            activeBill = updated
            clearEdit()
            lastChange = null
            sheet = null
            newReceipt = false
            page = Page.RECEIPT
            toast("Bill changed")
        }
    }
    fun discardEdit() {
        val bill = editingBill ?: return
        if (busy) return
        clearEdit()
        lastChange = null
        activeBill = bills.firstOrNull { it.number == bill.number } ?: bill
        sheet = null
        newReceipt = false
        page = Page.RECEIPT
    }
    fun deleteBill(bill: Bill) {
        if (busy) return
        write({ db.deleteBill(bill) }) {
            bills = bills.filterNot { it.number == bill.number }
            if (activeBill?.number == bill.number) activeBill = null
            if (editingBill?.number == bill.number) {
                clearEdit()
                lastChange = null
            }
            sheet = null
            newReceipt = false
            page = Page.HISTORY
            toast("Bill deleted")
        }
    }
    fun renameEvent(old: String, newName: String) {
        val normalized = proper(newName)
        if (busy || normalized.isEmpty() || normalized in listOf("No Event", "All Events")) return
        if (normalized != old && normalized in setup.events) return
        val value = setup.copy(events = setup.events.map { if (it == old) normalized else it },
            event = if (setup.event == old) normalized else setup.event)
        write({ db.renameEvent(value, old, normalized) }) { list ->
            setup = value
            bills = list
            activeBill = activeBill?.let { bill -> list.firstOrNull { it.number == bill.number } ?: bill }
            editingBill = editingBill?.let { bill -> list.firstOrNull { it.number == bill.number } ?: bill }
            if (editEvent == old) editEvent = normalized
            if (historyFilter.event == old) historyFilter = historyFilter.copy(event = normalized)
            if (reportFilter.event == old) reportFilter = reportFilter.copy(event = normalized)
            sheet = null
            toast("Event changed")
        }
    }
    fun removeEvent(name: String) {
        if (busy) return
        val value = setup.copy(events = setup.events.filterNot { it == name },
            event = if (setup.event == name) "" else setup.event)
        update(value) { toast("Event removed") }
    }
    fun showNewBill() {
        if (editingBill != null) {
            clearEdit()
            lastChange = null
        }
        cashGiven = null
        page = Page.SHOP
        sheet = null
        editing = false
        searching = false
        query = ""
        category = ""
    }
    fun editBank(bank: Bank? = null) {
        editingBank = bank
        sheet = Sheet.BANK
    }
    fun sell(item: Item) {
        product = item
        editLine = null
        sheet = Sheet.LINE
    }
    fun edit(index: Int) {
        val line = draft.lines[index]
        product = setup.items.firstOrNull { it.name == line.name } ?: Item(line.name)
        editLine = index
        sheet = Sheet.LINE
    }
    fun addLine(line: Line) {
        val previous = draft
        draft = draft.copy(lines = draft.lines + line)
        lastChange = BillChange(previous, line.name + " × " + line.qty + " added", removed=false)
        sheet = null
    }
    fun replaceLine(index: Int, line: Line) {
        draft = draft.replaceLine(index, line)
        sheet = null
    }
    fun removeLine(index: Int) {
        if (editingBill != null && draft.lines.size == 1) {
            toast("A bill needs at least one item.")
            return
        }
        val previous = draft
        draft = draft.removeLine(index)
        lastChange = BillChange(previous, previous.lines[index].name + " removed", removed=true)
        sheet = null
        if (draft.lines.isEmpty()) showNewBill()
    }
    fun clearBill() {
        if (editingBill != null) return
        val previous = draft
        draft = Sale()
        lastChange = BillChange(previous, "Bill cleared", removed=true)
        showNewBill()
    }
    fun undoChange() {
        val change = lastChange ?: return
        draft = change.previous
        if (change.removed) page = Page.REVIEW
        else if (draft.lines.isEmpty()) showNewBill()
    }
    fun checkout() {
        lastChange = null
        if (editingBill != null) {
            page = Page.REVIEW
            return
        }
        cashGiven = null
        payBank = setup.banks.firstOrNull()
        reference = referenceId()
        page = Page.REVIEW
    }
    fun preparePayment() {
        if (payBank == null || payBank !in setup.banks) payBank = setup.banks.firstOrNull()
        if (reference.isBlank()) reference = referenceId()
    }
    fun record(bank: Bank?) {
        if (page !in paying || editingBill != null || busy || !draft.valid) return
        val method = when {
            draft.total == 0L -> "Free"
            bank == null -> "Cash"
            else -> "UPI"
        }
        val sale = draft.copy(customer=draft.customer.trim(),phone=draft.phone.trim())
        val bill = Bill(sale, setup.event, setup.stall, method, bank,
            reference = reference.ifBlank { referenceId() })
        write({db.record(bill)}) {
            bills = listOf(it) + bills
            draft = Sale()
            cashGiven = null
            query = ""
            category = ""
            payBank = null
            reference = ""
            open(it, true)
        }
    }
    fun setPhone(bill: Bill, phone: String, done: (Bill) -> Unit) {
        write({db.setPhone(bill,phone)}) { updated ->
            bills = bills.map { if (it.number == updated.number) updated else it }
            if (activeBill?.number == updated.number) activeBill = updated
            sheet = null
            done(updated)
        }
    }
    fun open(bill: Bill, justPaid: Boolean = false) {
        if (editingBill != null) {
            clearEdit()
            lastChange = null
        }
        activeBill = bill
        newReceipt = justPaid
        page = Page.RECEIPT
    }
    fun back() {
        if (busy) return
        if (sheet != null) {
            sheet = null
            return
        }
        if (editingBill != null) {
            when {
                page == Page.SHOP && searching -> { searching = false; query = "" }
                page == Page.SHOP && editing -> editing = false
                page == Page.SHOP -> page = Page.REVIEW
                page == Page.REVIEW -> if (editChanged()) sheet = Sheet.DISCARD else discardEdit()
                else -> discardEdit()
            }
            return
        }
        when {
            page == Page.SHOP && searching -> { searching = false; query = "" }
            page == Page.CASH -> { cashGiven = null; page = Page.REVIEW }
            page == Page.QR -> page = Page.REVIEW
            page == Page.RECEIPT && !newReceipt -> page = Page.HISTORY
            page == Page.SHOP && editing -> editing = false
            else -> page = Page.SHOP
        }
    }
    override fun onCleared() {
        // Leaving the app cancels queued saves, so keep the bill here first.
        if (ready && !busy) runCatching { db.saveDraft(sale) }
        db.close()
    }
    private companion object { val paying = setOf(Page.REVIEW, Page.CASH, Page.QR) }
}
