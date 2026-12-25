package com.example.audeur

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
class RateBookTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("t", Context.MODE_PRIVATE)
    private val today = LocalDate.of(2026, 12, 25)
    private val yesterday = today.minusDays(1)
    private val json = """[
        {"date":"2026-12-24","base":"EUR","quote":"AUD","rate":1.6435},
        {"date":"2026-12-24","base":"EUR","quote":"THB","rate":36.354},
        {"date":"2026-12-24","base":"EUR","quote":"BTC","rate":2.2392e-05},
        {"date":"2026-12-24","base":"EUR","quote":"XAU","rate":0.00029561}]"""
    private var answer: () -> RateTable = { OfficialRates.parse(json) }
    private var asked = 0
    private var clock = 1_000_000_000L

    private fun book() = RateBook(
        prefs, fetch = { asked++; answer() },
        background = Executor { it.run() }, main = Executor { it.run() },
        now = { clock }, today = { today },
    )

    private fun RateBook.shown(from: String, to: String) =
        rate(from, to)?.let { NumberStyle('.').rate(it.value) }

    @Test fun `reads the answer, without gold or cryptocurrencies`() {
        val table = OfficialRates.parse(json)
        assertEquals(setOf("EUR", "AUD", "THB"), table.perEuro.keys)
        assertEquals(yesterday, table.between("EUR", "AUD")!!.date)
    }

    @Test fun `an answer that is not rates is an error`() {
        for (bad in listOf("<html>", "[]", "{}", """[{"date":"2026-12-24","base":"EUR","quote":"AUD","rate":0}]""")) {
            assertThrows(bad, Exception::class.java) { OfficialRates.parse(bad) }
        }
    }

    @Test fun `offline the first time there is no rate, not a made up one`() {
        answer = { throw IOException() }
        val book = book().apply { refresh() }
        assertNull(book.rate("AUD", "EUR"))
        assertEquals(RateStatus.Missing(loading = false), book.status("AUD", "EUR"))
    }

    @Test fun `offline later every pair still works, and says so`() {
        book().refresh()
        clock += 3_600_000
        answer = { throw IOException() }
        val book = book().apply { refresh() }
        assertEquals("0.608", book.shown("AUD", "EUR"))
        assertEquals("22.120", book.shown("AUD", "THB"))
        assertEquals(RateStatus.Official(yesterday, failed = true, old = false), book.status("THB", "AUD"))
    }

    @Test fun `does not ask again within a quarter of an hour, unless told to`() {
        var done = 0
        book().refresh { done++ }
        clock += 60_000
        book().refresh { done++ }
        assertEquals(1, asked)
        book().refresh(force = true) { done++ }
        assertEquals(2, asked)
        clock += 15 * 60_000
        book().refresh { done++ }
        assertEquals(3, asked)
        assertEquals(4, done)
    }

    @Test fun `your own rate is for its pair, both ways, until you give it up`() {
        book().apply { refresh() }.useOwn(Rate("AUD", "EUR", "0.6".toBigDecimal(), "1".toBigDecimal()))
        val book = book()
        assertEquals("0.600", book.shown("AUD", "EUR"))
        assertEquals("1.667", book.shown("EUR", "AUD"))
        assertEquals("22.120", book.shown("AUD", "THB"))
        assertEquals(RateStatus.Own(today), book.status("EUR", "AUD"))
        book.useOwn(Rate("EUR", "AUD", "2".toBigDecimal(), "1".toBigDecimal()))
        assertEquals("0.500", book().shown("AUD", "EUR"))
        book.useOfficial("AUD", "EUR")
        assertEquals("0.608", book().shown("AUD", "EUR"))
    }

    @Test fun `a damaged note is as good as none`() {
        prefs.edit().putString("table", "AUD|1.6").putString("own_AUD_EUR", "x|2026-12-24").apply()
        assertNull(book().rate("AUD", "EUR"))
        assertNotNull(book().apply { refresh() }.rate("AUD", "EUR"))
    }

    @Test fun `remembers the pair, and the direction from version 2`() {
        assertEquals("AUD EUR", PairMemory(prefs).run { "$top $bottom" })
        prefs.edit().putBoolean("eur_to_aud", true).apply()
        assertEquals("EUR AUD", PairMemory(prefs).run { "$top $bottom" })
        for (code in listOf("THB", "JPY", "CNY", "USD", "GBP", "CHF")) PairMemory(prefs).save(code, "EUR")
        assertEquals("CHF EUR", PairMemory(prefs).run { "$top $bottom" })
        assertEquals(listOf("CHF", "EUR", "GBP", "USD", "CNY", "JPY"), PairMemory(prefs).recent)
    }

    @Test fun `a new book finds any pair among the saved ones`() {
        book().refresh()
        val book = book()
        for (from in listOf("EUR", "AUD", "THB")) for (to in listOf("EUR", "AUD", "THB")) {
            assertNotNull("$from $to", book.rate(from, to))
        }
        assertEquals("22.120", book.shown("AUD", "THB"))
        assertNull(book.rate("AUD", "JPY"))
    }

    @Test fun `the day is short, with the year only if it is another one`() {
        val app = RuntimeEnvironment.getApplication()
        assertEquals("25 Dec", shortDay(app, today, today))
        assertEquals("1 Jan 2025", shortDay(app, LocalDate.of(2025, 1, 1), today))
    }
}
