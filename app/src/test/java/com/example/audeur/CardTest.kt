package com.example.audeur

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w390dp-h844dp-xhdpi")
class CardTest {
    private val app = RuntimeEnvironment.getApplication().apply { setTheme(R.style.App) }
    private val prefs = app.getSharedPreferences("t", Context.MODE_PRIVATE)
    private var bankDay = LocalDate.now()
    private var online = true
    private var closed = 0
    private var pairChanges = 0
    private lateinit var frame: CardFrame
    private lateinit var card: ConverterCard

    private fun table() = RateTable(
        mapOf("EUR" to "1", "AUD" to "1.6412", "THB" to "36.354", "JPY" to "173.06", "IDR" to "19696")
            .mapValues { RateTable.Quote(it.value.toBigDecimal(), bankDay) }
    )

    private fun open(refresh: Boolean = true) {
        val rates = RateBook(
            prefs,
            fetch = { if (online) table() else throw IOException() },
            background = Executor { it.run() }, main = Executor { it.run() },
        )
        frame = CardFrame(app).apply { setPadding(24, 12, 24, 24) }
        card = ConverterCard(app, prefs, rates, frame, onPairChange = { pairChanges++ }) { closed++ }
        frame.addView(card.view)
        frame.onSwipedAway = { closed++ }
        if (refresh) rates.refresh()
        layOut()
    }

    private fun layOut() {
        val width = minOf(app.resources.displayMetrics.widthPixels, 1040)
        repeat(2) {
            frame.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            frame.layout(0, 0, width, frame.measuredHeight)
            shadowOf(Looper.getMainLooper()).idle()
            // What Android does before drawing: fields scroll their text into place.
            for (id in listOf(R.id.topField, R.id.bottomField, R.id.rateEdit)) find<View>(id).viewTreeObserver.dispatchOnPreDraw()
        }
    }

    private fun <T : View> find(id: Int): T = frame.findViewById(id)
    private fun text(id: Int) = find<TextView>(id).text.toString()
    private fun type(text: String, id: Int = R.id.topField) = find<EditText>(id).run { setText(""); append(text) }
    private fun tap(id: Int) = find<View>(id).performClick()
    private fun visible(id: Int) = find<View>(id).visibility == View.VISIBLE
    private fun done(id: Int) = find<EditText>(id).onEditorAction(EditorInfo.IME_ACTION_DONE)

    @Test fun `answers as you type`() {
        open()
        type("1234.5")
        assertEquals("1234,5", text(R.id.topField))
        assertEquals("752,19", text(R.id.bottomField))
        assertEquals("1 AUD = 0,609 EUR", text(R.id.rateTxt))
        assertTrue(text(R.id.statusTxt).startsWith("Oficial, "))
        assertFalse(visible(R.id.notice))
    }

    @Test @Config(qualifiers = "en") fun `speaks English`() {
        open()
        type("1234.5")
        assertEquals("752.19", text(R.id.bottomField))
        assertTrue(text(R.id.statusTxt).startsWith("Official, "))
    }

    @Test fun `the other amount can be typed too`() {
        open()
        type("100000")
        assertEquals("60.931,03", text(R.id.bottomField))
        find<View>(R.id.bottomField).requestFocus()
        assertEquals("60931,03", text(R.id.bottomField)) // ready to be edited
        assertEquals("100000", text(R.id.topField))
        type("100", R.id.bottomField)
        assertEquals("164,12", text(R.id.topField))
        open()
        assertEquals("164,12 100", text(R.id.topField) + " " + text(R.id.bottomField))
    }

    @Test fun `opens ready to type over what was there`() {
        open()
        type("100")
        card.focusAmount()
        val field = find<EditText>(R.id.topField)
        assertTrue(field.isFocused)
        assertEquals(0 to 3, field.selectionStart to field.selectionEnd)
        tap(R.id.rateBox)
        assertTrue(find<View>(R.id.rateEdit).isFocused)
    }

    @Test fun `swaps the currencies, and remembers them`() {
        open()
        type("100")
        tap(R.id.swapBtn)
        assertEquals("100", text(R.id.topField))
        assertEquals("164,12", text(R.id.bottomField))
        assertEquals("1 EUR = 1,641 AUD", text(R.id.rateTxt))
        open()
        assertEquals("EUR", text(R.id.topCode))
        assertEquals(1, pairChanges)
    }

    private fun choose(button: Int, search: String) {
        tap(button)
        assertFalse(visible(R.id.main))
        find<EditText>(R.id.search).setText(search)
        val list = find<ListView>(R.id.currencies)
        list.performItemClick(list, 0, 0)
        assertTrue(visible(R.id.main))
    }

    @Test fun `any currency can be chosen on either side`() {
        open()
        type("100")
        choose(R.id.bottomCode, "tailandia")
        assertEquals("2.215,09", text(R.id.bottomField))
        choose(R.id.topCode, "yen")
        assertEquals("1 JPY = 0,210 THB", text(R.id.rateTxt))
        choose(R.id.bottomCode, "yen")
        assertEquals("THB JPY", text(R.id.topCode) + " " + text(R.id.bottomCode))
        assertEquals("476", text(R.id.bottomField)) // yen have no cents
    }

    @Test fun `back leaves the list without choosing`() {
        open()
        tap(R.id.topCode)
        assertTrue(card.back())
        assertTrue(visible(R.id.main))
        assertEquals("AUD", text(R.id.topCode))
        assertFalse(card.back()) // and the next one closes
    }

    @Test fun `copies the plain number`() {
        open()
        type("100000")
        tap(R.id.bottomAction)
        val clip = app.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("60931,03", clip.getItemAt(0).text.toString())
    }

    @Test fun `without a rate it says so and offers to try again`() {
        online = false
        open()
        type("100")
        assertEquals("—", text(R.id.bottomField))
        assertEquals("Reintentar", text(R.id.noticeBtn))
        online = true
        tap(R.id.noticeBtn)
        assertEquals("60,93", text(R.id.bottomField))
        assertFalse(visible(R.id.notice))
    }

    @Test fun `an old rate is still used, with a warning`() {
        bankDay = LocalDate.now().minusDays(20)
        open()
        online = false
        prefs.edit().remove("table_checked").apply()
        open()
        type("100")
        assertEquals("60,93", text(R.id.bottomField))
        assertTrue(text(R.id.statusTxt).startsWith("Cambio antiguo"))
        assertEquals("Reintentar", text(R.id.noticeBtn))
    }

    @Test fun `takes your own rate and gives it back`() {
        open()
        type("100")
        tap(R.id.rateBox)
        assertEquals("0,60931", text(R.id.rateEdit))
        type("0.6", R.id.rateEdit)
        done(R.id.rateEdit)
        assertEquals("60,00", text(R.id.bottomField))
        assertTrue(text(R.id.statusTxt).startsWith("Puesto a mano"))
        tap(R.id.rateBox)
        tap(R.id.noticeBtn)
        assertEquals("60,93", text(R.id.bottomField))
    }

    @Test fun `looking at the rate does not make it yours`() {
        open()
        tap(R.id.rateBox)
        done(R.id.rateEdit)
        assertTrue(text(R.id.statusTxt).startsWith("Oficial"))
    }

    @Test fun `a rate of zero is not accepted`() {
        open()
        tap(R.id.rateBox)
        type("0", R.id.rateEdit)
        done(R.id.rateEdit)
        assertTrue(visible(R.id.rateEditor))
        assertEquals("Escribe un número mayor que cero.", text(R.id.noticeTxt))
        type("2", R.id.rateEdit)
        done(R.id.rateEdit)
        assertFalse(visible(R.id.rateEditor))
    }

    @Test fun `back closes at the first go, before the keyboard takes it`() {
        open()
        card.keyboardUp = true
        var backs = 0
        frame.onBack = { backs++ }
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            assertTrue(frame.dispatchKeyEventPreIme(KeyEvent(action, KeyEvent.KEYCODE_BACK)))
        }
        assertEquals(1, backs)
        assertFalse(card.back())
        assertFalse(frame.dispatchKeyEventPreIme(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_1)))
    }

    @Test fun `back closes while the rate is being edited too`() {
        open()
        tap(R.id.rateBox)
        type("0", R.id.rateEdit)
        assertFalse(card.back())
        card.hideKeyboard() // what closing does
        assertTrue(text(R.id.statusTxt).startsWith("Oficial"))
    }

    private fun drag(dx: Float, dy: Float) {
        val y = 40f
        fun send(action: Int, t: Long, x: Float, yy: Float) =
            frame.dispatchTouchEvent(MotionEvent.obtain(0, t, action, x, yy, 0))
        send(MotionEvent.ACTION_DOWN, 0, 200f, y)
        for (i in 1..10) send(MotionEvent.ACTION_MOVE, i * 100L, 200f + dx * i / 10, y + dy * i / 10)
        send(MotionEvent.ACTION_UP, 1100, 200f + dx, y + dy)
    }

    @Test fun `only a clear sideways swipe closes it`() {
        open()
        drag(0f, 400f)
        drag(60f, 0f)
        assertEquals(0, closed)
        assertFalse(visible(R.id.rateEditor))
        drag(400f, 10f)
        assertEquals(1, closed)
    }

    /** Everything tapped is at least 44 dp, and no figure is cut, down to 320 dp. */
    private fun fits() {
        PairMemory(prefs).save("EUR", "IDR")
        open()
        type("123456789,12")
        card.keyboardUp = true
        layOut()
        val dp = app.resources.displayMetrics.density
        for (id in listOf(R.id.closeBtn, R.id.swapBtn, R.id.topAction, R.id.bottomAction, R.id.rateBox,
            R.id.topCode, R.id.bottomCode, R.id.topField, R.id.bottomField)) {
            val v = find<View>(id)
            assertTrue("${app.resources.getResourceEntryName(id)} ${v.width / dp}x${v.height / dp}",
                v.width >= 44 * dp && v.height >= 44 * dp)
        }
        for (id in listOf(R.id.topField, R.id.bottomField, R.id.rateTxt, R.id.statusTxt, R.id.topCode)) {
            val v = find<TextView>(id)
            val room = v.width - v.compoundPaddingLeft - v.compoundPaddingRight
            val name = app.resources.getResourceEntryName(id)
            assertEquals(name, 1, v.lineCount)
            assertEquals(name, 0, v.scrollY)
            assertTrue(name, v.layout.getLineLeft(0) - v.scrollX >= 0)
            assertTrue(name, v.layout.getLineRight(0) - v.scrollX <= room + 1)
        }
    }

    @Test fun `fits at 390`() = fits()
    @Test @Config(qualifiers = "es-w320dp-h568dp-xhdpi") fun `fits at 320`() = fits()
    @Test @Config(qualifiers = "es-w640dp-h360dp-land-xhdpi") fun `fits on its side`() = fits()

    @Test @Config(fontScale = 2f) fun `fits with the text twice as big`() = fits()

    // ---------- pictures: ./gradlew testDebugUnitTest -Pshots=<folder> ----------

    private fun shoot(name: String) {
        val folder = System.getProperty("shots").orEmpty()
        assumeTrue(folder.isNotEmpty())
        layOut()
        val margin = 20
        val picture = Bitmap.createBitmap(frame.width, frame.height + margin, Bitmap.Config.ARGB_8888)
        val night = app.resources.configuration.isNightModeActive
        Canvas(picture).apply {
            drawColor(if (night) Color.rgb(60, 60, 64) else Color.rgb(205, 207, 212))
            translate(0f, margin / 2f)
            frame.draw(this)
        }
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun gallery(size: String) {
        assumeTrue(System.getProperty("shots").orEmpty().isNotEmpty())
        val night = if (app.resources.configuration.isNightModeActive) "dark" else "light"
        fun shot(state: String) = shoot("$size-$night-$state")
        open(); type("100"); shot("1-usual")
        type("123456789,12"); card.keyboardUp = true; shot("2-long")
        tap(R.id.rateBox); type("0,6", R.id.rateEdit); done(R.id.rateEdit); tap(R.id.rateBox); shot("3-own-rate")
        PairMemory(prefs).save("EUR", "IDR"); open(); type("1234567"); card.keyboardUp = true; shot("6-huge")
        PairMemory(prefs).save("THB", "JPY"); open(); tap(R.id.topCode); shot("7-list")
        find<EditText>(R.id.search).setText("dolar"); shot("8-search")
        prefs.edit().clear().apply(); online = false
        open(); type("100"); shot("4-no-rate")
        online = true; bankDay = LocalDate.now().minusDays(20); open()
        online = false; prefs.edit().remove("table_checked").apply(); open(); type("100"); shot("5-old")
    }

    @Test fun `pictures 390 light`() = gallery("390")
    @Test @Config(qualifiers = "+night") fun `pictures 390 dark`() = gallery("390")
    @Test @Config(qualifiers = "es-w320dp-h568dp-xhdpi") fun `pictures 320 light`() = gallery("320")
    @Test @Config(qualifiers = "es-w320dp-h568dp-night-xhdpi") fun `pictures 320 dark`() = gallery("320")
    @Test @Config(qualifiers = "es-w844dp-h390dp-land-xhdpi") fun `pictures on its side`() = gallery("844x390")
    @Test @Config(qualifiers = "es-w390dp-h844dp-xhdpi", fontScale = 2f) fun `pictures big text`() = gallery("390-big")
}
