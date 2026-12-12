package com.example.audeur

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.WindowInsets
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

class ConverterService : Service() {

    companion object {
        const val ACTION_SHOW = "com.example.audeur.SHOW"
        const val ACTION_TOGGLE = "com.example.audeur.TOGGLE"
        const val ACTION_HIDE = "com.example.audeur.HIDE"
        private const val CHANNEL_ID = "overlay"
        private const val NOTIF_ID = 1
        private const val DEFAULT_RATE = 1.65
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nf: NumberFormat = NumberFormat.getInstance(Locale("es", "ES")).apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2
    }
    private val nfPlain: NumberFormat = NumberFormat.getInstance(Locale("es", "ES")).apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2; isGroupingUsed = false
    }
    private val nfRate: NumberFormat = NumberFormat.getInstance(Locale("es", "ES")).apply {
        minimumFractionDigits = 3; maximumFractionDigits = 3; isGroupingUsed = false
    }

    private var rate = DEFAULT_RATE
    private var cardView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var input: EditText? = null
    private var out: TextView? = null
    private var rateTxt: TextView? = null
    private var rateEdit: EditText? = null
    private var leftLabel: TextView? = null
    private var rightLabel: TextView? = null
    private var eurToAud = false // false: AUD → EUR · true: EUR → AUD
    private var imeVisibleInsets: Boolean? = null
    private var fixedX = 0
    private var fixedY = 0
    private var cardWidthPx = 0
    private var posAnimator: ValueAnimator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences("p", MODE_PRIVATE)
        rate = prefs.getFloat("rate", DEFAULT_RATE.toFloat()).toDouble().takeIf { it > 0 } ?: DEFAULT_RATE
        eurToAud = prefs.getBoolean("eur_to_aud", false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        when (intent?.action) {
            ACTION_HIDE -> if (cardView == null) stopSelf() else hideAndStop()
            ACTION_SHOW -> if (cardView == null) show()
            else -> if (cardView == null) show() else hideAndStop() // ACTION_TOGGLE
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val v = cardView ?: return
        val p = params ?: return
        posAnimator?.cancel()
        val density = resources.displayMetrics.density
        cardWidthPx = computeCardWidthPx(resources.displayMetrics.widthPixels, density)
        fixedX = (resources.displayMetrics.widthPixels - cardWidthPx) / 2
        fixedY = statusBarHeightPx() + (8 * density).toInt()
        p.width = cardWidthPx
        p.x = fixedX
        p.y = fixedY
        try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
    }

    private fun computeCardWidthPx(screenW: Int, density: Float): Int {
        val marginPx = (16 * density).toInt()
        return (screenW - marginPx * 2).coerceAtMost((480 * density).toInt())
    }

    private fun statusBarHeightPx(): Int =
        resources.getIdentifier("status_bar_height", "dimen", "android")
            .let { if (it > 0) resources.getDimensionPixelSize(it) else 0 }

    override fun onDestroy() {
        posAnimator?.cancel()
        cardView?.let { v ->
            try { if (v.isAttachedToWindow) wm.removeView(v) } catch (_: Exception) {}
        }
        cardView = null
        super.onDestroy()
    }

    // ---------- ventana flotante ----------

    private fun show() {
        if (cardView != null) return
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }

        val density = resources.displayMetrics.density
        val widthPx = computeCardWidthPx(resources.displayMetrics.widthPixels, density)
        cardWidthPx = widthPx

        val view = LayoutInflater.from(this).inflate(R.layout.overlay_converter, null)
        input = view.findViewById(R.id.input)
        out = view.findViewById(R.id.out)
        rateTxt = view.findViewById(R.id.rateTxt)
        rateEdit = view.findViewById(R.id.rateEdit)
        leftLabel = view.findViewById(R.id.leftLabel)
        rightLabel = view.findViewById(R.id.rightLabel)
        val closeBtn = view.findViewById<View>(R.id.closeBtn)
        val hideKbdBtn = view.findViewById<View>(R.id.hideKbdBtn)
        val swapArrow = view.findViewById<View>(R.id.swapArrow)

        wireInput(input!!)
        wireRateEditor()
        prefs.getString("last_input", null)?.takeIf { it.isNotEmpty() }?.let { input!!.setText(it) }
        applyDirectionLabels()
        refresh()
        out?.setOnClickListener { copyResult() }
        closeBtn.setOnClickListener { hideAndStop() }
        hideKbdBtn.setOnClickListener { hideKeyboardAndUnfocus() }
        swapArrow.setOnClickListener { swapDirection() }
        // Solo para el deslizamiento lateral de cierre; la tarjeta no se recoloca (queda arriba).
        view.setOnTouchListener { _, ev -> onDragTouch(ev) }
        view.setOnKeyListener { _, code, ev -> onBackKey(code, ev) }

        // Medir y dibujar antes de añadirla, invisible, para que no parpadee.
        val wSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(wSpec, hSpec)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        view.alpha = 0f

        // Ventana siempre enfocable (sin FLAG_NOT_FOCUSABLE): el teclado y la tecla
        // «atrás» se comportan como en una app normal y no pueden quedarse pillados.
        // FLAG_NOT_TOUCH_MODAL hace que los toques fuera sigan llegando a la app de debajo.
        val p = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        fixedX = (resources.displayMetrics.widthPixels - widthPx) / 2
        fixedY = statusBarHeightPx() + (8 * density).toInt()
        p.gravity = Gravity.TOP or Gravity.START
        p.x = fixedX
        p.y = fixedY
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        params = p

        try {
            wm.addView(view, p)
        } catch (_: Exception) {
            cardView = null
            stopSelf()
            return
        }
        cardView = view
        imeVisibleInsets = null
        if (Build.VERSION.SDK_INT >= 30) {
            view.setOnApplyWindowInsetsListener { _, insets ->
                imeVisibleInsets = insets.isVisible(WindowInsets.Type.ime())
                insets
            }
        }
        if (animationsEnabled()) {
            view.pivotX = view.measuredWidth / 2f
            view.pivotY = view.measuredHeight / 2f
            view.scaleX = 0.97f
            view.scaleY = 0.97f
            view.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start()
        } else {
            view.alpha = 1f // movimiento reducido (ajuste del sistema): aparecer sin animación
        }

        // Al abrir: foco en el campo de la izquierda y teclado levantado.
        view.post {
            if (cardView == view) {
                input?.requestFocus()
                input?.setSelection(0, input?.text?.length ?: 0) // la cantidad anterior se sobrescribe al teclear
                showKeyboard(input)
            }
        }

        fetchRate()
    }

    private fun hideAndStop() {
        val view = cardView ?: run { stopSelf(); return }
        cardView = null
        posAnimator?.cancel()
        hideKeyboard(input)
        hideKeyboard(rateEdit)
        if (!animationsEnabled()) {
            try { wm.removeView(view) } catch (_: Exception) {}
            stopSelf()
            return
        }
        try {
            view.animate().alpha(0f).setDuration(100).withEndAction {
                try { wm.removeView(view) } catch (_: Exception) {}
                stopSelf()
            }.start()
        } catch (_: Exception) {
            try { wm.removeView(view) } catch (_: Exception) {}
            stopSelf()
        }
    }

    // ---------- foco / teclado ----------

    /** Esconde el teclado y quita el foco de los campos, dejando el foco en la tarjeta. */
    private fun hideKeyboardAndUnfocus() {
        hideKeyboard(input)
        hideKeyboard(rateEdit)
        input?.clearFocus()
        rateEdit?.clearFocus() // si era el editor del cambio, su listener lo guarda y lo cierra
        cardView?.requestFocus()
    }

    /** Respeta «Quitar animaciones» del sistema (accesibilidad / movimiento reducido). */
    private fun animationsEnabled(): Boolean =
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

    private fun isKeyboardUp(): Boolean {
        imeVisibleInsets?.let { return it }
        // Android < 11 (sin insets de IME): teclado activo sobre el campo enfocado.
        val focused = input?.hasFocus() == true || rateEdit?.hasFocus() == true
        if (!focused) return false
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
        return imm.isActive()
    }

    /** Primera «atrás» (o Esc): esconde teclado / cierra editor. Si el teclado ya no está, cierra. */
    private fun onBackKey(code: Int, ev: KeyEvent): Boolean {
        if (code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_ESCAPE) return false
        if (ev.action != KeyEvent.ACTION_DOWN) return false
        when {
            rateEdit?.visibility == View.VISIBLE -> saveRateFromEditor()
            isKeyboardUp() -> hideKeyboardAndUnfocus()
            else -> hideAndStop()
        }
        return true
    }

    private fun showKeyboard(view: View?) {
        view ?: return
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard(view: View?) {
        view ?: return
        imeVisibleInsets = false
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun wireInput(edit: EditText) {
        edit.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                prefs.edit().putString("last_input", s?.toString().orEmpty()).apply()
                refresh()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
        })
        edit.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN) {
                edit.requestFocus()
                showKeyboard(edit)
            }
            false
        }
        edit.setOnEditorActionListener { _, _, _ ->
            hideKeyboardAndUnfocus()
            true
        }
        edit.setOnKeyListener { _, code, ev -> onBackKey(code, ev) }
    }

    // ---------- edición manual del cambio ----------

    private fun wireRateEditor() {
        val txt = rateTxt ?: return
        val edit = rateEdit ?: return
        txt.setOnClickListener {
            // Se edita el valor que se muestra: en modo invertido es 1/cambio (€ por A$).
            val shown = if (eurToAud && rate > 0) 1.0 / rate else rate
            edit.setText(nfRate.format(shown))
            txt.visibility = View.GONE
            edit.visibility = View.VISIBLE
            edit.requestFocus()
            edit.setSelection(edit.text?.length ?: 0)
            showKeyboard(edit)
        }
        edit.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN) {
                edit.requestFocus()
                showKeyboard(edit)
            }
            false
        }
        edit.setOnKeyListener { _, code, ev -> onBackKey(code, ev) }
        edit.setOnEditorActionListener { _, _, _ ->
            saveRateFromEditor()
            true
        }
        edit.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) saveRateFromEditor() }
    }

    private fun saveRateFromEditor() {
        val edit = rateEdit ?: return
        if (edit.visibility != View.VISIBLE) return
        val parsed = parseRate(edit.text?.toString().orEmpty())
        if (parsed != null && parsed > 0) {
            // En modo invertido el valor editado es € por A$: se invierte para guardarlo.
            rate = if (eurToAud) 1.0 / parsed else parsed
            prefs.edit().putFloat("rate", rate.toFloat()).apply()
        } else if (edit.text?.isNotBlank() == true) {
            Toast.makeText(this, "Cambio no válido: usa un número mayor que cero.", Toast.LENGTH_SHORT).show()
        }
        edit.visibility = View.GONE
        rateTxt?.visibility = View.VISIBLE
        hideKeyboard(edit)
        edit.clearFocus()
        refresh()
        cardView?.requestFocus()
    }

    private fun parseRate(raw: String): Double? {
        var s = raw.trim().replace(" ", "")
        if (s.contains(',')) s = s.replace(".", "").replace(',', '.')
        return s.toDoubleOrNull()
    }

    // ---------- arrastre / deslizamiento para cerrar ----------

    private var downRawX = 0f
    private var downRawY = 0f
    private var downParamX = 0
    private var downParamY = 0
    private var velocityTracker: VelocityTracker? = null

    private fun onDragTouch(ev: MotionEvent): Boolean {
        val p = params ?: return false
        val view = cardView ?: return false
        val density = resources.displayMetrics.density
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX; downRawY = ev.rawY
                downParamX = p.x; downParamY = p.y
                posAnimator?.cancel()
                view.animate().cancel()
                view.alpha = 1f
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
                velocityTracker?.addMovement(ev)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val dx = (ev.rawX - downRawX).toInt()
                val dy = (ev.rawY - downRawY).toInt()
                p.x = downParamX + dx
                p.y = (downParamY + dy).coerceAtLeast(0)
                try { wm.updateViewLayout(view, p) } catch (_: Exception) {}
                // Al arrastrar hacia un lado la tarjeta se va apagando: se ve que va a cerrarse.
                val w = view.width.toFloat()
                if (w > 0f) {
                    val frac = abs(ev.rawX - downRawX) / (w * 0.9f)
                    view.alpha = 1f - frac.coerceIn(0f, 0.55f)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(ev)
                velocityTracker?.computeCurrentVelocity(1000)
                val dx = ev.rawX - downRawX
                val vx = velocityTracker?.xVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                // Solo cierra un deslizamiento lateral claro; moverse en vertical nunca cierra.
                val distClose = maxOf(96 * density, view.width * 0.25f)
                val flickClose = abs(vx) > 1000f && abs(dx) > 16 * density
                if (ev.actionMasked == MotionEvent.ACTION_UP && (abs(dx) > distClose || flickClose)) {
                    hideAndStop()
                } else {
                    snapBackToTop() // sin umbral lateral: vuelve a su sitio fijo, arriba
                }
                return true
            }
        }
        return true
    }

    private fun snapBackToTop() {
        val v = cardView ?: return
        val p = params ?: return
        posAnimator?.cancel()
        if (!animationsEnabled()) {
            p.x = fixedX; p.y = fixedY; v.alpha = 1f
            try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
            return
        }
        val fromX = p.x; val fromY = p.y; val fromAlpha = v.alpha
        val anim = ValueAnimator.ofFloat(0f, 1f).setDuration(160)
        anim.addUpdateListener { a ->
            if (cardView !== v) { a.cancel(); return@addUpdateListener }
            val t = a.animatedValue as Float
            p.x = (fromX + (fixedX - fromX) * t).toInt()
            p.y = (fromY + (fixedY - fromY) * t).toInt()
            try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
            v.alpha = fromAlpha + (1f - fromAlpha) * t
        }
        posAnimator = anim
        anim.start()
    }

    // ---------- conversión y cambio de divisas ----------

    private fun applyDirectionLabels() {
        if (eurToAud) {
            leftLabel?.text = "EUR €"
            rightLabel?.text = "AUD $"
            input?.contentDescription = "Cantidad en euros"
        } else {
            leftLabel?.text = "AUD $"
            rightLabel?.text = "EUR €"
            input?.contentDescription = "Cantidad en dólares australianos"
        }
    }

    /** Intercambia la dirección conservando la cantidad (el resultado pasa a la izquierda). */
    private fun swapDirection() {
        val previousOut = parseEsNumber(out?.text?.toString().orEmpty()) ?: 0.0
        eurToAud = !eurToAud
        prefs.edit().putBoolean("eur_to_aud", eurToAud).apply()
        applyDirectionLabels()
        val inp = input
        if (inp != null && inp.text.isNotEmpty() && previousOut > 0) {
            inp.setText(nfPlain.format(previousOut))
            inp.setSelection(inp.text?.length ?: 0)
        }
        refresh()
    }

    private fun parseEsNumber(raw: String): Double? {
        var s = raw.trim().replace(" ", "")
        if (s.contains(',')) s = s.replace(".", "").replace(',', '.')
        return s.toDoubleOrNull()
    }

    private fun copyResult() {
        val result = out?.text?.toString().orEmpty()
        if (result.isEmpty()) return
        val plain = parseEsNumber(result)?.let { nfPlain.format(it) } ?: result
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("conversor", plain))
        Toast.makeText(this, "Copiado: $plain ${if (eurToAud) "A$" else "€"}", Toast.LENGTH_SHORT).show()
    }

    private fun refresh() {
        val inp = input ?: return
        val outView = out ?: return
        val rateView = rateTxt ?: return
        val a = parseEsNumber(inp.text.toString()) ?: 0.0
        val r = if (rate > 0) rate else DEFAULT_RATE
        outView.text = nf.format(if (eurToAud) a * r else a / r)
        rateView.text = if (eurToAud) "1 A$ = ${nfRate.format(1.0 / r)} €" else "1 € = ${nfRate.format(r)} A$"
    }

    private fun fetchRate() {
        Thread {
            try {
                val c = URL("https://api.frankfurter.dev/v1/latest?base=EUR&symbols=AUD")
                    .openConnection() as HttpURLConnection
                c.connectTimeout = 4000; c.readTimeout = 4000
                val r = JSONObject(c.inputStream.bufferedReader().readText())
                    .getJSONObject("rates").getDouble("AUD")
                if (r > 0) {
                    prefs.edit().putFloat("rate", r.toFloat()).apply()
                    mainHandler.post {
                        if (cardView != null) { rate = r; refresh() }
                    }
                }
            } catch (_: Exception) { /* se queda el último cambio guardado */ }
        }.start()
    }

    // ---------- servicio en primer plano ----------

    private fun startForegroundCompat() {
        // La notificación es obligatoria para un servicio en primer plano, pero se
        // mantiene al mínimo: sin texto, sin acciones y con importancia mínima
        // (no suena, no asoma y queda contraída al final de la lista).
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Conversor AUD → EUR", NotificationManager.IMPORTANCE_MIN
            )
            nm.createNotificationChannel(channel)
        }
        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("AUD → EUR")
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }
}
