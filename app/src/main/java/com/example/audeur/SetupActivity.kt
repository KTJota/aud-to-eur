package com.example.audeur

import android.app.Activity
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.TextView

/**
 * The first steps: the permission to float over other apps, and the ways
 * to have it at hand, the widget and the Quick Settings button.
 */
class SetupActivity : Activity() {

    companion object {
        private const val TILE = "tile_added"
        private const val SEEN = "setup_seen"

        private fun prefs(context: Context) = RateBook.prefs(context)

        fun wasSeen(context: Context) = prefs(context).getBoolean(SEEN, false)

        fun rememberTile(context: Context, added: Boolean) =
            prefs(context).edit().putBoolean(TILE, added).apply()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.setup)
        if (Build.VERSION.SDK_INT >= 30) {
            findViewById<View>(R.id.setup).setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsets.CONSUMED
            }
        }
        findViewById<View>(R.id.overlayBtn).setOnClickListener { askForOverlay() }
        findViewById<View>(R.id.widgetBtn).setOnClickListener { askForWidget() }
        findViewById<View>(R.id.tileBtn).setOnClickListener { askForTile() }
        findViewById<View>(R.id.openBtn).setOnClickListener {
            ConverterService.toggle(this, onlyOpen = true)
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onPause() {
        super.onPause()
        if (Settings.canDrawOverlays(this)) prefs(this).edit().putBoolean(SEEN, true).apply()
    }

    private fun render() {
        val allowed = Settings.canDrawOverlays(this)
        step(R.id.overlayHint, R.id.overlayBtn, done = allowed, canAsk = true,
            askHint = R.string.setup_overlay_hint, handHint = R.string.setup_overlay_hint)
        step(R.id.widgetHint, R.id.widgetBtn, done = ConverterWidget.isPlaced(this),
            canAsk = getSystemService(AppWidgetManager::class.java).isRequestPinAppWidgetSupported,
            askHint = R.string.setup_widget_hint_ask, handHint = R.string.setup_widget_hint)
        step(R.id.tileHint, R.id.tileBtn, done = prefs(this).getBoolean(TILE, false),
            canAsk = Build.VERSION.SDK_INT >= 33,
            askHint = R.string.setup_tile_hint_ask, handHint = R.string.setup_tile_hint)
        findViewById<View>(R.id.openBtn).visibility = if (allowed) View.VISIBLE else View.GONE
    }

    /** Either done, or a button that asks Android, or how to do it by hand. */
    private fun step(hint: Int, button: Int, done: Boolean, canAsk: Boolean, askHint: Int, handHint: Int) {
        findViewById<TextView>(hint).text = getString(
            if (done) R.string.setup_done else if (canAsk) askHint else handHint,
            getString(R.string.app_name),
        )
        findViewById<View>(button).visibility = if (!done && canAsk) View.VISIBLE else View.GONE
    }

    private fun askForWidget() {
        // The answer comes with onResume: that is when the home screen gives way again.
        getSystemService(AppWidgetManager::class.java)
            .requestPinAppWidget(ComponentName(this, ConverterWidget::class.java), null, null)
    }

    private fun askForOverlay() {
        try {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        } catch (_: ActivityNotFoundException) {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
    }

    private fun askForTile() {
        if (Build.VERSION.SDK_INT < 33) return
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, ConverterTile::class.java),
            getString(R.string.app_name),
            Icon.createWithResource(this, R.drawable.ic_tile),
            mainExecutor,
        ) { result ->
            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
            ) rememberTile(this, added = true)
            render()
        }
    }
}
