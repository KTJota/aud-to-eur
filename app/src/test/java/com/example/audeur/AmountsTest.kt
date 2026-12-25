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

    @Test fun `a second separator is ignored`() {
        assertEquals("1,234", type("1,2,34"))
        assertEquals("1,23", type("1..2.3"))
    }

    @Test fun `typing stops at twelve digits and three decimals`() =
        assertEquals("123456789012,123", type("1234567890123,1234"))

    @Test fun `a digit in the middle counts too`() {
        assertEquals("", Amounts.accept("1,2", "9", "34", es))
        assertEquals("9", Amounts.accept("1", "9", ",23", es))
        assertEquals("", Amounts.accept("1", ",", "2345", es))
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
        assertEquals("1,234", paste("1,234"))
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
        assertEquals("1.234.567,90", es.money(n, 2))
        assertEquals("1,234,567.90", en.money(n, 2))
        assertEquals("1234567,90", es.plain(n, 2))
        assertEquals("0,00", es.money("0".toBigDecimal(), 2))
    }

    @Test fun `each currency has its decimals`() {
        assertEquals("17.306", es.money("17305.5".toBigDecimal(), Currencies.decimals("JPY")))
        assertEquals("0,333", es.money("0.3326".toBigDecimal(), Currencies.decimals("KWD")))
    }

    @Test fun `a tiny amount is not zero`() {
        assertEquals("0,00051", es.money("0.00050772".toBigDecimal(), 2))
        assertEquals("0,58", es.money("0.578".toBigDecimal(), 0))
        assertEquals("0,01", es.money("0.01".toBigDecimal(), 2))
    }

    @Test fun `rates show three figures that mean something`() {
        assertEquals("0,609", es.rate("0.60846".toBigDecimal().add("0.0005".toBigDecimal())))
        assertEquals("1,644", es.rate("1.6435".toBigDecimal()))
        assertEquals("0,0275", es.rate("0.027507".toBigDecimal()))
        assertEquals("0,00578", es.rate("0.0057783".toBigDecimal()))
        assertEquals("19.696,00", es.rate("19696".toBigDecimal()))
        assertEquals("0,0275073", es.fullRate("0.02750729".toBigDecimal()))
        assertEquals("1,6435", es.fullRate("1.6435".toBigDecimal()))
        assertEquals("1,600", es.fullRate("1.6".toBigDecimal()))
    }
}
