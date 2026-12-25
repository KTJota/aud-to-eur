package com.example.audeur

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** The Quick Settings button. */
class ConverterTile : TileService() {

    override fun onTileAdded() {
        super.onTileAdded()
        SetupActivity.rememberTile(this, added = true)
    }

    override fun onTileRemoved() {
        super.onTileRemoved()
        SetupActivity.rememberTile(this, added = false)
    }

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.state = if (ConverterService.isOpen) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::openCard) else openCard()
    }

    /** Through an activity, because it is what folds the panel: the card opens below it. */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openCard() {
        val intent = StartActivity.toToggle(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
