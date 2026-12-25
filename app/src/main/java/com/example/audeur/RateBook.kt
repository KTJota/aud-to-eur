package com.example.audeur

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.concurrent.Executor

/** The central banks' reference rates, through Frankfurter: free and without a key. */
object OfficialRates {
    private const val ADDRESS = "https://api.frankfurter.dev/v2/rates?base=EUR"
    private const val TIMEOUT_MS = 6000

    fun fetch(): RateTable {
        val connection = URL(ADDRESS).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            return parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    /** Keeps the currencies the app knows; the answer also has gold and cryptocurrencies. */
    fun parse(json: String): RateTable {
        val rows = JSONArray(json)
        val quotes = HashMap<String, RateTable.Quote>()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val code = row.getString("quote")
            if (row.getString("base") != "EUR" || code !in Currencies.ALL) continue
            val value = row.get("rate").toString().toBigDecimalOrNull() ?: continue
            if (value.signum() <= 0) continue
            quotes[code] = RateTable.Quote(value, LocalDate.parse(row.getString("date")))
        }
        require(quotes.isNotEmpty()) { "no rates in the answer" }
        quotes.getOrPut("EUR") { RateTable.Quote(1.toBigDecimal(), quotes.values.maxOf { it.date }) }
        return RateTable(quotes)
    }
}

/** Remembers the official rates and the person's own, and renews the first. */
class RateBook(
    private val prefs: SharedPreferences,
    private val fetch: () -> RateTable = OfficialRates::fetch,
    private val background: Executor = Executor { Thread(it).start() },
    private val main: Executor = Handler(Looper.getMainLooper()).let { h -> Executor { h.post(it) } },
    private val now: () -> Long = System::currentTimeMillis,
    private val today: () -> LocalDate = LocalDate::now,
) {
    var onChange: () -> Unit = {}

    private var table: RateTable? = readTable()
    private var loading = false
    private var failed = false

    fun rate(from: String, to: String): Rate? =
        (own(from, to) ?: table?.between(from, to))?.rate

    fun status(from: String, to: String): RateStatus =
        RateStatus.of(own(from, to), table?.between(from, to), loading, failed, today())

    /** Asks for the rates, unless they were asked for a moment ago. [done] is always called. */
    fun refresh(force: Boolean = false, done: () -> Unit = {}) {
        if (loading) return done()
        val sinceLast = now() - prefs.getLong(CHECKED, 0)
        if (!force && table != null && sinceLast in 0 until RECENT_MS) return done()
        loading = true
        onChange()
        background.execute {
            val answer = runCatching(fetch)
            main.execute {
                loading = false
                failed = answer.isFailure
                answer.onSuccess { newer ->
                    val renewed = table?.renewedWith(newer) ?: newer
                    table = renewed
                    prefs.edit().putString(TABLE, write(renewed)).putLong(CHECKED, now()).apply()
                }
                onChange()
                done()
            }
        }
    }

    /** One's own rate is for that pair, in both directions, and leaves the others alone. */
    fun useOwn(rate: Rate) {
        prefs.edit()
            .remove(ownKey(rate.to, rate.from))
            .putString(ownKey(rate.from, rate.to), "${rate.value.toPlainString()}|${today()}")
            .apply()
        onChange()
    }

    fun useOfficial(from: String, to: String) {
        prefs.edit().remove(ownKey(from, to)).remove(ownKey(to, from)).apply()
        onChange()
        refresh()
    }

    private fun own(from: String, to: String): DatedRate? =
        readOwn(from, to) ?: readOwn(to, from)?.let { DatedRate(it.rate.reversed(), it.date) }

    private fun readOwn(from: String, to: String): DatedRate? = runCatching {
        val (value, date) = prefs.getString(ownKey(from, to), null)!!.split("|")
        DatedRate(Rate(from, to, value.toBigDecimal(), 1.toBigDecimal()), LocalDate.parse(date))
    }.getOrNull()

    private fun ownKey(from: String, to: String) = "own_${from}_$to"

    // «AUD|1.6435|2026-12-25», one per line
    private fun write(table: RateTable) = table.perEuro.entries
        .joinToString("\n") { (code, it) -> "$code|${it.value.toPlainString()}|${it.date}" }

    private fun readTable(): RateTable? = runCatching {
        RateTable(
            prefs.getString(TABLE, null)!!.lines().associate { line ->
                val (code, value, date) = line.split("|")
                require(value.toBigDecimal().signum() > 0)
                code to RateTable.Quote(value.toBigDecimal(), LocalDate.parse(date))
            }
        )
    }.getOrNull()

    companion object {
        private const val RECENT_MS = 15 * 60 * 1000L
        private const val TABLE = "table"
        private const val CHECKED = "table_checked"

        fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences("p", Context.MODE_PRIVATE)
    }
}
