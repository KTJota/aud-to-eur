package com.example.audeur

import java.math.BigDecimal

enum class Side {
    TOP, BOTTOM;

    val other: Side get() = if (this == TOP) BOTTOM else TOP
}

/** Two currencies and an amount typed in one of them; the other is worked out. */
class Converter(
    private val style: NumberStyle,
    var top: String,
    var bottom: String,
    amount: String = "",
    typedIn: Side = Side.TOP,
) {
    var amount: String = amount
        private set
    var typedIn: Side = typedIn
        private set

    /** From [top] to [bottom]. */
    var rate: Rate? = null

    fun currency(side: Side): String = if (side == Side.TOP) top else bottom

    /** The other side's figure. Null without a rate: an unknown result is not a zero. */
    val result: BigDecimal?
        get() {
            val rate = rate ?: return null
            val typed = Amounts.parse(amount, style) ?: BigDecimal.ZERO
            return (if (typedIn == Side.TOP) rate else rate.reversed()).convert(typed)
        }

    fun type(side: Side, text: String) {
        typedIn = side
        amount = text
    }

    /** The currencies change places and the figure stays: 100 AUD in EUR becomes 100 EUR in AUD. */
    fun swap() {
        top = bottom.also { bottom = top }
        rate = rate?.reversed()
    }

    /** Choosing the one on the other side swaps them. */
    fun choose(side: Side, code: String) {
        when {
            code == currency(side) -> return
            code == currency(side.other) -> swap()
            side == Side.TOP -> { top = code; rate = null }
            else -> { bottom = code; rate = null }
        }
    }
}
