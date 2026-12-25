package com.example.audeur

import java.text.Normalizer
import java.util.Currency
import java.util.Locale

/** The currencies one can choose. Their names come from Android, in the phone's language. */
object Currencies {

    /** What people look for most, first. */
    private val COMMON = (
        "EUR USD GBP JPY CNY AUD THB CHF CAD NZD SGD HKD KRW INR IDR VND PHP MYR TWD " +
            "MXN BRL ARS COP CLP PEN TRY AED MAD EGP ZAR SEK NOK DKK PLN CZK HUF RON ISK ILS SAR"
        ).split(" ")

    private val OTHERS = (
        "AFN ALL AMD AOA AWG AZN BAM BBD BDT BHD BIF BMD BND BOB BSD BTN BWP BYN BZD CDF CRC CUP " +
            "CVE DJF DOP DZD ERN ETB FJD FKP GEL GHS GIP GMD GNF GTQ GYD HNL HTG IQD IRR JMD JOD " +
            "KES KGS KHR KMF KWD KYD KZT LAK LBP LKR LRD LSL LYD MDL MGA MKD MMK MNT MOP MRU MUR " +
            "MVR MWK MZN NAD NGN NIO NPR OMR PAB PGK PKR PYG QAR RSD RUB RWF SBD SCR SDG SHP SLE " +
            "SOS SRD SSP STN SYP SZL TJS TMT TND TOP TTD TZS UAH UGX UYU UZS VES VUV WST XAF XCD " +
            "XOF XPF YER ZMW"
        ).split(" ")

    val ALL: List<String> = COMMON + OTHERS

    /** Those used in more places than the one in their code. */
    private val ALSO_IN = mapOf(
        "EUR" to "AD AT BE BG CY DE EE ES FI FR GR HR IE IT LT LU LV MC ME MT NL PT SI SK SM VA XK",
        "USD" to "EC SV PR",
        "GBP" to "IM JE GG",
        "CHF" to "LI",
        "XAF" to "CM CF CG GA GQ TD",
        "XOF" to "BF BJ CI GW ML NE SN TG",
        "XPF" to "NC PF WF",
        "XCD" to "AG DM GD KN LC VC",
    )

    /** Android says «Bat», «Yuan» and «Yen», which is not how they are looked for. */
    private val SPANISH = mapOf(
        "THB" to "Baht tailandés", "CNY" to "Yuan chino", "JPY" to "Yen japonés",
    )

    fun name(code: String, locale: Locale): String =
        SPANISH[code]?.takeIf { locale.language == "es" } ?: systemName(code, locale)

    private fun systemName(code: String, locale: Locale): String =
        runCatching { Currency.getInstance(code).getDisplayName(locale) }.getOrDefault(code)
            .replaceFirstChar { it.uppercase(locale) }

    /** Two for most, none for the yen, three for the Kuwaiti dinar. */
    fun decimals(code: String): Int =
        runCatching { Currency.getInstance(code).defaultFractionDigits }.getOrDefault(2).coerceAtLeast(0)

    /**
     * Finds by code, by name and by country, in the phone's language or in English and with or
     * without accents. The [recent] ones go first.
     */
    fun search(text: String, locale: Locale, recent: List<String> = emptyList()): List<String> {
        val ordered = (recent.filter { it in ALL } + ALL).distinct()
        val wanted = plain(text)
        if (wanted.isEmpty()) return ordered
        val (starts, rest) = ordered.filter { wanted in searchable(it, locale) }
            .partition { plain(it).startsWith(wanted) || plain(name(it, locale)).startsWith(wanted) }
        return starts + rest
    }

    /** The names of the countries are slow to get: once is enough. */
    private val searched = HashMap<String, String>()

    private fun searchable(code: String, locale: Locale): String =
        searched.getOrPut("$code$locale") { describe(code, locale) }

    private fun describe(code: String, locale: Locale): String {
        val countries = listOf(code.take(2)) + ALSO_IN[code].orEmpty().split(" ")
        val words = listOf(locale, Locale.ENGLISH).flatMap { language ->
            listOf(name(code, language)) + countries.filter { it.isNotEmpty() && !it.startsWith("X") || it == "XK" }
                .map { Locale("", it).getDisplayCountry(language) }
        }
        return plain((listOf(code) + words).joinToString("\n"))
    }

    private fun plain(text: String): String =
        Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
}
