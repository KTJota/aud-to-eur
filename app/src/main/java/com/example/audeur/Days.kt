package com.example.audeur

import android.content.Context
import java.time.LocalDate

/** «24 dic», with the year only when it is another one. */
fun shortDay(context: Context, date: LocalDate, today: LocalDate = LocalDate.now()): String {
    val month = context.getString(R.string.months).split(" ")[date.monthValue - 1]
    return "${date.dayOfMonth} $month" + if (date.year == today.year) "" else " ${date.year}"
}
