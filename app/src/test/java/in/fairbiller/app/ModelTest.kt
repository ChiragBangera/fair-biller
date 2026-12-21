package `in`.fairbiller.app

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test fun amountAndNames() {
        assertEquals(1250L,parse("12.5"))
        assertEquals(1L,parse(".01"))
        assertEquals("₹1,23,456.78",money(12345678L))
        assertEquals("Kurti Set",proper("  kUrTI    SET "))
        assertEquals("T-Shirt",proper("t-shirt"))
        assertEquals("ಸೀರೆ",proper("ಸೀರೆ"))
    }

    @Test fun discountsAndEdit() {
        val s=Sale(listOf(Line("Saree",120000,1,Discount(1000,true)),
            Line("Kurti",25000,2,Discount(5000))),Discount(1000,true))
        assertEquals(170000,s.gross)
        assertEquals(153000,s.subtotal)
        assertEquals(137700,s.total)
        assertEquals(32300,s.saved)
        assertEquals(listOf(10800L,4500L),s.allocations())
        assertFalse(Discount(10001,true).valid(999999))
        assertFalse(Discount(1500).valid(1000))
        val over = s.copy(discount=Discount(150000)).removeLine(1)
        assertFalse(over.valid)
        assertTrue(over.copy(discount=Discount()).valid)
        assertFalse(s.replaceLine(0,Line("Saree",0)).valid)
        assertEquals(Sale(),over.removeLine(0))
        assertEquals(0L,Sale(listOf(Line("Free",1,discount=Discount(10000,true)))).total)
        assertEquals(1L,Discount(5000,true).off(1))
    }

    @Test fun whatsAppNumbersAndReceipt() {
        for (formatted in listOf("9876543210","09876543210","91 98765-43210","+91 (98765) 43210","00919876543210"))
            assertEquals("919876543210",whatsAppNumber(formatted))
        assertEquals("14155550123",whatsAppNumber("+1 (415) 555-0123"))
        for(invalid in listOf("", "123", "1234567890", "987654321x", "+91", "+9109876543210"))
            assertNull(whatsAppNumber(invalid))
        val sale = Sale(listOf(Line("Saree",59000,2,Discount(1000,true))),Discount(6200),"Asha","9876543210")
        val text = Bill(sale,"Winter Fair","A & B","UPI",Bank("Bank","Test","private@bank"),42).receiptText()
        for (expected in listOf("#0042","Saree","2 × ₹590","−₹118","−₹62","₹1,000","A & B","Asha"))
            assertTrue(expected,text.contains(expected))
        assertTrue(text,text.contains("Item discount  −₹118"))
        assertTrue(text,text.contains("Total discount  −₹62"))
        assertFalse(text,text.contains("Bill discount"))
        assertFalse(text,text.contains("  Discount  −"))
        assertFalse(text.contains("private@bank"))
        assertFalse(text.contains(sale.phone))
    }

    @Test fun itemReportsAlwaysReconcile() {
        val random=Random(45)
        repeat(500) {
            val lines=List(random.nextInt(1,15)) { i ->
                Line("Item $i",random.nextLong(1,999999999),random.nextInt(1,1000),
                    Discount(random.nextLong(0,10001),true))
            }
            val s=Sale(lines,Discount(random.nextLong(0,10001),true))
            val totals=summarize(listOf(Bill(s,"Market","","Cash")),GroupBy.ITEM)
            assertEquals(s.billOff,s.allocations().sum())
            assertEquals(s.total,totals.sumOf {it.total})
            assertEquals(s.saved,totals.sumOf {it.saved})
            assertTrue(totals.all { it.total>=0 })
            val rates=summarize(listOf(Bill(s,"Market","","Cash")),GroupBy.RATE)
            assertEquals(s.total,rates.sumOf {it.total})
            assertEquals(s.saved,rates.sumOf {it.saved})
            assertTrue(rates.all { it.rate!=null && it.total>=0 })
        }
    }

    @Test fun itemRateReportsGroupByItemAndRate() {
        val first=Bill(Sale(listOf(Line("Saree",59900,10)),Discount(1000,true)),"Market","","Cash")
        val second=Bill(Sale(listOf(Line("Saree",59900,2),Line("Saree",65000,1))),"Market","","Cash")
        val bills=listOf(first,second)
        assertEquals(539100L,first.sale.total)
        assertEquals(59900L,first.sale.saved)
        val rows=summarize(bills,GroupBy.RATE)
        assertEquals(listOf("Saree" to 59900L,"Saree" to 65000L),rows.map { it.name to it.rate })
        assertEquals(listOf(12,1),rows.map { it.count })
        assertEquals(listOf(658900L,65000L),rows.map { it.total })
        assertEquals(listOf(59900L,0L),rows.map { it.saved })
        assertEquals(723900L,rows.sumOf { it.total })
        val byItem=summarize(bills,GroupBy.ITEM)
        assertEquals(1,byItem.size)
        assertEquals(13,byItem.first().count)
        assertEquals(723900L,byItem.first().total)
        assertEquals(59900L,byItem.first().saved)
    }

    @Test fun datesAndEvents() {
        val today=LocalDate.of(2026,1,2)
        fun sale(day:String,event:String)=Bill(Sale(listOf(Line("Item",501))),event,"","Cash",timestamp=day+"T23:59:59")
        val bills=listOf(sale("2026-01-02","North"),sale("2025-12-31","South"),sale("2025-12-28","North"))
        fun count(f:Filter)=bills.count {f.matches(it,today)}
        assertEquals(1,count(Filter(Period.TODAY)))
        assertEquals(2,count(Filter(Period.WEEK)))
        assertEquals(1,count(Filter(Period.YEAR)))
        assertEquals(1,count(Filter(Period.MONTH)))
        assertEquals(2,count(Filter(Period.PICK,start=today.minusMonths(1))))
        assertEquals(2,count(Filter(Period.RANGE,start=today.minusDays(2),end=today)))
        assertEquals(1,count(Filter(Period.RANGE,"North",today.minusDays(2),today)))
        assertEquals("North",summarize(bills,GroupBy.EVENT).first().name)
        assertEquals(3,summarize(bills,GroupBy.DAY).size)
        assertEquals(2,summarize(bills,GroupBy.MONTH).size)
    }

    @Test fun upiEncodesPaiseAndName() {
        val uri=upiUri(Bank("Test","A & B","sample@bank"),12345,"FB123")
        assertEquals("upi://pay?pa=sample%40bank&pn=A%20%26%20B&am=123.45&cu=INR&tr=FB123&tn=Fair%20Biller%20FB123",uri)
    }

    @Test fun recentPricesAreNewestFirstWithoutRepeats() {
        fun bill(vararg lines: Line)=Bill(Sale(lines.toList()),"","","Cash")
        // Bills are stored newest first.
        val bills=listOf(bill(Line("Honey",25000),Line("Bag",100)),bill(Line("Honey",40000)),
            bill(Line("Honey",25000)),bill(Line("Honey",10000)),bill(Line("Honey",5000)))
        assertEquals(listOf(25000L,40000L,10000L),recentPrices(bills,"Honey"))
        assertEquals(emptyList<Long>(),recentPrices(bills,"Candle"))
    }

    @Test fun takingsSplitCashAndUpi() {
        fun bill(total: Long, how: String)=Bill(Sale(listOf(Line("Item",total))),"","",how)
        assertEquals(Takings(700,500),takings(listOf(bill(300,"Cash"),bill(400,"Cash"),bill(500,"UPI"))))
        assertEquals(Takings(0,0),takings(emptyList()))
    }

    @Test fun typedMoneyKeepsUnfinishedDecimals() {
        assertEquals("₹0",typedMoney(""))
        assertEquals("₹1,200",typedMoney("1200"))
        assertEquals("₹1,200.",typedMoney("1200."))
        assertEquals("₹1,200.5",typedMoney("1200.5"))
        assertEquals("₹0.05",typedMoney("0.05"))
        assertEquals("₹12,34,567",typedMoney("1234567"))
    }
}
