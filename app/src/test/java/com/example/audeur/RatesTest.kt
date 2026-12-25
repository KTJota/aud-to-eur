package com.example.audeur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

class RatesTest {
    private val today = LocalDate.of(2026, 12, 25)
    private val table = RateTable(
        mapOf(
            "EUR" to quote("1", 0), "AUD" to quote("1.6435", 0),
            "THB" to quote("36.354", 1), "JPY" to quote("173.06", 0),
        )
    )

    private fun n(s: String) = s.toBigDecimal()
    private fun quote(value: String, daysAgo: Long) = RateTable.Quote(n(value), today.minusDays(daysAgo))
    private fun BigDecimal.cents() = setScale(2, RoundingMode.HALF_UP)
    private fun rate(from: String, to: String) = table.between(from, to)!!.rate

    @Test fun `converts between any two, both ways`() {
        assertEquals(n("60.85"), rate("AUD", "EUR").convert(n("100")).cents())
        assertEquals(n("164.35"), rate("EUR", "AUD").convert(n("100")).cents())
        assertEquals(n("2211.99"), rate("AUD", "THB").convert(n("100")).cents())
        assertEquals(n("47.60"), rate("THB", "JPY").convert(n("10")).cents())
    }

    @Test fun `there and back loses nothing`() {
        val there = rate("AUD", "THB")
        assertEquals(n("0.02"), there.reversed().convert(there.convert(n("0.02"))).cents())
    }

    @Test fun `a pair is as old as the older of the two`() {
        assertEquals(today.minusDays(1), table.between("AUD", "THB")!!.date)
        assertEquals(today, table.between("AUD", "EUR")!!.date)
    }

    @Test fun `a currency without a rate has no conversion`() = assertNull(table.between("AUD", "USD"))

    @Test fun `one that is missing today keeps the rate it had`() {
        val renewed = table.renewedWith(RateTable(mapOf("AUD" to quote("1.7", 0))))
        assertEquals(n("1.7"), renewed.perEuro.getValue("AUD").value)
        assertEquals(n("36.354"), renewed.perEuro.getValue("THB").value)
    }

    @Test fun `zero and negative rates do not exist`() {
        for (bad in listOf("0", "-1")) {
            assertThrows(IllegalArgumentException::class.java) { Rate("AUD", "EUR", n(bad), n("1")) }
        }
    }

    private fun status(official: LocalDate?, own: LocalDate? = null, loading: Boolean = false, failed: Boolean = false) =
        RateStatus.of(
            own?.let { DatedRate(rate("AUD", "EUR"), it) },
            official?.let { DatedRate(rate("AUD", "EUR"), it) }, loading, failed, today,
        )

    @Test fun `says where the rate comes from`() {
        assertEquals(RateStatus.Missing(loading = true), status(null, loading = true))
        assertEquals(RateStatus.Missing(loading = false), status(null, failed = true))
        val day = today.minusDays(1)
        assertEquals(RateStatus.Official(day, failed = false, old = false), status(day))
        assertEquals(RateStatus.Own(today), status(day, own = today))
    }

    @Test fun `old starts after the longest usual gap`() {
        assertEquals(false, (status(today.minusDays(5)) as RateStatus.Official).old)
        assertEquals(true, (status(today.minusDays(6)) as RateStatus.Official).old)
    }

    private fun converter(amount: String, side: Side = Side.TOP) =
        Converter(NumberStyle(','), "AUD", "EUR", amount, side).also { it.rate = rate("AUD", "EUR") }

    @Test fun `works out whichever side was not typed`() {
        val c = converter("100")
        assertEquals(n("60.85"), c.result!!.cents())
        c.type(Side.BOTTOM, "100")
        assertEquals(n("164.35"), c.result!!.cents())
    }

    @Test fun `without a rate there is no result, and an empty amount is zero`() {
        assertNull(Converter(NumberStyle(','), "AUD", "EUR", "100").result)
        assertEquals(0, converter("").result!!.signum())
    }

    @Test fun `swapping moves the currencies and leaves the amount`() {
        val c = converter("100")
        c.swap()
        assertEquals("EUR AUD 100", "${c.top} ${c.bottom} ${c.amount}")
        assertEquals(n("164.35"), c.result!!.cents())
    }

    @Test fun `choosing the other side's currency swaps them`() {
        val c = converter("100")
        c.choose(Side.TOP, "EUR")
        assertEquals("EUR AUD", "${c.top} ${c.bottom}")
        c.choose(Side.BOTTOM, "THB")
        assertEquals("EUR THB", "${c.top} ${c.bottom}")
        assertNull(c.rate)
    }
}
