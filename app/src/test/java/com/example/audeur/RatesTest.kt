package com.example.audeur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class RatesTest {
    private val rate = Rate("1.6412".toBigDecimal())
    private val today = LocalDate.of(2026, 12, 25)
    private fun n(s: String) = s.toBigDecimal()
    private fun dated(day: LocalDate) = DatedRate(rate, day)
    private fun status(bank: DatedRate?, manual: DatedRate? = null, loading: Boolean = false, failed: Boolean = false) =
        RateStatus.of(manual, bank, loading, failed, today)

    @Test fun `converts both ways, to the cent`() {
        assertEquals(n("60.93"), rate.convert(n("100"), eurToAud = false))
        assertEquals(n("164.12"), rate.convert(n("100"), eurToAud = true))
        assertEquals(n("0.00"), rate.convert(n("0"), eurToAud = false))
        assertEquals(n("609310260.18"), rate.convert(n("999999999"), eurToAud = false))
    }

    @Test fun `half a cent goes up`() {
        assertEquals(n("0.01"), Rate(n("0.5")).convert(n("0.01"), eurToAud = true))
        assertEquals(n("0.13"), Rate(n("8")).convert(n("1"), eurToAud = false))
    }

    @Test fun `a rate typed as euros per dollar is not inverted`() {
        val own = Rate(n("0.61"), perEuro = false)
        assertEquals(n("1.53"), own.convert(n("2.5"), eurToAud = false))
        assertEquals(n("0.61"), own.perUnit(eurToAud = false))
        assertEquals(n("1.639344"), own.perUnit(eurToAud = true))
    }

    @Test fun `zero and negative rates do not exist`() {
        assertThrows(IllegalArgumentException::class.java) { Rate(n("0")) }
        assertThrows(IllegalArgumentException::class.java) { Rate(n("-1")) }
    }

    @Test fun `says where the rate comes from`() {
        assertEquals(RateStatus.Missing(loading = true), status(null, loading = true))
        assertEquals(RateStatus.Missing(loading = false), status(null, failed = true))
        val day = today.minusDays(1)
        assertEquals(RateStatus.Bank(day, failed = false, old = false), status(dated(day)))
        assertEquals(RateStatus.Manual(today), status(dated(day), manual = dated(today)))
    }

    @Test fun `old starts after the longest usual gap`() {
        assertEquals(false, (status(dated(today.minusDays(5))) as RateStatus.Bank).old)
        assertEquals(true, (status(dated(today.minusDays(6))) as RateStatus.Bank).old)
    }

    private fun converter(amount: String, eurToAud: Boolean = false) =
        Converter(NumberStyle(','), amount, eurToAud).also { it.rate = rate }

    @Test fun `without a rate there is no result`() {
        assertNull(Converter(NumberStyle(','), "100").result)
    }

    @Test fun `an empty amount is zero`() = assertEquals(n("0.00"), converter("").result)

    @Test fun `swapping turns the result into the amount, and back`() {
        val c = converter("0,02")
        c.swap()
        assertEquals("0,01", c.amount)
        assertEquals(true, c.eurToAud)
        repeat(9) { c.swap() }
        assertEquals("0,02", c.amount)
        assertEquals(false, c.eurToAud)
    }

    @Test fun `typing after a swap starts from there`() {
        val c = converter("100")
        c.swap()
        c.type("50")
        c.swap()
        assertEquals("82,06", c.amount)
    }

    @Test fun `swapping keeps the amount when there is nothing to swap it for`() {
        val c = Converter(NumberStyle(','), "100")
        c.swap()
        assertEquals("100", c.amount)
        assertEquals("", converter("").apply { swap() }.amount)
    }
}
