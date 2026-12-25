package com.example.audeur

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.text.Spanned
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w390dp-h844dp-xhdpi")
class ScreenTest {
    private val app = RuntimeEnvironment.getApplication().apply { setTheme(R.style.App) }
    private val prefs = app.getSharedPreferences("t", Context.MODE_PRIVATE)
    private var bankDay = LocalDate.now()
    private var online = true
    private lateinit var view: View
    private lateinit var screen: ConverterScreen

    private fun table() = RateTable(
        mapOf("EUR" to "1", "AUD" to "1.6412", "THB" to "36.354", "JPY" to "173.06", "IDR" to "19696")
            .mapValues { RateTable.Quote(it.value.toBigDecimal(), bankDay) }
    )

    private fun open() {
        val rates = RateBook(
            prefs, fetch = { if (online) table() else throw IOException() },
            background = { it.run() }, main = { it.run() },
        )
        view = LayoutInflater.from(app).inflate(R.layout.main, FrameLayout(app), false)
        screen = ConverterScreen(view, prefs, rates)
        rates.refresh()
        layOut()
    }

    private fun layOut() = repeat(2) {
        val size = app.resources.displayMetrics
        view.measure(
            View.MeasureSpec.makeMeasureSpec(size.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(size.heightPixels, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, size.widthPixels, size.heightPixels)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun <T : View> find(id: Int): T = view.findViewById(id)
    private fun text(id: Int) = find<TextView>(id).text.toString()
    private fun tap(id: Int) = find<View>(id).performClick()
    private fun visible(id: Int) = find<View>(id).visibility == View.VISIBLE
    private fun key(c: Char) = find<ViewGroup>(R.id.keypad).findViewWithTag<View>(c)
    private fun type(keys: String) = keys.forEach { key(it).performClick() }
    private fun amounts() = "${text(R.id.topFigure)} ${text(R.id.bottomFigure)}"
    private fun marked(id: Int) = (find<TextView>(id).text as? Spanned)
        ?.getSpans(0, 1, android.text.style.BackgroundColorSpan::class.java).orEmpty().isNotEmpty()

    @Test fun `answers as you type`() {
        open()
        type("1234,5")
        assertEquals("1.234,5 752,19", amounts())
        assertEquals("1 AUD = 0,609 EUR", text(R.id.rateTxt))
        assertTrue(text(R.id.statusTxt).startsWith("Oficial, "))
        assertFalse(visible(R.id.notice))
        type("\b\b\b")
        assertEquals("123 74,95", amounts())
        key('\b').performLongClick()
        assertEquals("0 0,00", amounts())
    }

    @Test @Config(qualifiers = "en") fun `speaks English`() {
        open()
        type("1234.5")
        assertEquals("1,234.5 752.19", amounts())
    }

    @Test fun `opens with what there was, and the first key replaces it`() {
        open()
        type("100")
        assertFalse(marked(R.id.topFigure))
        open()
        assertEquals("100 60,93", amounts())
        assertTrue(marked(R.id.topFigure))
        type("2")
        assertEquals("2 1,22", amounts())
        screen.startOver()
        type(",5")
        assertEquals("0,5 0,30", amounts())
    }

    @Test fun `tapping it lets one go on instead`() {
        open()
        type("100")
        open()
        tap(R.id.topRow)
        type("5")
        assertEquals("1.005 612,36", amounts())
    }

    @Test fun `the other amount can be typed too`() {
        open()
        type("100000")
        tap(R.id.bottomRow)
        assertEquals("100.000 60.931,03", amounts()) // nothing moves by looking at it
        assertTrue(marked(R.id.bottomFigure))
        type("100")
        assertEquals("164,12 100", amounts())
        open()
        assertEquals("164,12 100", amounts())
        assertTrue(marked(R.id.bottomFigure))
    }

    @Test fun `swaps the currencies, and remembers them`() {
        open()
        type("100")
        tap(R.id.swapBtn)
        assertEquals("100 164,12", amounts())
        assertEquals("1 EUR = 1,641 AUD", text(R.id.rateTxt))
        open()
        assertEquals("EUR", text(R.id.topCode))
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
        assertEquals("100 2.215,09", amounts())
        choose(R.id.topCode, "yen")
        assertEquals("1 JPY = 0,210 THB", text(R.id.rateTxt))
        choose(R.id.bottomCode, "yen")
        assertEquals("THB JPY", text(R.id.topCode) + " " + text(R.id.bottomCode))
        assertEquals("100 476", amounts()) // yen have no cents
    }

    @Test fun `back leaves the list, then the rate, then the app`() {
        open()
        assertFalse(screen.back())
        tap(R.id.topCode)
        assertFalse(screen.press('1')) // it is for the search
        assertTrue(screen.back())
        assertTrue(visible(R.id.main))
        assertEquals("AUD", text(R.id.topCode))
        tap(R.id.rateBox)
        type("0")
        assertTrue(screen.back())
        assertFalse(visible(R.id.rateEditor))
        assertTrue(text(R.id.statusTxt).startsWith("Oficial"))
        assertFalse(screen.back())
    }

    private val clipboard get() = app.getSystemService(ClipboardManager::class.java)

    @Test fun `copies the plain number, and pastes a price`() {
        open()
        type("100000")
        tap(R.id.bottomCopy)
        assertEquals("60931,03", clipboard.primaryClip!!.getItemAt(0).text.toString())
        clipboard.setPrimaryClip(ClipData.newPlainText("", "A$ 1.234,56 "))
        screen.paste(Side.TOP)
        assertEquals("1.234,56 752,23", amounts())
        clipboard.setPrimaryClip(ClipData.newPlainText("", "hola"))
        screen.paste(Side.BOTTOM)
        assertEquals("1.234,56 752,23", amounts())
    }

    @Test fun `without a rate it says so and offers to try again`() {
        online = false
        open()
        type("100")
        assertEquals("100 —", amounts())
        assertFalse(visible(R.id.bottomCopy))
        assertEquals("Reintentar", text(R.id.noticeBtn))
        online = true
        tap(R.id.noticeBtn)
        assertEquals("100 60,93", amounts())
        assertFalse(visible(R.id.notice))
    }

    @Test fun `an old rate is still used, with a warning`() {
        bankDay = LocalDate.now().minusDays(20)
        open()
        online = false
        prefs.edit().remove("table_checked").apply()
        open()
        type("100")
        assertEquals("100 60,93", amounts())
        assertTrue(text(R.id.statusTxt).startsWith("Cambio antiguo"))
        assertEquals("Reintentar", text(R.id.noticeBtn))
    }

    @Test fun `takes your own rate and gives it back`() {
        open()
        type("100")
        tap(R.id.rateBox)
        assertEquals("0,60931", text(R.id.rateEdit))
        type("0,6")
        tap(R.id.rateDone)
        assertEquals("100 60,00", amounts())
        assertTrue(text(R.id.statusTxt).startsWith("Puesto a mano"))
        tap(R.id.rateBox)
        tap(R.id.noticeBtn)
        assertEquals("100 60,93", amounts())
        assertFalse(visible(R.id.rateEditor))
    }

    @Test fun `looking at the rate does not make it yours`() {
        open()
        tap(R.id.rateBox)
        tap(R.id.rateDone)
        assertTrue(text(R.id.statusTxt).startsWith("Oficial"))
    }

    @Test fun `a rate of zero is not accepted`() {
        open()
        tap(R.id.rateBox)
        type("0")
        tap(R.id.rateDone)
        assertTrue(visible(R.id.rateEditor))
        assertEquals("Escribe un número mayor que cero.", text(R.id.noticeTxt))
        type("\b2")
        tap(R.id.rateDone)
        assertFalse(visible(R.id.rateEditor))
    }

    @Test fun `offers the widget, unless there is something more important`() {
        open()
        var asked = 0
        screen.offerWidget = { asked++ }
        assertEquals("Añadir widget", text(R.id.noticeBtn))
        tap(R.id.noticeBtn)
        assertEquals(1, asked)
        prefs.edit().clear().apply()
        online = false
        open()
        screen.offerWidget = { asked++ }
        assertEquals("Reintentar", text(R.id.noticeBtn))
    }

    /** Everything tapped is at least 44 dp, and no figure is cut, down to 320 dp. */
    private fun fits() {
        PairMemory(prefs).save("EUR", "IDR")
        open()
        type("123456789012,12")
        screen.offerWidget = {}
        layOut()
        val dp = app.resources.displayMetrics.density
        val tapped = listOf(R.id.swapBtn, R.id.topRow, R.id.bottomRow, R.id.topCopy, R.id.bottomCopy,
            R.id.topCode, R.id.bottomCode, R.id.rateBox, R.id.noticeBtn).map { find<View>(it) } +
            "0123456789,\b".map(::key)
        for (v in tapped) {
            assertTrue("$v ${v.width / dp}x${v.height / dp}", v.width >= 44 * dp && v.height >= 44 * dp)
        }
        for (id in listOf(R.id.topFigure, R.id.bottomFigure, R.id.rateTxt, R.id.statusTxt, R.id.topCode)) {
            val v = find<TextView>(id)
            val name = app.resources.getResourceEntryName(id)
            assertEquals(name, 1, v.lineCount)
            assertEquals(name, 0, v.layout.getEllipsisCount(0))
            assertTrue(name, v.paint.measureText(v.text.toString()) <= v.width - v.compoundPaddingLeft - v.compoundPaddingRight + 1)
            assertTrue(name, v.layout.height <= v.height)
        }
        for (v in listOf(find(R.id.keypad), find<View>(R.id.bottomRow))) assertTrue(v.bottom <= (v.parent as View).height)
    }

    @Test fun `fits at 390`() = fits()
    @Test @Config(qualifiers = "es-w320dp-h480dp-xhdpi") fun `fits at 320`() = fits()
    @Test @Config(qualifiers = "es-w568dp-h296dp-land-xhdpi") fun `fits on its side`() = fits()
    @Test @Config(fontScale = 2f) fun `fits with the text twice as big`() = fits()

    // ---------- pictures: ./gradlew testDebugUnitTest -Pshots=<folder> ----------

    private fun shoot(name: String) {
        layOut()
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        Canvas(picture).apply { drawColor(app.getColor(R.color.surface)); view.draw(this) }
        save(picture, name)
    }

    private fun save(picture: Bitmap, name: String) {
        val folder = System.getProperty("shots").orEmpty()
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun gallery(size: String) {
        assumeTrue(System.getProperty("shots").orEmpty().isNotEmpty())
        val night = if (app.resources.configuration.isNightModeActive) "dark" else "light"
        fun shot(state: String) = shoot("$size-$night-$state")
        open(); type("100"); open(); screen.offerWidget = {}; shot("1-opened")
        type("1234,5"); screen.offerWidget = null; shot("2-typed")
        tap(R.id.rateBox); type("0,6"); tap(R.id.rateDone); tap(R.id.rateBox); shot("3-own-rate")
        PairMemory(prefs).save("EUR", "IDR"); open(); type("123456789012"); shot("4-huge")
        PairMemory(prefs).save("THB", "JPY"); open(); tap(R.id.topCode); shot("5-list")
        prefs.edit().clear().apply(); online = false
        open(); type("100"); shot("6-no-rate")
    }

    @Test fun `pictures 390 light`() = gallery("390")
    @Test @Config(qualifiers = "es-w320dp-h568dp-night-xhdpi") fun `pictures 320 dark`() = gallery("320")
    @Test @Config(qualifiers = "es-w844dp-h390dp-land-xhdpi") fun `pictures on its side`() = gallery("844x390")
    @Test @Config(fontScale = 2f) fun `pictures big text`() = gallery("390-big")
    @Test @Config(qualifiers = "es-sw800dp-w800dp-h1200dp-mdpi") fun `pictures tablet`() = gallery("tablet")

    @Test fun `picture of the icon`() {
        assumeTrue(System.getProperty("shots").orEmpty().isNotEmpty())
        val picture = Bitmap.createBitmap(640, 432, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture).apply { drawColor(Color.rgb(205, 207, 212)) }
        val icon = app.getDrawable(R.drawable.ic_launcher_foreground)!!
        for ((size, x) in listOf(432 to 0, 108 to 460)) {
            canvas.save()
            canvas.translate(x.toFloat(), 0f)
            canvas.clipPath(android.graphics.Path().apply { addCircle(size / 2f, size / 2f, size / 3f, android.graphics.Path.Direction.CW) })
            canvas.drawColor(app.getColor(R.color.icon))
            icon.setBounds(0, 0, size, size)
            icon.draw(canvas)
            canvas.restore()
        }
        save(picture, "icon")
    }
}
