package com.example.audeur

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class ConverterTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }
    }

    override fun onClick() {
        super.onClick()
        // Sin permiso de overlay, pasa por el trampolín invisible (pide el permiso y continúa).
        if (!Settings.canDrawOverlays(this)) {
            launchTrampoline()
            return
        }
        val intent = Intent(this, ConverterService::class.java)
            .setAction(ConverterService.ACTION_TOGGLE)
        try {
            startForegroundService(intent)
        } catch (_: Exception) {
            // Android 12+ puede impedir arrancar el servicio en primer plano desde aquí:
            // el trampolín invisible lo arranca al momento, sin mostrar nada.
            launchTrampoline()
        }
    }

    private fun launchTrampoline() {
        val i = Intent(this, StartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
