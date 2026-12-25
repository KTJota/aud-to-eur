package com.example.audeur

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.provider.Settings
import android.view.View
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w390dp-h844dp-xhdpi")
class SetupTest {
    private val app = shadowOf(RuntimeEnvironment.getApplication())
    private fun launch() = Robolectric.buildActivity(StartActivity::class.java).setup().get()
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

    private fun shoot(screen: SetupActivity, name: String) {
        val folder = System.getProperty("shots").orEmpty()
        if (folder.isEmpty()) return
        val view = screen.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
