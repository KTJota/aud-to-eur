package com.example.audeur

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View

/** Shows nothing: opens or closes the card, or the first steps if the permission is missing. */
class StartActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        // Once drawn, and not before: that is when Quick Settings folds. The card comes
        // after it, so that it is the one left with the focus and the keyboard.
        val content = View(this)
        setContentView(content)
        content.viewTreeObserver.addOnDrawListener {
            content.post {
                if (isFinishing) return@post
                ConverterService.toggle(this)
                finish()
            }
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
