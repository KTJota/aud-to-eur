package com.example.audeur

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** «24 dic», with the year only when it is another one. */
fun shortDay(date: LocalDate, locale: Locale, today: LocalDate = LocalDate.now()): String {
    val pattern = if (date.year == today.year) "d MMM" else "d MMM yyyy"
    return date.format(DateTimeFormatter.ofPattern(pattern, locale))
}
