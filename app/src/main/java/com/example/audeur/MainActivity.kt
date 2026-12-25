package com.example.audeur

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.KeyEvent

class MainActivity : Activity() {

    private lateinit var screen: ConverterScreen
    private lateinit var rates: RateBook

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        val prefs = RateBook.prefs(this)
        rates = RateBook(prefs)
        screen = ConverterScreen(findViewById(R.id.screen), prefs, rates)
        if (savedInstanceState == null) prefs.edit().putInt(OPENED, prefs.getInt(OPENED, 0) + 1).apply()
    }

    override fun onStart() {
        super.onStart()
        screen.startOver()
        // After the first frame: what was there is enough to start typing.
        window.decorView.post {
            screen.offerWidget = if (shouldOfferWidget()) { { addWidget() } } else null
            rates.refresh()
        }
    }

    /** The widget is drawn on the way out, with the last pair and rates, and not at every change. */
    override fun onStop() {
        super.onStop()
        ConverterWidget.draw(this)
    }

    @Deprecated("The new way needs one more class and does the same here")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (!screen.back()) super.onBackPressed()
    }

    /** A real keyboard works too. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val key = if (keyCode == KeyEvent.KEYCODE_DEL) ConverterScreen.DELETE else event.unicodeChar.toChar()
        return screen.press(key) || super.onKeyDown(keyCode, event)
    }

    /** During the first few times, and only while there is none. */
    private fun shouldOfferWidget() =
        RateBook.prefs(this).getInt(OPENED, 0) <= TIMES_OFFERED && !ConverterWidget.isPlaced(this) &&
            getSystemService(AppWidgetManager::class.java).isRequestPinAppWidgetSupported

    private fun addWidget() {
        getSystemService(AppWidgetManager::class.java)
            .requestPinAppWidget(ComponentName(this, ConverterWidget::class.java), null, null)
    }

    private companion object {
        const val OPENED = "times_opened"
        const val TIMES_OFFERED = 5
    }
}
