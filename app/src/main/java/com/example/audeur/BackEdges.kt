package com.example.audeur

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams

/**
 * Two thin invisible strips on the sides of the screen, for as long as the card is open. Home
 * screens tell Android to ignore the «back» gesture over them, and that would leave the card
 * without it. Over the strips nobody does, and the gesture reaches the card, which has the focus.
 */
class BackEdges(private val context: Context, private val windows: WindowManager) {

    private var strips = emptyList<View>()

    fun add() {
        if (strips.isNotEmpty() || !hasGesture()) return
        strips = listOf(Gravity.START, Gravity.END).map { side ->
            View(context).also { windows.addView(it, place(side)) }
        }
    }

    fun remove() {
        strips.forEach(windows::removeViewImmediate)
        strips = emptyList()
    }

    /** With buttons instead of gestures the sides mean nothing. */
    private fun hasGesture() = Build.VERSION.SDK_INT >= 30 &&
        windows.currentWindowMetrics.windowInsets
            .getInsets(WindowInsets.Type.systemGestures()).run { left > 0 || right > 0 }

    private fun place(side: Int) = LayoutParams(
        (WIDTH_DP * context.resources.displayMetrics.density).toInt(),
        LayoutParams.MATCH_PARENT,
        LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = side or Gravity.TOP
        title = "Back edge"
    }

    private companion object {
        /** A finger coming in from the edge starts here, and there is hardly anything to tap. */
        const val WIDTH_DP = 12
    }
}
