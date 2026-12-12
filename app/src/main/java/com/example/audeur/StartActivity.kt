package com.example.audeur

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast

/** Trampolín invisible: pide el permiso de overlay si falta y arranca el servicio. */
class StartActivity : Activity() {

    companion object {
        private const val REQ_OVERLAY = 1
    }

    private var waitingOverlay = false
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Tema NoDisplay: no se crea ninguna ventana visible.
    }

    override fun onResume() {
        super.onResume()
        if (done) return

        if (!Settings.canDrawOverlays(this)) {
            if (waitingOverlay) { // volvió de Ajustes sin concederlo
                finish()
                return
            }
            waitingOverlay = true
            Toast.makeText(
                this,
                "Concede «Mostrar sobre otras apps» para usar el conversor sobre cualquier app.",
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivityForResult(intent, REQ_OVERLAY)
            return
        }

        startAndFinish()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        waitingOverlay = false
        if (requestCode == REQ_OVERLAY && Settings.canDrawOverlays(this)) startAndFinish()
        else if (requestCode == REQ_OVERLAY) finish()
    }

    private fun startAndFinish() {
        if (done) return
        done = true
        val intent = Intent(this, ConverterService::class.java)
            .setAction(ConverterService.ACTION_TOGGLE)
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        } catch (_: Exception) {
            // Sin permisos o restricción del sistema: no abrimos pantalla alguna.
        }
        finish()
    }
}
