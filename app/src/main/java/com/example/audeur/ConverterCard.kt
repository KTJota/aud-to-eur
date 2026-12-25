package com.example.audeur

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val AMOUNT_KEY = "last_input"
private const val DIRECTION_KEY = "eur_to_aud"
private const val COPIED_MS = 1500L

/** What is inside the card. It knows nothing about the window it floats in. */
class ConverterCard(
    private val context: Context,
    private val prefs: SharedPreferences,
    private val rates: RateBook,
    parent: ViewGroup,
    private val onClose: () -> Unit,
) {
    val view: View = LayoutInflater.from(context).inflate(R.layout.card, parent, false)

    private val style = NumberStyle(context.getString(R.string.decimal_separator).first())
    private val locale = Locale.forLanguageTag(context.getString(R.string.language))
    private val converter = Converter(
        style,
        // It may have been written in the other language.
        amount = Amounts.accept("", prefs.getString(AMOUNT_KEY, "").orEmpty(), "", style),
        eurToAud = prefs.getBoolean(DIRECTION_KEY, false),
    )

    private val input: EditText = view.findViewById(R.id.input)
    private val out: TextView = view.findViewById(R.id.out)
    private val resultRow: View = view.findViewById(R.id.resultRow)
    private val copyIcon: ImageView = view.findViewById(R.id.copyIcon)
    private val rateBox: View = view.findViewById(R.id.rateBox)
    private val rateTxt: TextView = view.findViewById(R.id.rateTxt)
    private val statusTxt: TextView = view.findViewById(R.id.statusTxt)
    private val rateEditor: View = view.findViewById(R.id.rateEditor)
    private val rateEdit: EditText = view.findViewById(R.id.rateEdit)
    private val hideKeyboardBtn: View = view.findViewById(R.id.hideKbdBtn)
    private val notice: View = view.findViewById(R.id.notice)
    private val noticeTxt: TextView = view.findViewById(R.id.noticeTxt)
    private val noticeBtn: Button = view.findViewById(R.id.noticeBtn)

    private val editingRate get() = rateEditor.visibility == View.VISIBLE
    val isTyping get() = input.isFocused || rateEdit.isFocused
    private var rateBefore = ""
    private var invalidRate = false

    var keyboardUp = false
        set(value) {
            field = value
            hideKeyboardBtn.visibility = if (value) View.VISIBLE else View.INVISIBLE
        }

    init {
        keyboardUp = false
        listOf(input, out, rateEdit).forEach { it.keepWhole() }
        wireAmount()
        wireRate()
        resultRow.setOnClickListener { copy() }
        view.findViewById<View>(R.id.amountRow).setOnClickListener { focusAmount() }
        view.findViewById<View>(R.id.swapBtn).setOnClickListener { swap() }
        view.findViewById<View>(R.id.closeBtn).setOnClickListener { onClose() }
        hideKeyboardBtn.setOnClickListener { hideKeyboard() }
        labelClick(resultRow, R.string.copy)
        labelClick(rateBox, R.string.edit_rate)
        rates.onChange = ::render
        render()
    }

    /** Ready to type: whatever was there is replaced by the first digit. */
    fun focusAmount() {
        input.requestFocus()
        input.selectAll()
        showKeyboard(input)
    }

    /** What «back» does before closing: false when there is nothing left to undo. */
    fun back(): Boolean = when {
        editingRate -> { hideKeyboard(); true }
        // Older versions don't tell when it hides, but there the keyboard takes «back» itself.
        keyboardUp && Build.VERSION.SDK_INT >= 30 -> { hideKeyboard(); true }
        else -> false
    }

    fun hideKeyboard() {
        if (editingRate) closeRateEditor(save = true, insist = false)
        view.context.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(view.windowToken, 0)
        keyboardUp = false
        input.clearFocus()
    }

    private fun showKeyboard(field: View) {
        val shown = context.getSystemService(InputMethodManager::class.java)
            .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        if (shown) keyboardUp = true
    }

    // ---------- amount ----------

    private fun wireAmount() {
        input.filters = arrayOf(numberFilter(FieldLimits.AMOUNT))
        write(input, converter.amount)
        input.onText {
            converter.type(it)
            prefs.edit().putString(AMOUNT_KEY, it).apply()
            render()
        }
        input.setOnEditorActionListener { _, _, _ -> hideKeyboard(); true }
    }

    private fun swap() {
        if (editingRate) closeRateEditor(save = true, insist = false)
        converter.swap()
        prefs.edit().putBoolean(DIRECTION_KEY, converter.eurToAud).apply()
        write(input, converter.amount)
        input.setSelection(input.length())
        render()
    }

    private fun copy() {
        val result = converter.result ?: return
        val plain = style.plain(result)
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), plain))
        copyIcon.setImageResource(R.drawable.ic_check)
        @Suppress("DEPRECATION")
        view.announceForAccessibility(context.getString(R.string.copied))
        copyIcon.removeCallbacks(restoreCopyIcon)
        copyIcon.postDelayed(restoreCopyIcon, COPIED_MS)
    }

    private val restoreCopyIcon = Runnable { copyIcon.setImageResource(R.drawable.ic_copy) }

    // ---------- rate ----------

    private fun wireRate() {
        rateEdit.filters = arrayOf(numberFilter(FieldLimits.RATE))
        rateBox.setOnClickListener { openRateEditor() }
        rateEdit.onText {
            if (invalidRate) { invalidRate = false; render() }
        }
        rateEdit.setOnEditorActionListener { _, _, _ ->
            if (closeRateEditor(save = true)) hideKeyboard()
            true
        }
        rateEdit.setOnFocusChangeListener { _, focused ->
            if (!focused && editingRate) closeRateEditor(save = true, insist = false)
        }
    }

    private fun openRateEditor() {
        rateBefore = rates.rate?.let { style.fullRate(it.perUnit(converter.eurToAud)) }.orEmpty()
        write(rateEdit, rateBefore)
        rateBox.visibility = View.GONE
        rateEditor.visibility = View.VISIBLE
        rateEdit.requestFocus()
        rateEdit.selectAll()
        showKeyboard(rateEdit)
        render()
    }

    /**
     * Keeps the rate if it was changed. With [insist], one that makes no sense leaves the
     * editor open and says so (false); otherwise the rate stays as it was.
     */
    private fun closeRateEditor(save: Boolean, insist: Boolean = true): Boolean {
        val text = rateEdit.text.toString()
        if (save && text.isNotEmpty() && text != rateBefore) {
            val typed = Amounts.parse(text, style)
            if (typed != null && typed.signum() > 0) {
                rates.useOwn(Rate(typed, perEuro = converter.eurToAud))
            } else if (insist) {
                invalidRate = true
                render()
                return false
            }
        }
        invalidRate = false
        rateEditor.visibility = View.GONE
        rateBox.visibility = View.VISIBLE
        render()
        return true
    }

    // ---------- on screen ----------

    @SuppressLint("SetTextI18n") // «1 A$ =» is written the same everywhere
    fun render() {
        converter.rate = rates.rate
        val eurToAud = converter.eurToAud
        val from = if (eurToAud) "€" else "A$"
        val to = if (eurToAud) "A$" else "€"

        view.findViewById<TextView>(R.id.fromCode).text = if (eurToAud) "EUR" else "AUD"
        view.findViewById<TextView>(R.id.toCode).text = if (eurToAud) "AUD" else "EUR"
        view.findViewById<TextView>(R.id.rateFrom).text = "1 $from ="
        view.findViewById<TextView>(R.id.rateTo).text = to
        input.contentDescription =
            context.getString(if (eurToAud) R.string.amount_eur else R.string.amount_aud)

        val result = converter.result
        val shown = result?.let { "${style.money(it)} $to" } ?: context.getString(R.string.unknown)
        if (out.text.toString() != shown) out.text = shown
        out.contentDescription = if (result == null) context.getString(R.string.unknown_spoken) else null
        resultRow.isClickable = result != null
        copyIcon.visibility = if (result == null) View.INVISIBLE else View.VISIBLE

        val status = rates.status
        val rate = rates.rate
        rateTxt.text = when {
            rate != null -> "1 $from = ${style.rate(rate.perUnit(eurToAud))} $to"
            status == RateStatus.Missing(loading = true) -> context.getString(R.string.status_loading)
            else -> context.getString(R.string.status_missing)
        }
        statusTxt.text = describe(status)
        val old = status is RateStatus.Bank && status.old
        statusTxt.setTextColor(context.getColor(if (old) R.color.caution else R.color.muted))
        renderNotice(status)
    }

    private fun describe(status: RateStatus): String = when (status) {
        is RateStatus.Missing -> context.getString(R.string.status_missing_hint)
        is RateStatus.Manual -> context.getString(R.string.status_manual, day(status.date))
        is RateStatus.Bank -> context.getString(
            when {
                status.old -> R.string.status_old
                status.failed -> R.string.status_not_renewed
                else -> R.string.status_bank
            },
            day(status.date),
        )
    }

    private fun renderNotice(status: RateStatus) {
        when {
            invalidRate -> tell(R.string.notice_invalid, R.color.caution)
            editingRate && status is RateStatus.Manual ->
                tell(R.string.notice_manual, R.color.muted, R.string.use_bank) {
                    closeRateEditor(save = false)
                    rates.useBank()
                    focusAmount()
                }
            editingRate -> notice.visibility = View.GONE
            status == RateStatus.Missing(loading = false) ->
                tell(R.string.notice_missing, R.color.caution, R.string.retry) { rates.refresh(force = true) }
            status is RateStatus.Bank && status.old && status.failed ->
                tell(R.string.notice_old, R.color.caution, R.string.retry) { rates.refresh(force = true) }
            else -> notice.visibility = View.GONE
        }
    }

    private fun tell(text: Int, color: Int, button: Int? = null, action: () -> Unit = {}) {
        notice.visibility = View.VISIBLE
        noticeTxt.setText(text)
        noticeTxt.setTextColor(context.getColor(color))
        noticeBtn.visibility = if (button == null) View.GONE else View.VISIBLE
        button?.let(noticeBtn::setText)
        noticeBtn.setOnClickListener { action() }
    }

    private fun day(date: LocalDate): String {
        val pattern = if (date.year == LocalDate.now().year) "d MMM" else "d MMM yyyy"
        return date.format(DateTimeFormatter.ofPattern(pattern, locale))
    }

    // ---------- fields ----------

    private fun numberFilter(limits: FieldLimits) =
        InputFilter { source, start, end, dest, dstart, dend ->
            Amounts.accept(
                before = dest.substring(0, dstart),
                insert = source.substring(start, end),
                after = dest.substring(dend),
                style = style,
                limits = limits,
            )
        }

    /** The app's own figures go in whole: a swapped amount may be longer than one can type. */
    private fun write(field: EditText, text: String) {
        val filters = field.filters
        field.filters = emptyArray()
        field.setText(text)
        field.filters = filters
    }

    private fun EditText.onText(change: (String) -> Unit) =
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = change(s?.toString().orEmpty())
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        })

    /** TalkBack says «double tap to…» with the real action, and still reads the figure. */
    private fun labelClick(target: View, label: Int) {
        target.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(
                    AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfo.ACTION_CLICK, context.getString(label)
                    )
                )
            }
        }
    }
}
