package com.example.audeur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountsTest {
    private val es = NumberStyle(',')
    private val en = NumberStyle('.')

    private fun type(keys: String, style: NumberStyle = es, limits: FieldLimits = FieldLimits.AMOUNT) =
        keys.fold("") { text, key -> text + Amounts.accept(text, key.toString(), "", style, limits) }

    private fun paste(text: String, style: NumberStyle = es) = Amounts.accept("", text, "", style)

    @Test fun `either decimal key works in either language`() {
        assertEquals("12,5", type("12.5"))
        assertEquals("12,5", type("12,5"))
        assertEquals("12.5", type("12,5", en))
    }

    @Test fun `a second separator and a third decimal are ignored`() {
        assertEquals("1,23", type("1,2,34"))
        assertEquals("1,23", type("1..2.3"))
    }

    @Test fun `typing stops at nine digits`() = assertEquals("123456789,12", type("1234567891,123"))

    @Test fun `a digit in the middle counts too`() {
        assertEquals("", Amounts.accept("1,2", "9", "3", es))
        assertEquals("9", Amounts.accept("1", "9", ",23", es))
        assertEquals("", Amounts.accept("1", ",", "234", es))
    }

    @Test fun `pasting understands how prices are written`() {
        assertEquals("1234,56", paste("A$ 1.234,56"))
        assertEquals("1234,56", paste("1,234.56 AUD"))
        assertEquals("1234567,8", paste("1.234.567,8"))
        assertEquals("1234567", paste("1.234.567"))
        assertEquals("24,50", paste("$24.50"))
        assertEquals("", paste("gratis"))
    }

    @Test fun `a lone group of three is thousands only where it is written so`() {
        assertEquals("1234", paste("1.234"))
        assertEquals("1,23", paste("1,234"))
        assertEquals("1234", paste("1,234", en))
    }

    @Test fun `parses what a field can hold`() {
        assertEquals("1234.5".toBigDecimal(), Amounts.parse("1234,5", es))
        assertEquals(0, "0.5".toBigDecimal().compareTo(Amounts.parse(",5", es)))
        assertEquals(0, "5".toBigDecimal().compareTo(Amounts.parse("5,", es)))
        assertNull(Amounts.parse("", es))
        assertNull(Amounts.parse(",", es))
    }

    @Test fun `writes figures the way each language does`() {
        val n = "1234567.895".toBigDecimal()
        assertEquals("1.234.567,90", es.money(n))
        assertEquals("1,234,567.90", en.money(n))
        assertEquals("1234567,90", es.plain(n))
        assertEquals("0,00", es.money("0".toBigDecimal()))
        assertEquals("1,641", es.rate("1.6412".toBigDecimal()))
        assertEquals("1,6412", es.fullRate("1.6412".toBigDecimal()))
        assertEquals("1,600", es.fullRate("1.6".toBigDecimal()))
    }
}
