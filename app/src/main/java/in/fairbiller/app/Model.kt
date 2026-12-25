package `in`.fairbiller.app

import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

// photo is a file name in private storage. Items saved before photos existed load with null.
data class Item(val name: String, val color: Int = 0, val group: String = "", val photo: String? = null)
data class Bank(val label: String, val payee: String, val upi: String)
data class Setup(
    val items: List<Item> = emptyList(),
    val events: List<String> = emptyList(),
    val event: String = "",
    val banks: List<Bank> = emptyList(), // First bank is the default.
    val stall: String = "",
    val useCategories: Boolean = false,
) {
    val categories: List<String> get() = if (useCategories)
        items.map { it.group }.filter(String::isNotBlank).distinct() else emptyList()
}

fun proper(value: String): String = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
    .trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
    .replace(Regex("(^|[ /(-])\\p{L}")) { it.value.uppercase(Locale.ROOT) }

// Money is stored as paise. Percentages are stored as hundredths of one percent.
val validInput = Regex("\\d{0,7}(?:\\.\\d{0,2})?")
fun parse(value: String): Long {
    if (!validInput.matches(value)) return 0
    val whole = value.substringBefore('.').toLongOrNull() ?: 0
    return whole * 100 + value.substringAfter('.', "").padEnd(2, '0').toLong()
}
fun decimal(n: Long) = (n / 100).toString() + "." + (n % 100).toString().padStart(2, '0')
fun amountText(n: Long) = if (n == 0L) "" else decimal(n).removeSuffix(".00")
fun money(n: Long): String {
    val whole = (n / 100).toString()
    val grouped = if (whole.length <= 3) whole else
        whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3)
    return "₹" + grouped + if (n % 100 == 0L) "" else decimal(n).takeLast(3)
}
// The amount as it is being typed. Commas appear early, and an unfinished decimal stays visible.
fun typedMoney(value: String): String {
    val whole = value.substringBefore('.')
    return money((whole.toLongOrNull() ?: 0) * 100) + value.drop(whole.length)
}
data class Discount(val value: Long = 0, val percent: Boolean = false) {
    fun valid(base: Long) = value in 0..(if (percent) 10000L else base)
    // An incomplete edit may exceed the limit. Never display a negative amount due.
    fun off(base: Long): Long = if (percent) (base * value.coerceIn(0, 10000) + 5000) / 10000
        else value.coerceIn(0, base)
    fun label() = if (percent) amountText(value) + "%" else money(value)
}
data class Line(val name: String, val price: Long, val qty: Int = 1, val discount: Discount = Discount()) {
    val gross get() = price * qty
    val saving get() = discount.off(gross)
    val subtotal get() = gross - saving
    val valid get() = price > 0 && qty in 1..999 && discount.valid(gross)
}
data class Sale(
    val lines: List<Line> = emptyList(), val discount: Discount = Discount(),
    val customer: String = "", val phone: String = ""
) {
    val qty get() = lines.sumOf { it.qty }
    val gross get() = lines.sumOf { it.gross }
    val subtotal get() = lines.sumOf { it.subtotal }
    val billOff get() = discount.off(subtotal)
    val total get() = subtotal - billOff
    val saved get() = gross - total
    val valid get() = lines.isNotEmpty() && lines.all { it.valid } && discount.valid(subtotal)
    fun replaceLine(index: Int, updated: Line) =
        copy(lines = lines.toMutableList().apply { set(index, updated) })
    fun removeLine(index: Int) = if (lines.size == 1) Sale()
        else copy(lines = lines.toMutableList().apply { removeAt(index) })

    // Use largest remainders so every paise in a whole-bill discount appears once in the item report.
    fun allocations(): List<Long> {
        val off = billOff
        if (off == 0L) return lines.map { 0L }
        val base = subtotal.toBigInteger()
        val split = lines.map { (it.subtotal.toBigInteger() * off.toBigInteger()).divideAndRemainder(base) }
        val values = split.map { it[0].toLong() }.toMutableList()
        val extra = (off - values.sum()).toInt()
        split.indices.sortedByDescending { split[it][1] }.take(extra).forEach { values[it]++ }
        return values
    }
}
data class Bill(
    val sale: Sale, val event: String, val stall: String, val payment: String,
    val bank: Bank? = null, val number: Long = 0,
    val timestamp: String = LocalDateTime.now().toString(), val reference: String = referenceId(),
    val billNo: String? = null
) {
    val time get() = LocalDateTime.parse(timestamp)
    val date get() = time.toLocalDate()
    // Bills made before version 2.1 have no billNo and keep the number the customer was given.
    val code get() = billNo ?: ("#" + number.toString().padStart(4,'0'))
}
// Shop, event and year, such as LS-WF-2026- for Lakshmi Stores at Winter Fair.
fun billSeries(stall: String, event: String, year: Int): String =
    (listOf(stall,event).map(::initials).filter(String::isNotEmpty) + year.toString()).joinToString("-", postfix="-")
private fun initials(name: String): String {
    val words = name.split(Regex("\\s+")).map { it.filter(Char::isLetterOrDigit) }
        .filter { it.isNotEmpty() && !it.matches(Regex("(19|20)[0-9]{2}")) } // The year is already in the number.
    return (if (words.size == 1) words[0].take(3) else words.take(3).joinToString("") { it.take(1) }).uppercase()
}
fun referenceId() = "FB" + UUID.randomUUID().toString().replace("-", "").take(20)

const val APP_DOWNLOAD_URL = "https://github.com/ChiragBangera/fair-biller/releases/latest"
fun appShareMessage() = "Fair Biller — simple billing for stalls and fairs.\nDownload the latest version: $APP_DOWNLOAD_URL"

// Events in picker order, plus any old event still kept only on saved bills.
fun allEventNames(events: List<String>, bills: List<Bill>): List<String> =
    (events + bills.map { it.event }.filter { it.isNotBlank() }).distinct()

// The smallest number of Indian notes that can cover the bill, then every other way to pay with
// that same number of notes. ₹10, ₹20, ₹50, ₹100, ₹200 and ₹500 notes are in use; no ₹2,000 note.
// For ₹590 the fewest notes is two: ₹600 (₹500+₹100), ₹700 (₹500+₹200) and ₹1,000 (₹500+₹500).
private val cashNotes = listOf(1000L, 2000L, 5000L, 10000L, 20000L, 50000L)
fun cashSuggestions(total: Long): List<Long> {
    if (total <= 0) return emptyList()
    val smallest = ((total + 50000L - 1L) / 50000L) * 50000L
    val base = smallest - 50000L
    val out = sortedSetOf<Long>()
    if (total % 100L == 0L) out.add(total)
    out.add(smallest)
    cashNotes.forEach { note ->
        val sum = base + note
        if (sum >= total) out.add(sum)
    }
    return out.toList()
}
fun upiUri(bank: Bank, total: Long, ref: String): String {
    require(total > 0)
    val fields = linkedMapOf("pa" to bank.upi, "pn" to bank.payee, "am" to decimal(total),
        "cu" to "INR", "tr" to ref, "tn" to "Fair Biller $ref")
    return "upi://pay?" + fields.entries.joinToString("&") {
        it.key + "=" + URLEncoder.encode(it.value, "UTF-8").replace("+", "%20")
    }
}
val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
val monthFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
enum class Period(val label: String) {
    ALL("All time"), TODAY("Today"), WEEK("This week"), MONTH("This month"), YEAR("This year"),
    PICK("Choose month"), RANGE("Custom dates")
}
data class Filter(
    val period: Period = Period.ALL, val event: String? = null,
    val start: LocalDate = LocalDate.now(), val end: LocalDate = start
) {
    val label get() = when(period) {
        Period.PICK -> start.format(monthFmt)
        Period.RANGE -> start.format(dateFmt) + " – " + end.format(dateFmt)
        else -> period.label
    }
    val eventLabel get() = event?.ifBlank { "No event" } ?: "All events"
    fun matches(bill: Bill, today: LocalDate): Boolean {
        if (event != null && event != bill.event) return false
        val day = bill.date
        return when(period) {
            Period.ALL -> true
            Period.TODAY -> day == today
            Period.WEEK -> day in today.minusDays(today.dayOfWeek.value - 1L)..today
            Period.MONTH -> YearMonth.from(day) == YearMonth.from(today)
            Period.YEAR -> day.year == today.year
            Period.PICK -> YearMonth.from(day) == YearMonth.from(start)
            Period.RANGE -> day in start..end
        }
    }
}
enum class GroupBy(val label: String) { EVENT("Event"), ITEM("Item"), RATE("Item & rate"), DAY("Each day"), MONTH("Each month") }
// Bills are listed newest first, so the first prices found are the most recent.
fun recentPrices(bills: List<Bill>, name: String, limit: Int = 3): List<Long> =
    bills.asSequence().flatMap { it.sale.lines.asSequence() }.filter { it.name == name }
        .map { it.price }.distinct().take(limit).toList()
data class Takings(val cash: Long, val upi: Long)
fun takings(bills: List<Bill>) = Takings(
    bills.filter { it.payment == "Cash" }.sumOf { it.sale.total },
    bills.filter { it.payment == "UPI" }.sumOf { it.sale.total })
data class Summary(val name: String, val count: Int, val total: Long, val saved: Long, val rate: Long? = null)
fun summarize(bills: List<Bill>, by: GroupBy): List<Summary> {
    val rows = linkedMapOf<String, Summary>()
    fun add(key: String, name: String, rate: Long?, qty: Int, total: Long, saved: Long) {
        val old = rows[key]
        rows[key] = if (old == null) Summary(name, qty, total, saved, rate)
            else old.copy(count = old.count + qty, total = old.total + total, saved = old.saved + saved)
    }
    for (b in bills) {
        val sale = b.sale
        if (by == GroupBy.ITEM || by == GroupBy.RATE) {
            val shares = sale.allocations()
            sale.lines.forEachIndexed { i, line ->
                val total = line.subtotal - shares[i]
                val saved = line.saving + shares[i]
                if (by == GroupBy.RATE) add(line.name + "\u0000" + line.price, line.name, line.price, line.qty, total, saved)
                else add(line.name, line.name, null, line.qty, total, saved)
            }
        } else {
            val name = when(by) {
                GroupBy.DAY -> b.date.format(dateFmt)
                GroupBy.MONTH -> b.date.format(monthFmt)
                else -> b.event.ifBlank { "No event" }
            }
            add(name, name, null, 1, sale.total, sale.saved)
        }
    }
    return if (by == GroupBy.EVENT || by == GroupBy.ITEM || by == GroupBy.RATE) rows.values.sortedByDescending { it.total }
        else rows.values.toList()
}

// Local mobile numbers default to India. Explicit international prefixes take precedence.
fun whatsAppNumber(input: String): String? {
    val raw = input.trim().replace(Regex("[\\s().-]"), "")
    val local = Regex("[6-9][0-9]{9}")
    val digits = when {
        raw.startsWith("+") -> raw.drop(1)
        raw.startsWith("00") -> raw.drop(2)
        raw.startsWith("0") && local.matches(raw.drop(1)) -> "91" + raw.drop(1)
        local.matches(raw) -> "91$raw"
        raw.startsWith("91") -> raw
        else -> return null
    }
    if (digits.startsWith("91") && !local.matches(digits.drop(2))) return null
    return digits.takeIf { Regex("[1-9][0-9]{7,14}").matches(it) }
}

// WhatsApp turns *this* bold and _this_ italic. Other apps show the marks, so they can be left out.
fun Bill.receiptText(marks: Boolean = true, items: Boolean = true): String = buildString {
    fun clean(text: String) = text.filterNot { it in "*_~`" }.trim()
    fun bold(text: String) = if (marks) "*$text*" else text
    fun soft(text: String) = if (marks) "_${text}_" else text
    val rule = "━".repeat(12)
    appendLine(bold(clean(stall).ifBlank { "Fair Biller" }))
    if (clean(event).isNotEmpty()) appendLine(soft(clean(event)))
    appendLine()
    appendLine("🧾 " + bold("Bill $code"))
    appendLine(date.format(dateFmt) + "  ·  " + time.format(timeFmt))
    appendLine(rule)
    if (!items) appendLine(sale.lines.sumOf { it.qty }.let { if (it == 1) "1 item" else "$it items" })
    else sale.lines.forEachIndexed { i, line ->
        if (i > 0) appendLine()
        appendLine(bold(clean(line.name).ifBlank { "Item" }))
        appendLine(line.qty.toString() + " × " + money(line.price) + " = " + money(line.gross))
        if (line.saving > 0) appendLine("Item discount  −" + money(line.saving) + "  =  " + money(line.subtotal))
    }
    appendLine(rule)
    if (sale.billOff > 0) appendLine("Total discount  −" + money(sale.billOff))
    appendLine(bold("TOTAL  " + money(sale.total)))
    appendLine("✅ " + when (payment) { "Cash" -> "Paid in cash"; "UPI" -> "Paid by UPI"; else -> "Nothing to pay" })
    appendLine()
    if (sale.saved > 0) appendLine(soft("You saved " + money(sale.saved)))
    val who = clean(sale.customer)
    append("Thank you" + (if (who.isEmpty()) "" else ", $who") + "! 🙏")
}

// The words under the PDF. WhatsApp cuts them at 1024 characters, so a long bill leaves the items to the PDF.
fun Bill.caption(): String = receiptText().takeIf { it.length <= 1024 } ?: receiptText(items = false)
