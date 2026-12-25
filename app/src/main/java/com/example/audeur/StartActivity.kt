package com.example.audeur

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View

/** Shows nothing: opens or closes the card, or the first steps if the permission is missing. */
class StartActivity : Activity() {

    companion object {
        private const val OPEN = "com.example.audeur.OPEN"
        private const val TOGGLE = "com.example.audeur.TOGGLE"

        fun toOpen(context: Context) = start(context, OPEN)
        fun toToggle(context: Context) = start(context, TOGGLE)

        private fun start(context: Context, action: String) =
            Intent(context, StartActivity::class.java).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // From its icon, the first time shows what can be added, even with the permission given.
        val newHere = intent.action == Intent.ACTION_MAIN && !SetupActivity.wasSeen(this)
        if (!Settings.canDrawOverlays(this) || newHere) {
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
                ConverterService.toggle(this, onlyOpen = intent.action == OPEN)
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
