package com.example.audeur

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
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
import android.widget.ImageButton
import android.widget.TextView
import java.time.LocalDate
import java.util.Locale

private const val AMOUNT_KEY = "last_input"
private const val SIDE_KEY = "typed_in_bottom"
private const val COPIED_MS = 1500L

/** What is inside the card. It knows nothing about the window it floats in. */
class ConverterCard(
    private val context: Context,
    private val prefs: SharedPreferences,
    private val rates: RateBook,
    parent: ViewGroup,
    private val onPairChange: () -> Unit = {},
    private val onClose: () -> Unit,
) {
    val view: View = LayoutInflater.from(context).inflate(R.layout.card, parent, false)

    private val style = NumberStyle(context.getString(R.string.decimal_separator).first())
    private val locale = Locale.forLanguageTag(context.getString(R.string.language))
    private val pair = PairMemory(prefs)
    private val converter = Converter(
        style, pair.top, pair.bottom,
        // It may have been written in the other language.
        amount = Amounts.accept("", prefs.getString(AMOUNT_KEY, "").orEmpty(), "", style),
        typedIn = if (prefs.getBoolean(SIDE_KEY, false)) Side.BOTTOM else Side.TOP,
    )

    private inner class Row(val side: Side, code: Int, field: Int, action: Int) {
        val code: Button = view.findViewById(code)
        val field: EditText = view.findViewById(field)
        val action: ImageButton = view.findViewById(action)
        val isTyped get() = converter.typedIn == side
        var justCopied = false
    }

    private val rows = listOf(
        Row(Side.TOP, R.id.topCode, R.id.topField, R.id.topAction),
        Row(Side.BOTTOM, R.id.bottomCode, R.id.bottomField, R.id.bottomAction),
    )
    private val typedRow get() = rows.first { it.isTyped }

    private val main: View = view.findViewById(R.id.main)
    private val rateBox: View = view.findViewById(R.id.rateBox)
    private val rateTxt: TextView = view.findViewById(R.id.rateTxt)
    private val statusTxt: TextView = view.findViewById(R.id.statusTxt)
    private val rateEditor: View = view.findViewById(R.id.rateEditor)
    private val rateEdit: EditText = view.findViewById(R.id.rateEdit)
    private val notice: View = view.findViewById(R.id.notice)
    private val noticeTxt: TextView = view.findViewById(R.id.noticeTxt)
    private val noticeBtn: Button = view.findViewById(R.id.noticeBtn)
    private val picker = CurrencyPicker(view.findViewById(R.id.picker), locale)

    private val editingRate get() = rateEditor.visibility == View.VISIBLE
    private var rateBefore = ""
    private var invalidRate = false

    /** True while the app, and not the person, changes a field. */
    private var writing = false

    val isTyping get() = rows.any { it.field.isFocused } || rateEdit.isFocused

    var keyboardUp = false
        set(value) {
            if (field == value) return
            field = value
            render()
        }

    init {
        rows.forEach(::wireRow)
        wireRate()
        view.findViewById<View>(R.id.swapBtn).setOnClickListener { swap() }
        view.findViewById<View>(R.id.closeBtn).setOnClickListener { onClose() }
        labelClick(rateBox, R.string.edit_rate)
        rates.onChange = ::render
        write(typedRow.field, converter.amount)
        render()
    }

    /** Ready to type: whatever was there is replaced by the first digit. */
    fun focusAmount() {
        typedRow.field.requestFocus()
        typedRow.field.selectAll()
        showKeyboard(typedRow.field)
    }

    /** What «back» does before closing: false when there is nothing left to undo. */
    fun back(): Boolean = when {
        editingRate -> { hideKeyboard(); true }
        // Older versions don't tell when it hides, but there the keyboard takes «back» itself.
        keyboardUp && Build.VERSION.SDK_INT >= 30 -> { hideKeyboard(); true }
        picker.isOpen -> { closePicker(); true }
        else -> false
    }

    fun hideKeyboard() {
        if (editingRate) closeRateEditor(save = true, insist = false)
        context.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(view.windowToken, 0)
        keyboardUp = false
        view.findFocus()?.clearFocus()
    }

    private fun showKeyboard(field: View) {
        val shown = context.getSystemService(InputMethodManager::class.java)
            .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        if (shown) keyboardUp = true
    }

    // ---------- amounts ----------

    private fun wireRow(row: Row) {
        row.code.labelFor = row.field.id
        row.field.keepWhole()
        row.field.filters = arrayOf(numberFilter(FieldLimits.AMOUNT))
        row.field.onText {
            if (writing) return@onText
            converter.type(row.side, it)
            saveAmount()
            render()
        }
        row.field.setOnFocusChangeListener { _, focused ->
            render() // the worked out figure loses its thousands to be edited
            if (focused) row.field.post { if (row.field.isFocused) row.field.selectAll() }
        }
        row.field.setOnEditorActionListener { _, _, _ -> hideKeyboard(); true }
        row.code.setOnClickListener { openPicker(row.side) }
        row.action.setOnClickListener { if (row.isTyped) hideKeyboard() else copy(row) }
    }

    private fun saveAmount() {
        prefs.edit().putString(AMOUNT_KEY, converter.amount)
            .putBoolean(SIDE_KEY, converter.typedIn == Side.BOTTOM).apply()
    }

    private fun swap() {
        if (editingRate) closeRateEditor(save = true, insist = false)
        converter.swap()
        pairChanged()
    }

    private fun pairChanged() {
        pair.save(converter.top, converter.bottom)
        render()
        onPairChange()
    }

    private fun copy(row: Row) {
        val result = converter.result ?: return
        val plain = style.plain(result, Currencies.decimals(converter.currency(row.side)))
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), plain))
        @Suppress("DEPRECATION")
        view.announceForAccessibility(context.getString(R.string.copied))
        row.justCopied = true
        renderAction(row)
        row.action.postDelayed({ row.justCopied = false; renderAction(row) }, COPIED_MS)
    }

    // ---------- currencies ----------

    private fun openPicker(side: Side) {
        hideKeyboard()
        main.visibility = View.GONE
        picker.open(converter.currency(side), pair.recent, onBack = ::closePicker) { code ->
            converter.choose(side, code)
            pairChanged()
            closePicker()
        }
    }

    private fun closePicker() {
        hideKeyboard()
        picker.close()
        main.visibility = View.VISIBLE
        focusAmount()
    }

    // ---------- rate ----------

    private fun wireRate() {
        rateEdit.keepWhole()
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
        rateBefore = converter.rate?.let { style.fullRate(it.value) }.orEmpty()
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
        val typed = Amounts.parse(text, style)
        val changed = save && text.isNotEmpty() && text != rateBefore
        val valid = typed != null && typed.signum() > 0
        if (changed && !valid && insist) {
            invalidRate = true
            render()
            return false
        }
        invalidRate = false
        rateEditor.visibility = View.GONE
        rateBox.visibility = View.VISIBLE
        if (changed && valid) {
            rates.useOwn(Rate(converter.top, converter.bottom, typed!!, 1.toBigDecimal()))
            onPairChange()
        }
        render()
        return true
    }

    // ---------- on screen ----------

    @SuppressLint("SetTextI18n") // «1 AUD =» is written the same everywhere
    fun render() {
        val top = converter.top
        val bottom = converter.bottom
        converter.rate = rates.rate(top, bottom)
        rows.forEach(::renderRow)

        view.findViewById<TextView>(R.id.rateFrom).text = "1 $top ="
        view.findViewById<TextView>(R.id.rateTo).text = bottom
        val status = rates.status(top, bottom)
        val rate = converter.rate
        rateTxt.text = when {
            rate != null -> "1 $top = ${style.rate(rate.value)} $bottom"
            status == RateStatus.Missing(loading = true) -> context.getString(R.string.status_loading)
            else -> context.getString(R.string.status_missing)
        }
        statusTxt.text = describe(status)
        val old = status is RateStatus.Official && status.old
        statusTxt.setTextColor(context.getColor(if (old) R.color.caution else R.color.muted))
        renderNotice(status)
    }

    private fun renderRow(row: Row) {
        val code = converter.currency(row.side)
        row.code.text = code
        row.code.contentDescription =
            context.getString(R.string.choose_currency, Currencies.name(code, locale))
        // The answer is the one that stands out, whichever side it is on.
        row.field.typeface = Typeface.create(
            if (row.isTyped) "sans-serif" else "sans-serif-medium", Typeface.NORMAL
        )
        row.field.accessibilityLiveRegion =
            if (row.isTyped) View.ACCESSIBILITY_LIVE_REGION_NONE else View.ACCESSIBILITY_LIVE_REGION_POLITE
        if (!row.isTyped) {
            val result = converter.result
            val decimals = Currencies.decimals(code)
            write(
                row.field,
                when {
                    result == null -> if (row.field.isFocused) "" else context.getString(R.string.unknown)
                    row.field.isFocused -> style.plain(result, decimals)
                    else -> style.money(result, decimals)
                },
            )
        }
        renderAction(row)
    }

    /** Next to what is typed, hiding the keyboard; next to the answer, copying it. */
    private fun renderAction(row: Row) {
        row.action.visibility =
            if (if (row.isTyped) keyboardUp else converter.result != null) View.VISIBLE else View.INVISIBLE
        row.action.contentDescription =
            context.getString(if (row.isTyped) R.string.hide_keyboard else R.string.copy)
        row.action.setImageResource(
            when {
                row.isTyped -> R.drawable.ic_hide_keyboard
                row.justCopied -> R.drawable.ic_check
                else -> R.drawable.ic_copy
            }
        )
    }

    private fun describe(status: RateStatus): String = when (status) {
        is RateStatus.Missing -> context.getString(R.string.status_missing_hint)
        is RateStatus.Own -> context.getString(R.string.status_own, day(status.date))
        is RateStatus.Official -> context.getString(
            when {
                status.old -> R.string.status_old
                status.failed -> R.string.status_not_renewed
                else -> R.string.status_official
            },
            day(status.date),
        )
    }

    private fun renderNotice(status: RateStatus) {
        when {
            invalidRate -> tell(R.string.notice_invalid, R.color.caution)
            editingRate && status is RateStatus.Own ->
                tell(R.string.notice_own, R.color.muted, R.string.use_official) {
                    closeRateEditor(save = false)
                    rates.useOfficial(converter.top, converter.bottom)
                    onPairChange()
                    focusAmount()
                }
            editingRate -> notice.visibility = View.GONE
            status == RateStatus.Missing(loading = false) ->
                tell(R.string.notice_missing, R.color.caution, R.string.retry) { rates.refresh(force = true) }
            status is RateStatus.Official && status.old && status.failed ->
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

    private fun day(date: LocalDate) = shortDay(date, locale)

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

    /** The app's own figures go in whole: they may be longer than one can type. */
    private fun write(field: EditText, text: String) {
        if (field.text.toString() == text) return
        val filters = field.filters
        writing = true
        field.filters = emptyArray()
        field.setText(text)
        field.filters = filters
        writing = false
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
