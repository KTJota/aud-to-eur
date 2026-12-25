package com.example.audeur

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** How numbers are written: «1.234,50» in Spanish, "1,234.50" in English. */
data class NumberStyle(val decimal: Char) {
    val group: Char = if (decimal == ',') '.' else ','

    // By hand: Android's formatter is a lot to load for so little.
    private fun write(value: BigDecimal, decimals: Int): String =
        value.setScale(decimals, RoundingMode.HALF_UP).toPlainString().replace('.', decimal)

    /** To be read: thousands grouped, with the [decimals] its currency has. */
    fun money(value: BigDecimal, decimals: Int): String =
        grouped(plain(value, decimals))

    /** To be typed over or pasted elsewhere: the same without grouping. */
    fun plain(value: BigDecimal, decimals: Int): String =
        write(value, enough(value, decimals, significant = 2))

    /** What is being typed, with its thousands: «1234567,8» is «1.234.567,8». */
    fun grouped(typed: String): String {
        val whole = typed.substringBefore(decimal)
        return whole.reversed().chunked(3).joinToString(group.toString()).reversed() + typed.drop(whole.length)
    }

    /** 0,609 · 0,00578 · 19.696,00 */
    fun rate(value: BigDecimal): String {
        val decimals = if (value >= HUNDRED) 2 else 3
        val places = value.precision().let { significant -> 3 - (significant - value.scale()) }
        return grouped(write(value, maxOf(decimals, places)))
    }

    /** The rate with everything useful it has, for its editor. */
    fun fullRate(value: BigDecimal): String {
        val useful = value.round(MathContext(6, RoundingMode.HALF_UP)).stripTrailingZeros()
        return write(useful, useful.scale().coerceIn(3, 10))
    }

    /** Ten rupiahs are not zero euros: a figure too small for its currency shows more decimals. */
    private fun enough(value: BigDecimal, decimals: Int, significant: Int): Int {
        if (value.signum() == 0 || value >= BigDecimal.ONE.movePointLeft(decimals)) return decimals
        return maxOf(decimals, significant - (value.precision() - value.scale()))
    }

    private companion object {
        val HUNDRED: BigDecimal = BigDecimal(100)
    }
}

/** What fits in a field. */
data class FieldLimits(val integers: Int, val decimals: Int) {
    companion object {
        val AMOUNT = FieldLimits(integers = 12, decimals = 3)
        val RATE = FieldLimits(integers = 9, decimals = 10)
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
