package com.example.audeur

import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * What one unit of [from] is worth in [to]: [top] / [bottom]. Kept as a fraction, because
 * dividing first and multiplying later loses cents.
 */
class Rate(val from: String, val to: String, private val top: BigDecimal, private val bottom: BigDecimal) {

    init {
        require(top.signum() > 0 && bottom.signum() > 0) { "a rate is more than zero" }
    }

    val value: BigDecimal get() = top.divide(bottom, MathContext.DECIMAL64)

    fun reversed() = Rate(to, from, bottom, top)

    /** Not rounded: how many decimals to show depends on the currency. */
    fun convert(amount: BigDecimal): BigDecimal =
        (amount * top).divide(bottom, MathContext.DECIMAL128)
}

data class DatedRate(val rate: Rate, val date: LocalDate)

/** What a euro is worth in each currency, and from which day each figure is. */
data class RateTable(val perEuro: Map<String, Quote>) {

    data class Quote(val value: BigDecimal, val date: LocalDate)

    /** Null if either is missing. It is as old as the older of the two. */
    fun between(from: String, to: String): DatedRate? {
        val a = perEuro[from] ?: return null
        val b = perEuro[to] ?: return null
        return DatedRate(Rate(from, to, top = b.value, bottom = a.value), minOf(a.date, b.date))
    }

    /** A currency that is missing one day keeps the rate it had. */
    fun renewedWith(newer: RateTable) = RateTable(perEuro + newer.perEuro)
}

/** What there is to say about the rate in use. */
sealed interface RateStatus {
    /** None yet: [loading], or it could not be fetched. */
    data class Missing(val loading: Boolean) : RateStatus

    /** Typed by the person on [date]. */
    data class Own(val date: LocalDate) : RateStatus

    /** The official one. [failed]: the last attempt to renew it did not work. */
    data class Official(val date: LocalDate, val failed: Boolean, val old: Boolean) : RateStatus

    companion object {
        /**
         * Central banks publish on working days. The longest usual gap is Easter, Thursday to
         * Tuesday: more than this many days means it was not renewed.
         */
        const val USUAL_GAP_DAYS = 5L

        fun of(
            own: DatedRate?,
            official: DatedRate?,
            loading: Boolean,
            failed: Boolean,
            today: LocalDate,
        ): RateStatus = when {
            own != null -> Own(own.date)
            official == null -> Missing(loading)
            else -> Official(
                date = official.date,
                failed = failed,
                old = ChronoUnit.DAYS.between(official.date, today) > USUAL_GAP_DAYS,
            )
        }
    }
}
