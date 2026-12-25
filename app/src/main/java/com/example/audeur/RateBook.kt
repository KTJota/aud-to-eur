package com.example.audeur

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.concurrent.Executor

/** The European Central Bank's rate, through Frankfurter: free and without a key. */
object BankRates {
    private const val ADDRESS = "https://api.frankfurter.dev/v1/latest?base=EUR&symbols=AUD"
    private const val TIMEOUT_MS = 6000

    fun fetch(): DatedRate {
        val connection = URL(ADDRESS).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            return parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    /** Throws if the answer is not a rate with its date. */
    fun parse(json: String): DatedRate {
        val answer = JSONObject(json)
        val value = answer.getJSONObject("rates").get("AUD").toString().toBigDecimal()
        return DatedRate(Rate(value), LocalDate.parse(answer.getString("date")))
    }
}

/** Remembers the bank's rate and the person's own, and renews the first. */
class RateBook(
    private val prefs: SharedPreferences,
    private val fetch: () -> DatedRate = BankRates::fetch,
    private val background: Executor = Executor { Thread(it).start() },
    private val main: Executor = Handler(Looper.getMainLooper()).let { h -> Executor { h.post(it) } },
    private val now: () -> Long = System::currentTimeMillis,
    private val today: () -> LocalDate = LocalDate::now,
) {
    var onChange: () -> Unit = {}

    private var bank: DatedRate? = read("bank")
    private var manual: DatedRate? = read("manual")
    private var loading = false
    private var failed = false

    val rate: Rate? get() = (manual ?: bank)?.rate
    val status: RateStatus get() = RateStatus.of(manual, bank, loading, failed, today())

    /** Asks for the rate, unless it was asked a moment ago. */
    fun refresh(force: Boolean = false) {
        if (loading) return
        val sinceLast = now() - prefs.getLong("bank_checked", 0)
        if (!force && bank != null && sinceLast in 0 until RECENT_MS) return
        loading = true
        onChange()
        background.execute {
            val answer = runCatching(fetch)
            main.execute {
                loading = false
                failed = answer.isFailure
                answer.onSuccess {
                    bank = it
                    write("bank", it)
                    prefs.edit().putLong("bank_checked", now()).apply()
                }
                onChange()
            }
        }
    }

    fun useOwn(rate: Rate) {
        manual = DatedRate(rate, today()).also { write("manual", it) }
        onChange()
    }

    fun useBank() {
        manual = null
        prefs.edit().remove("manual").apply()
        refresh()
        onChange()
    }

    // «1.6412|eur|2026-12-24»
    private fun write(key: String, it: DatedRate) {
        val per = if (it.rate.perEuro) "eur" else "aud"
        prefs.edit().putString(key, "${it.rate.value.toPlainString()}|$per|${it.date}").apply()
    }

    private fun read(key: String): DatedRate? = runCatching {
        val (value, per, date) = prefs.getString(key, null)!!.split("|")
        DatedRate(Rate(value.toBigDecimal(), perEuro = per == "eur"), LocalDate.parse(date))
    }.getOrNull()

    companion object {
        private const val RECENT_MS = 15 * 60 * 1000L

        fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences("p", Context.MODE_PRIVATE)
    }
}
