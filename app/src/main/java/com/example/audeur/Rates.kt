package com.example.audeur

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * An exchange rate, kept the way it was given: [value] A$ for 1 € when [perEuro],
 * € for 1 A$ otherwise. Inverting it to store it would lose cents.
 */
data class Rate(val value: BigDecimal, val perEuro: Boolean = true) {

    init {
        require(value.signum() > 0) { "a rate is more than zero" }
    }

    /** Rounded to the cent, halves up. */
    fun convert(amount: BigDecimal, eurToAud: Boolean): BigDecimal =
        if (eurToAud == perEuro) (amount * value).setScale(2, RoundingMode.HALF_UP)
        else amount.divide(value, 2, RoundingMode.HALF_UP)

    /** What one unit of the currency being typed is worth. */
    fun perUnit(eurToAud: Boolean): BigDecimal =
        if (eurToAud == perEuro) value else BigDecimal.ONE.divide(value, 6, RoundingMode.HALF_UP)
}

data class DatedRate(val rate: Rate, val date: LocalDate)

/** What there is to say about the rate in use. */
sealed interface RateStatus {
    /** None yet: [loading], or it could not be fetched. */
    data class Missing(val loading: Boolean) : RateStatus

    /** Typed by the person on [date]. */
    data class Manual(val date: LocalDate) : RateStatus

    /** The central bank's. [failed]: the last attempt to renew it did not work. */
    data class Bank(val date: LocalDate, val failed: Boolean, val old: Boolean) : RateStatus

    companion object {
        /**
         * The bank publishes on working days, in the afternoon. The longest usual gap is
         * Easter, Thursday to Tuesday: more than this many days means it was not renewed.
         */
        const val USUAL_GAP_DAYS = 5L

        fun of(
            manual: DatedRate?,
            bank: DatedRate?,
            loading: Boolean,
            failed: Boolean,
            today: LocalDate,
        ): RateStatus = when {
            manual != null -> Manual(manual.date)
            bank == null -> Missing(loading)
            else -> Bank(
                date = bank.date,
                failed = failed,
                old = ChronoUnit.DAYS.between(bank.date, today) > USUAL_GAP_DAYS,
            )
        }
    }
}
