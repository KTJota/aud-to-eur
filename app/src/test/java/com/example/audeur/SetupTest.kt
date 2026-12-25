package com.example.audeur

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w390dp-h844dp-xhdpi")
class SetupTest {
    private val app = shadowOf(RuntimeEnvironment.getApplication())
    private fun launch(action: String? = null) =
        Robolectric.buildActivity(StartActivity::class.java, Intent(action)).setup().get()
    private fun setup() = Robolectric.buildActivity(SetupActivity::class.java).setup().get()
    private fun SetupActivity.seen(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    @Test fun `the first time it explains instead of crashing`() {
        ShadowSettings.setCanDrawOverlays(false)
        assertTrue(launch().isFinishing)
        assertEquals(SetupActivity::class.java.name, app.nextStartedActivity.component?.className)
        assertNull(app.nextStartedService)
    }

    @Test fun `with the permission it opens the card at once`() {
        ShadowSettings.setCanDrawOverlays(true)
        val start = launch()
        start.findViewById<View>(android.R.id.content).viewTreeObserver.dispatchOnDraw()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(start.isFinishing)
        assertEquals(ConverterService::class.java.name, app.nextStartedService.component?.className)
        assertNull(app.nextStartedActivity)
    }

    @Test fun `from its icon it offers the widget once`() {
        ShadowSettings.setCanDrawOverlays(true)
        launch(Intent.ACTION_MAIN)
        assertEquals(SetupActivity::class.java.name, app.nextStartedActivity.component?.className)
        Robolectric.buildActivity(SetupActivity::class.java).setup().pause()
        launch(Intent.ACTION_MAIN)
        assertNull(app.nextStartedActivity)
    }

    @Test fun `the widget says what the pair is worth`() {
        val prefs = RateBook.prefs(RuntimeEnvironment.getApplication())
        PairMemory(prefs).save("THB", "JPY")
        val day = LocalDate.now()
        val book = RateBook(
            prefs,
            fetch = { RateTable(mapOf("THB" to "36.354", "JPY" to "173.06").mapValues { RateTable.Quote(it.value.toBigDecimal(), day) }) },
            background = { it.run() }, main = { it.run() },
        )
        fun widget(tall: Boolean) = ConverterWidget.views(RuntimeEnvironment.getApplication(), tall, book)
            .apply(RuntimeEnvironment.getApplication(), FrameLayout(RuntimeEnvironment.getApplication()))
        fun View.says(id: Int) = findViewById<TextView>(id).text.toString()
        assertEquals("—", widget(tall = true).says(R.id.widgetRate))
        book.refresh()
        val small = widget(tall = false)
        assertEquals("1 THB = 4,760 JPY", small.says(R.id.widgetFrom) + " " + small.says(R.id.widgetRate))
        assertEquals(View.GONE, small.findViewById<View>(R.id.widgetLines).visibility)
        val tall = widget(tall = true)
        assertEquals("100 THB = 476 JPY", tall.says(R.id.line3))
        for ((view, name, h) in listOf(Triple(small, "widget-small", 160), Triple(tall, "widget-tall", 320))) {
            view.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 320, h)
            save(view, name)
        }
    }

    @Test fun `asks for the permission, then offers to open`() {
        ShadowSettings.setCanDrawOverlays(false)
        val screen = setup()
        assertTrue(screen.seen(R.id.overlayBtn) && !screen.seen(R.id.openBtn))
        screen.findViewById<View>(R.id.overlayBtn).performClick()
        val asked: Intent = app.nextStartedActivity
        assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, asked.action)
        shoot(screen, "setup-1")
        ShadowSettings.setCanDrawOverlays(true)
        val allowed = setup()
        assertTrue(!allowed.seen(R.id.overlayBtn) && allowed.seen(R.id.openBtn))
        shoot(allowed, "setup-2")
    }

    @Test @Config(qualifiers = "+w320dp-h568dp-night") fun `pictures at 320 in the dark`() {
        assumeTrue(System.getProperty("shots").orEmpty().isNotEmpty())
        ShadowSettings.setCanDrawOverlays(false)
        shoot(setup(), "setup-3")
    }

    private fun shoot(screen: SetupActivity, name: String) = save(screen.window.decorView, name)

    private fun save(view: View, name: String) {
        val folder = System.getProperty("shots").orEmpty()
        if (folder.isEmpty()) return
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
