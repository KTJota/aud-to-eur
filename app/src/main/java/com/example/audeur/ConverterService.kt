package com.example.audeur

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.service.quicksettings.TileService
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams

/** Holds the floating window with the converter, for as long as it is open. */
class ConverterService : Service() {

    companion object {
        private const val ONLY_OPEN = "only_open"
        private const val CHANNEL_ID = "overlay"
        private const val NOTIFICATION_ID = 1
        private const val MARGIN_DP = 12
        private const val MAX_WIDTH_DP = 520

        /** The changes that move something in the card. */
        private const val LAYOUT_CHANGES = ActivityInfo.CONFIG_ORIENTATION or
            ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_DENSITY or
            ActivityInfo.CONFIG_UI_MODE or ActivityInfo.CONFIG_FONT_SCALE or
            ActivityInfo.CONFIG_LOCALE

        /** Whether the card is on screen; the tile lights up with it. */
        var isOpen = false
            private set

        /** Opens the card. If it already is, closes it, unless [onlyOpen]. */
        fun toggle(context: Context, onlyOpen: Boolean = false) {
            context.startForegroundService(
                Intent(context, ConverterService::class.java).putExtra(ONLY_OPEN, onlyOpen)
            )
        }
    }

    private lateinit var windows: WindowManager
    private lateinit var rates: RateBook
    private var frame: CardFrame? = null
    private var card: ConverterCard? = null
    private lateinit var laidOutFor: Configuration

    /** Waiting for the window to get the focus, to bring up the keyboard. */
    private var aboutToType = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windows = getSystemService(WindowManager::class.java)
        rates = RateBook(RateBook.prefs(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        val onlyOpen = intent?.getBooleanExtra(ONLY_OPEN, false) == true
        if (frame == null) open() else if (!onlyOpen) close()
        return START_NOT_STICKY
    }

    /** Turning the phone, dark mode, text size: the card is laid out again with what it had. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val old = frame ?: return
        if (newConfig.diff(laidOutFor) and LAYOUT_CHANGES == 0) return
        // It may arrive just after opening, before the keyboard is up.
        val typing = aboutToType || card?.isTyping == true
        windows.removeViewImmediate(old)
        if (show(typing)) return
        frame = null
        stopSelf()
    }

    override fun onDestroy() {
        frame?.let(windows::removeViewImmediate)
        frame = null
        card = null
        opened(false)
        super.onDestroy()
    }

    private fun open() {
        if (!Settings.canDrawOverlays(this) || !show(typing = true)) {
            stopSelf()
            return
        }
        opened(true)
        if (animationsEnabled(this)) {
            card?.view?.apply {
                alpha = 0f
                translationY = -8 * resources.displayMetrics.density
                animate().alpha(1f).translationY(0f).setDuration(150).start()
            }
        }
        rates.refresh { ConverterWidget.draw(this) }
    }

    private fun show(typing: Boolean): Boolean {
        val density = resources.displayMetrics.density
        val margin = (MARGIN_DP * density).toInt()
        val frame = CardFrame(this).apply { setPadding(margin, margin / 2, margin, margin) }
        val card = ConverterCard(
            this, RateBook.prefs(this), rates, frame,
            onPairChange = { ConverterWidget.draw(this) },
            onClose = ::close,
        )
        frame.addView(card.view)
        frame.onSwipedAway = ::close
        frame.onBack = { if (!card.back()) close() }
        frame.onKeyboard = { card.keyboardUp = it }
        aboutToType = typing
        laidOutFor = Configuration(resources.configuration)
        frame.onFocused = {
            if (aboutToType) {
                aboutToType = false
                card.focusAmount()
            }
        }

        val width = resources.displayMetrics.widthPixels
            .coerceAtMost((MAX_WIDTH_DP * density).toInt())
        // It takes the focus so that the keyboard and «back» work as in any app;
        // NOT_TOUCH_MODAL lets touches outside the card reach the app below.
        val params = LayoutParams(
            width,
            LayoutParams.WRAP_CONTENT,
            LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            softInputMode = LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            title = getString(R.string.app_name)
        }
        return try {
            windows.addView(frame, params)
            this.frame = frame
            this.card = card
            true
        } catch (_: WindowManager.BadTokenException) {
            false // the permission has just been taken away
        }
    }

    private fun close() {
        val closing = frame ?: return
        card?.hideKeyboard()
        frame = null
        card = null
        rates.onChange = {}
        opened(false)
        val remove = Runnable {
            windows.removeViewImmediate(closing)
            if (frame == null) stopSelf() // unless it was opened again meanwhile
        }
        if (animationsEnabled(this)) {
            closing.animate().alpha(0f).setDuration(120).withEndAction(remove).start()
        } else {
            remove.run()
        }
    }

    private fun opened(value: Boolean) {
        if (isOpen == value) return
        isOpen = value
        TileService.requestListeningState(this, ComponentName(this, ConverterTile::class.java))
    }

    /** Android asks for a notification; this one is as quiet as they get. */
    private fun startInForeground() {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.app_name), NotificationManager.IMPORTANCE_MIN
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(getString(R.string.app_name))
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }
}
