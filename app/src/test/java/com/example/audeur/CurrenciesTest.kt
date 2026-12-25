package com.example.audeur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class CurrenciesTest {
    private val es = Locale("es")
    private fun first(text: String, locale: Locale = es) = Currencies.search(text, locale).firstOrNull()

    @Test fun `every currency is there once, with a name and its decimals`() {
        assertEquals(Currencies.ALL.size, Currencies.ALL.toSet().size)
        val nameless = Currencies.ALL.filter { Currencies.name(it, es) == it }
        assertEquals(emptyList<String>(), nameless)
        assertEquals(listOf(0, 0, 2, 3), listOf("JPY", "VND", "THB", "KWD").map(Currencies::decimals))
    }

    @Test fun `finds by code, name and country, with or without accents`() {
        assertEquals("THB", first("thb"))
        assertEquals("THB", first("baht"))
        assertEquals("THB", first("Tailandia"))
        assertEquals("CNY", first("china"))
        assertEquals("JPY", first("japon"))
        assertEquals("JPY", first("yen"))
        assertEquals("EUR", first("España"))
        assertEquals("USD", first("estados unidos"))
        assertEquals("CNY", first("yuan", Locale.ENGLISH))
    }

    @Test fun `also in English on a Spanish phone`() = assertEquals("GBP", first("british pound"))

    @Test fun `nothing for what does not exist`() =
        assertEquals(emptyList<String>(), Currencies.search("galeones", es))

    @Test fun `the ones you use go first`() {
        val list = Currencies.search("", es, recent = listOf("THB", "AUD", "???"))
        assertEquals(listOf("THB", "AUD", "EUR", "USD"), list.take(4))
        assertEquals(Currencies.ALL.size, list.size)
        assertTrue(Currencies.search("dolar", es, recent = listOf("NZD")).first() == "NZD")
    }
}
