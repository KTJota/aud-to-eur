package com.example.audeur

import java.math.BigDecimal

/** The conversion on screen: what is typed, in which direction, and what it comes to. */
class Converter(private val style: NumberStyle, amount: String = "", eurToAud: Boolean = false) {

    var amount: String = amount
        private set
    var eurToAud: Boolean = eurToAud
        private set
    var rate: Rate? = null

    private class Swap(val typed: String, val shown: String)

    private var lastSwap: Swap? = null

    /** Null when there is no rate: an unknown result is not a zero. */
    val result: BigDecimal?
        get() = rate?.convert(Amounts.parse(amount, style) ?: BigDecimal.ZERO, eurToAud)

    fun type(text: String) {
        amount = text
    }

    /**
     * Turns the conversion around: the result becomes the amount. Doing it twice brings
     * back exactly what was typed, instead of drifting a cent each time.
     */
    fun swap() {
        val previous = lastSwap
        val current = result
        val typed = amount
        amount = when {
            previous != null && previous.shown == typed -> previous.typed
            current == null || current.signum() == 0 -> typed
            else -> style.plain(current)
        }
        lastSwap = if (amount == typed) null else Swap(typed = typed, shown = amount)
        eurToAud = !eurToAud
    }
}
