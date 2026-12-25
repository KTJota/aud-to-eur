package com.example.audeur

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.EditText
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import kotlin.math.abs

/** The floating window's root: swiping the card sideways closes it, and so does «back». */
class CardFrame(context: Context) : FrameLayout(context) {

    var onSwipedAway: () -> Unit = {}
    var onBack: () -> Unit = {}
    var onFocused: () -> Unit = {}
    var onKeyboard: (Boolean) -> Unit = {}

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var startsInField = false
    private var velocity: VelocityTracker? = null

    init {
        clipChildren = false
        clipToPadding = false
    }

    /** Since Android 13 «back» has its own way in, where the keyboard only wins if nobody goes before. */
    private var stopListening: () -> Unit = {}

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= 33) stopListening = listenToBack()
    }

    override fun onDetachedFromWindow() {
        stopListening()
        stopListening = {}
        super.onDetachedFromWindow()
    }

    @TargetApi(33)
    private fun listenToBack(): () -> Unit {
        val dispatcher = findOnBackInvokedDispatcher() ?: return {}
        val callback = OnBackInvokedCallback { onBack() }
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        return { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) onFocused()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 30) onKeyboard(insets.isVisible(WindowInsets.Type.ime()))
        return super.onApplyWindowInsets(insets)
    }

    /** Before the keyboard sees it, which would only hide itself: «back» closes at the first go. */
    override fun dispatchKeyEventPreIme(event: KeyEvent) =
        isBack(event) || super.dispatchKeyEventPreIme(event)

    private fun isBack(event: KeyEvent): Boolean {
        val back = event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE
        if (!back) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) onBack()
        return true
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> start(event)
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(event)
                // Dragging in a field moves its cursor.
                if (!startsInField && isSideways(event)) swiping = true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> forget()
        }
        return swiping
    }

    @SuppressLint("ClickableViewAccessibility") // a swipe, never a click
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val card = getChildAt(0) ?: return false
        velocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_MOVE -> {
                if (!swiping && !startsInField && isSideways(event)) swiping = true
                if (swiping) {
                    val dx = event.x - downX
                    card.translationX = dx
                    card.alpha = 1f - (abs(dx) / card.width).coerceAtMost(0.7f)
                }
            }
            MotionEvent.ACTION_UP -> {
                velocity?.computeCurrentVelocity(1000)
                val dx = event.x - downX
                val speed = velocity?.xVelocity ?: 0f
                val far = abs(dx) > card.width * 0.3f
                val flick = abs(speed) > 1000 * density / 2 && speed * dx > 0
                if (swiping && (far || flick)) onSwipedAway() else settle()
                forget()
            }
            MotionEvent.ACTION_CANCEL -> {
                settle()
                forget()
            }
        }
        return true
    }

    private fun start(event: MotionEvent) {
        forget()
        downX = event.x
        downY = event.y
        startsInField = fieldAt(event)
        velocity = VelocityTracker.obtain().also { it.addMovement(event) }
    }

    private fun forget() {
        swiping = false
        velocity?.recycle()
        velocity = null
    }

    private fun isSideways(event: MotionEvent): Boolean {
        val dx = abs(event.x - downX)
        return dx > slop && dx > abs(event.y - downY)
    }

    private fun fieldAt(event: MotionEvent): Boolean {
        val field = findFocus() as? EditText ?: return false
        val place = IntArray(2).also(field::getLocationOnScreen)
        return event.rawX.toInt() in place[0]..place[0] + field.width &&
            event.rawY.toInt() in place[1]..place[1] + field.height
    }

    private fun settle() {
        val card = getChildAt(0) ?: return
        card.animate().translationX(0f).alpha(1f)
            .setDuration(if (animationsEnabled(context)) 160 else 0).start()
    }
}

/** Follows the system's «remove animations». */
fun animationsEnabled(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
