package com.example.audeur

import android.content.Context
import org.junit.Assert.assertEquals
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
    private val bank = DatedRate(Rate("1.6412".toBigDecimal()), today.minusDays(1))
    private var answer: () -> DatedRate = { bank }
    private var asked = 0
    private var clock = 1_000_000_000L

    private fun book() = RateBook(
        prefs, fetch = { asked++; answer() },
        background = Executor { it.run() }, main = Executor { it.run() },
        now = { clock }, today = { today },
    )

    @Test fun `reads the bank's answer`() {
        val json = """{"amount":1.0,"base":"EUR","date":"2026-12-24","rates":{"AUD":1.6412}}"""
        assertEquals(bank, BankRates.parse(json))
    }

    @Test fun `an answer that is not a rate is an error`() {
        for (bad in listOf("<html>", "{}", """{"date":"2026-12-24","rates":{"AUD":0}}""")) {
            assertThrows(Exception::class.java) { BankRates.parse(bad) }
        }
    }

    @Test fun `offline the first time there is no rate, not a made up one`() {
        answer = { throw IOException() }
        val book = book().apply { refresh() }
        assertNull(book.rate)
        assertEquals(RateStatus.Missing(loading = false), book.status)
    }

    @Test fun `offline later the last rate stays, and says so`() {
        book().refresh()
        clock += 3_600_000
        answer = { throw IOException() }
        val book = book().apply { refresh() }
        assertEquals(bank.rate, book.rate)
        assertEquals(RateStatus.Bank(bank.date, failed = true, old = false), book.status)
    }

    @Test fun `does not ask again within a quarter of an hour, unless told to`() {
        book().refresh()
        clock += 60_000
        book().refresh()
        assertEquals(1, asked)
        book().refresh(force = true)
        assertEquals(2, asked)
        clock += 15 * 60_000
        book().refresh()
        assertEquals(3, asked)
    }

    @Test fun `your own rate survives the bank's until you give it up`() {
        val own = Rate("0.6".toBigDecimal(), perEuro = false)
        book().useOwn(own)
        val book = book().apply { refresh() }
        assertEquals(own, book.rate)
        assertEquals(RateStatus.Manual(today), book.status)
        book.useBank()
        assertEquals(bank.rate, book.rate)
        assertEquals(bank.rate, book().rate)
    }

    @Test fun `a damaged note is as good as none`() {
        prefs.edit().putString("bank", "1.6|eur").putString("manual", "x|eur|2026-12-24").apply()
        assertNull(book().rate)
    }
}
