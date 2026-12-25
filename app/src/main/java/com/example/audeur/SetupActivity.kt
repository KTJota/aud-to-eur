package com.example.audeur

import android.app.Activity
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.TextView

/** The first steps: the permission to float over other apps, and the Quick Settings button. */
class SetupActivity : Activity() {

    private var tileAdded = false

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
        findViewById<View>(R.id.tileBtn).setOnClickListener { askForTile() }
        findViewById<View>(R.id.openBtn).setOnClickListener {
            if (!ConverterService.isOpen) ConverterService.toggle(this)
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val allowed = Settings.canDrawOverlays(this)
        val canAsk = Build.VERSION.SDK_INT >= 33
        findViewById<View>(R.id.overlayBtn).visibility = if (allowed) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.overlayHint)
            .setText(if (allowed) R.string.setup_done else R.string.setup_overlay_hint)
        findViewById<TextView>(R.id.tileHint).setText(
            when {
                tileAdded -> R.string.setup_done
                canAsk -> R.string.setup_tile_hint_ask
                else -> R.string.setup_tile_hint
            }
        )
        findViewById<Button>(R.id.tileBtn).visibility =
            if (canAsk && !tileAdded) View.VISIBLE else View.GONE
        findViewById<View>(R.id.openBtn).visibility = if (allowed) View.VISIBLE else View.GONE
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
            tileAdded = tileAdded ||
                result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
            render()
        }
    }
}
