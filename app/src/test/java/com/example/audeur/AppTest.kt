package com.example.audeur

import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es-w390dp-h844dp-xhdpi")
class AppTest {
    private val app = RuntimeEnvironment.getApplication()
    private val prefs = RateBook.prefs(app)

    /** With rates just fetched, so that it does not go looking for them. */
    private fun book(): RateBook {
        val day = LocalDate.now()
        return RateBook(
            prefs,
            fetch = {
                RateTable(mapOf("EUR" to "1", "AUD" to "1.6412", "THB" to "36.354", "JPY" to "173.06")
                    .mapValues { RateTable.Quote(it.value.toBigDecimal(), day) })
            },
            background = { it.run() }, main = { it.run() },
        )
    }

    @Test fun `asks for nothing but the internet`() {
        @Suppress("DEPRECATION")
        val asked = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        assertEquals(listOf("android.permission.INTERNET"), asked.requestedPermissions?.toList())
    }

    @Test fun `opens ready, takes a real keyboard and leaves with back`() {
        book().refresh()
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        for (code in listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_DEL)) {
            screen.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        }
        assertEquals("10", screen.findViewById<TextView>(R.id.topFigure).text.toString())
        assertEquals("6,09", screen.findViewById<TextView>(R.id.bottomFigure).text.toString())
        @Suppress("DEPRECATION") screen.onBackPressed()
        assertTrue(screen.isFinishing)
    }

    private fun widget(context: Context, tall: Boolean, book: RateBook) =
        ConverterWidget.views(context, tall, book).apply(context, FrameLayout(context))

    private fun View.says(id: Int) = findViewById<TextView>(id).text.toString()

    @Test fun `the widget says what the pair is worth, and opens the app`() {
        PairMemory(prefs).save("THB", "JPY")
        val book = book()
        assertEquals("—", widget(app, tall = true, book).says(R.id.widgetRate))
        book.refresh()
        val small = widget(app, tall = false, book)
        assertEquals("1 THB = 4,760 JPY", small.says(R.id.widgetFrom) + " " + small.says(R.id.widgetRate))
        assertEquals(View.GONE, small.findViewById<View>(R.id.widgetLines).visibility)
        val tall = widget(app, tall = true, book)
        assertEquals("100 THB = 476 JPY", tall.says(R.id.line3))
        tall.performClick()
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
    }
}
