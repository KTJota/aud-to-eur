package com.example.audeur

import android.content.SharedPreferences

/** The two currencies on the card, which are also the widget's, and the last ones used. */
class PairMemory(private val prefs: SharedPreferences) {

    val top: String get() = read("top") ?: if (wasReversed) "EUR" else "AUD"
    val bottom: String get() = read("bottom") ?: if (wasReversed) "AUD" else "EUR"

    val recent: List<String>
        get() = (listOf(top, bottom) + prefs.getString("recent", "").orEmpty().split(" "))
            .filter { it in Currencies.ALL }.distinct()

    fun save(top: String, bottom: String) {
        val recent = (listOf(top, bottom) + recent).distinct().take(MAX_RECENT)
        prefs.edit().putString("top", top).putString("bottom", bottom)
            .putString("recent", recent.joinToString(" ")).apply()
    }

    private fun read(key: String) = prefs.getString(key, null)?.takeIf { it in Currencies.ALL }

    /** How version 2, which only had these two, kept the direction. */
    private val wasReversed get() = prefs.getBoolean("eur_to_aud", false)

    private companion object {
        const val MAX_RECENT = 6
    }
}
