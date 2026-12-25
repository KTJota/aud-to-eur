package com.example.audeur

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.math.BigDecimal
import java.util.Locale

/** The home screen widget: what the pair on the card is worth. Tapping it opens the card. */
class ConverterWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        draw(context)
        // Android calls every few hours. The broadcast stays alive until the rate arrives.
        val pending = goAsync()
        RateBook(RateBook.prefs(context)).refresh {
            draw(context)
            pending?.finish()
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: Bundle
    ) = draw(context)

    companion object {
        private val AMOUNTS = listOf(10, 50, 100)
        private val LINES = listOf(R.id.line1, R.id.line2, R.id.line3)
        private const val TALL_DP = 130

        private fun widgets(context: Context) = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, ConverterWidget::class.java))

        fun isPlaced(context: Context) = widgets(context).isNotEmpty()

        /** Again with the pair and the rates there are now. */
        fun draw(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            for (id in widgets(context)) {
                val height = manager.getAppWidgetOptions(id)
                    .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                manager.updateAppWidget(id, views(context, tall = height >= TALL_DP))
            }
        }

        /** With room to spare, [tall] adds a few round amounts. */
        fun views(
            context: Context,
            tall: Boolean,
            rates: RateBook = RateBook(RateBook.prefs(context)),
        ): RemoteViews {
            val style = NumberStyle(context.getString(R.string.decimal_separator).first())
            val locale = Locale.forLanguageTag(context.getString(R.string.language))
            val pair = PairMemory(RateBook.prefs(context))
            val rate = rates.rate(pair.top, pair.bottom)
            val status = rates.status(pair.top, pair.bottom)
            val decimals = Currencies.decimals(pair.bottom)

            return RemoteViews(context.packageName, R.layout.widget).apply {
                setTextViewText(R.id.widgetFrom, "1 ${pair.top} =")
                setTextViewText(
                    R.id.widgetRate,
                    rate?.let { "${style.rate(it.value)} ${pair.bottom}" }
                        ?: context.getString(R.string.unknown),
                )
                setTextViewText(
                    R.id.widgetStatus,
                    when (status) {
                        is RateStatus.Missing -> context.getString(R.string.widget_missing)
                        is RateStatus.Own -> context.getString(R.string.status_own, shortDay(status.date, locale))
                        is RateStatus.Official -> context.getString(
                            if (status.old) R.string.status_old else R.string.status_official,
                            shortDay(status.date, locale),
                        )
                    },
                )
                setViewVisibility(
                    R.id.widgetLines, if (tall && rate != null) View.VISIBLE else View.GONE
                )
                if (rate != null) LINES.zip(AMOUNTS).forEach { (line, amount) ->
                    val worth = style.money(rate.convert(BigDecimal(amount)), decimals)
                    setTextViewText(line, "$amount ${pair.top} = $worth ${pair.bottom}")
                }
                setOnClickPendingIntent(
                    R.id.widget,
                    PendingIntent.getActivity(
                        context, 1, StartActivity.toOpen(context),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }
    }
}
