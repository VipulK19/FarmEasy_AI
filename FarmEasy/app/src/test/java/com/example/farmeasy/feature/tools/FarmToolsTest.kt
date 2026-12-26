package com.example.farmeasy.feature.tools

import org.junit.Test
import org.junit.Assert.*

class FarmToolsTest {
    private fun quote(date: String, rate: Int, variety: String = "Red") =
        "<tr><td colspan='7'>$date</td></tr><tr>" +
            listOf("Pune", variety, "क्विंटल", 40, 100, 400, rate).joinToString("") { "<td>$it</td>" } + "</tr>"

    @Test fun dailyChange() {
        val html = quote("02/01/2026", 280) + quote("01/01/2026", 240)
        val p = prices(html, 20455).single()
        assertEquals(40, p.change)
        assertEquals("02/01/2026", dayText(p.day))
    }

    @Test fun gapsAndDifferentVarieties() {
        val html = quote("03/01/2026", 220) + quote("01/01/2026", 240) + quote("02/01/2026", 300, "White")
        assertTrue(prices(html, 20458).all { it.change == null })
    }

    @Test fun rejectInvalidReports() {
        val html = quote("03/01/2026", 900) + quote("31/02/2026", 200) + quote("01/01/2027", 250)
        assertTrue(prices(html, 20458).isEmpty())
    }

    @Test fun amountPrecision() {
        assertEquals(12505L, parsePaise("125.05"))
        listOf("0", "-20", "1.222", "10e4", "", "₹50").forEach { assertNull(parsePaise(it)) }
    }

    @Test fun ledger() {
        val season = Season("one", "Demo", 1, 91, entries = listOf(
            Entry("1", "Seeds", 1, -12050), Entry("2", "Sale", 88, 80000)))
        assertEquals(67950L, season.income - season.spent)
    }

    @Test fun calendar() {
        val plan = Season("test", "Soybean", 20000, 20090).schedule()
        assertEquals(listOf(20000, 20007, 20022, 20045, 20076, 20090), plan.map { it.first })
    }
}
