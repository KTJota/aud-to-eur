package com.example.audeur

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** How numbers are written: «1.234,50» in Spanish, "1,234.50" in English. */
data class NumberStyle(val decimal: Char) {
    val group: Char = if (decimal == ',') '.' else ','

    private fun formatter(pattern: String) = DecimalFormat(
        pattern,
        DecimalFormatSymbols(Locale.ROOT).also {
            it.decimalSeparator = decimal
            it.groupingSeparator = group
        }
    ).also { it.roundingMode = RoundingMode.HALF_UP }

    /** To be read: thousands grouped, two decimals. */
    fun money(value: BigDecimal): String = formatter("#,##0.00").format(value)

    /** To be typed over or pasted elsewhere: no grouping, two decimals. */
    fun plain(value: BigDecimal): String = formatter("0.00").format(value)

    fun rate(value: BigDecimal): String = formatter("0.000").format(value)

    /** The rate with everything it has, for its editor. */
    fun fullRate(value: BigDecimal): String = formatter("0.000###").format(value)
}

/** What fits in a field. */
data class FieldLimits(val integers: Int, val decimals: Int) {
    companion object {
        val AMOUNT = FieldLimits(integers = 9, decimals = 2)
        val RATE = FieldLimits(integers = 4, decimals = 6)
    }
}

object Amounts {

    /** Reads what a field holds, which only ever has the decimal separator. Null if there is no number. */
    fun parse(text: String, style: NumberStyle): BigDecimal? {
        if (text.none { it in '0'..'9' }) return null
        return text.replace(style.decimal, '.').toBigDecimalOrNull()
    }

    /**
     * What is left of [insert] when it is typed or pasted between [before] and [after].
     *
     * Keyboards disagree on which decimal key they show, so a typed «.» and a typed «,»
     * both mean the decimal separator. A pasted «A$ 1.234,56» comes in as 1234,56.
     */
    fun accept(
        before: String,
        insert: String,
        after: String,
        style: NumberStyle,
        limits: FieldLimits = FieldLimits.AMOUNT,
    ): String {
        val accepted = StringBuilder()
        for (c in ungroup(insert, style)) {
            if (fits(before + accepted + c + after, style, limits)) accepted.append(c)
        }
        return accepted.toString()
    }

    private fun fits(text: String, style: NumberStyle, limits: FieldLimits): Boolean {
        val parts = text.split(style.decimal)
        return parts.size <= 2 &&
            parts.all { part -> part.all { it in '0'..'9' } } &&
            parts[0].length <= limits.integers &&
            (parts.getOrNull(1)?.length ?: 0) <= limits.decimals
    }

    /** Leaves digits and one kind of separator, the decimal one. */
    private fun ungroup(raw: String, style: NumberStyle): String {
        val s = raw.filter { it in '0'..'9' || it == '.' || it == ',' }
        val last = s.lastIndexOfAny(charArrayOf('.', ','))
        if (last < 0) return s
        val separator = s[last]
        val mixed = s.any { (it == '.' || it == ',') && it != separator }
        val repeated = s.count { it == separator } > 1
        val decimalAt = when {
            mixed -> if (repeated) -1 else last
            repeated -> -1
            // «1.234» alone: thousands if that is how they are written here.
            separator == style.group && last in 1..3 && s.length - last == 4 -> -1
            else -> last
        }
        return buildString {
            s.forEachIndexed { i, c ->
                if (i == decimalAt) append(style.decimal) else if (c in '0'..'9') append(c)
            }
        }
    }
}
