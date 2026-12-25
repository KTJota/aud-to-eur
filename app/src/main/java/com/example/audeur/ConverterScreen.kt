package com.example.audeur

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.SharedPreferences
import android.graphics.Typeface
import android.text.SpannableString
import android.text.style.BackgroundColorSpan
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewStub
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import java.time.LocalDate
import java.util.Locale

/**
 * The whole app: two amounts, their rate and a keypad. The keypad is its own, so that it is there
 * from the first moment and never covers anything.
 */
class ConverterScreen(
    private val view: View,
    private val prefs: SharedPreferences,
    private val rates: RateBook,
) {
    private val context = view.context
    private val style = NumberStyle(context.getString(R.string.decimal_separator).first())
    private val locale = Locale.forLanguageTag(context.getString(R.string.language))
    private val pair = PairMemory(prefs)
    private val converter = Converter(
        style, pair.top, pair.bottom,
        // It may have been written in the other language.
        amount = Amounts.accept("", prefs.getString(AMOUNT, "").orEmpty(), "", style),
        typedIn = if (prefs.getBoolean(IN_BOTTOM, false)) Side.BOTTOM else Side.TOP,
    )

    private inner class Row(val side: Side, row: Int, code: Int, figure: Int, line: Int, copy: Int) {
        val row: View = view.findViewById(row)
        val code: Button = view.findViewById(code)
        val figure: TextView = view.findViewById(figure)
        val line: View = view.findViewById(line)
        val copy: ImageButton = view.findViewById(copy)
    }

    private val rows = listOf(
        Row(Side.TOP, R.id.topRow, R.id.topCode, R.id.topFigure, R.id.topLine, R.id.topCopy),
        Row(Side.BOTTOM, R.id.bottomRow, R.id.bottomCode, R.id.bottomFigure, R.id.bottomLine, R.id.bottomCopy),
    )

    private val main: View = view.findViewById(R.id.main)
    private val rateBox: View = view.findViewById(R.id.rateBox)
    private val rateTxt: TextView = view.findViewById(R.id.rateTxt)
    private val statusTxt: TextView = view.findViewById(R.id.statusTxt)
    private val rateEditor: View = view.findViewById(R.id.rateEditor)
    private val rateFrom: TextView = view.findViewById(R.id.rateFrom)
    private val rateEdit: TextView = view.findViewById(R.id.rateEdit)
    private val rateTo: TextView = view.findViewById(R.id.rateTo)
    private val notice: View = view.findViewById(R.id.notice)
    private val noticeTxt: TextView = view.findViewById(R.id.noticeTxt)
    private val noticeBtn: Button = view.findViewById(R.id.noticeBtn)

    /** Not even created until a currency is changed. */
    private var picker: CurrencyPicker? = null

    /** The side the keypad writes in. Moving to the other one changes nothing until a key is pressed. */
    private var active = converter.typedIn

    /** The next key replaces the figure instead of adding to it. */
    private var fresh = true

    private var editingRate = false
    private var rateText = ""
    private var rateBefore = ""
    private var invalidRate = false

    /** What the offer of a widget does; null when there is nothing to offer. */
    var offerWidget: (() -> Unit)? = null
        set(value) {
            field = value
            render()
        }

    init {
        for (row in rows) wireRow(row)
        buildKeypad(view.findViewById(R.id.keypad))
        view.findViewById<View>(R.id.swapBtn).setOnClickListener { swap() }
        view.findViewById<View>(R.id.rateDone).setOnClickListener { closeRateEditor() }
        rateBox.setOnClickListener { openRateEditor() }
        labelClick(rateBox, R.string.edit_rate)
        rates.onChange = { render() }
        render()
    }

    /** Opened again: whatever was there is replaced by the first key. */
    fun startOver() {
        if (editingRate || fresh) return
        fresh = true
        render()
    }

    /** False when there is nothing left to undo and the app may go. */
    fun back(): Boolean = when {
        picker?.isOpen == true -> { closePicker(); true }
        editingRate -> { closeRateEditor(insist = false); true }
        else -> false
    }

    // ---------- keypad ----------

    private fun buildKeypad(keypad: LinearLayout) {
        for (keys in listOf("123", "456", "789", "${style.decimal}0$DELETE")) {
            val row = LinearLayout(context)
            for (key in keys) row.addView(buildKey(key), LinearLayout.LayoutParams(0, MATCH, 1f))
            keypad.addView(row, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }
    }

    private fun buildKey(key: Char): View {
        val button = if (key == DELETE) {
            ImageButton(context, null, 0, R.style.Key).apply {
                setImageResource(R.drawable.ic_delete)
                contentDescription = context.getString(R.string.delete)
                setOnLongClickListener { clear(); true }
            }
        } else {
            Button(context, null, 0, R.style.Key).apply { text = key.toString() }
        }
        button.tag = key
        button.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            press(key)
        }
        return button
    }

    /** A digit, either decimal separator or [DELETE]; false if it is anything else. */
    fun press(key: Char): Boolean {
        if (key !in '0'..'9' && key !in ".,$DELETE" || picker?.isOpen == true) return false
        val before = when {
            fresh -> ""
            editingRate -> rateText
            else -> converter.amount
        }
        write(
            if (key == DELETE) before.dropLast(1)
            else before.ifEmpty { if (key in ".,") "0" else "" } + Amounts.accept(
                before, key.toString(), "", style,
                if (editingRate) FieldLimits.RATE else FieldLimits.AMOUNT,
            )
        )
        return true
    }

    private fun clear() = write("")

    private fun write(text: String) {
        fresh = false
        invalidRate = false
        if (editingRate) {
            rateText = text
        } else {
            converter.type(active, text)
            prefs.edit().putString(AMOUNT, text).putBoolean(IN_BOTTOM, active == Side.BOTTOM).apply()
        }
        render()
    }

    // ---------- amounts ----------

    private fun wireRow(row: Row) {
        row.row.setOnClickListener { activate(row.side) }
        row.row.setOnLongClickListener { offerCopyAndPaste(row); true }
        labelClick(row.row, R.string.type_here)
        row.code.setOnClickListener { openPicker(row.side) }
        // Only when asked: the names of the currencies are slow to get.
        row.code.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.contentDescription = context.getString(
                    R.string.choose_currency, Currencies.name(converter.currency(row.side), locale)
                )
            }
        }
        row.copy.setOnClickListener { copy(row) }
    }

    private fun activate(side: Side) {
        closeRateEditor(insist = false)
        // Again on the same one: to go on with what was there.
        fresh = side != active || side != converter.typedIn
        active = side
        render()
    }

    private fun swap() {
        closeRateEditor(insist = false)
        converter.swap()
        fresh = true
        pairChanged()
    }

    private fun pairChanged() {
        pair.save(converter.top, converter.bottom)
        render()
    }

    private fun plain(side: Side): String? =
        if (side == converter.typedIn) converter.amount.ifEmpty { "0" }
        else converter.result?.let { style.plain(it, Currencies.decimals(converter.currency(side))) }

    private fun copy(row: Row) {
        val text = plain(row.side) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
        row.copy.setImageResource(R.drawable.ic_check)
        @Suppress("DEPRECATION")
        view.announceForAccessibility(context.getString(R.string.copied))
        row.copy.postDelayed({ row.copy.setImageResource(R.drawable.ic_copy) }, COPIED_MS)
    }

    private fun offerCopyAndPaste(row: Row) {
        val menu = PopupMenu(context, row.figure)
        if (plain(row.side) != null) {
            menu.menu.add(R.string.copy).setOnMenuItemClickListener { copy(row); true }
        }
        if (clipboard.hasPrimaryClip()) {
            menu.menu.add(R.string.paste).setOnMenuItemClickListener { paste(row.side); true }
        }
        menu.show()
    }

    fun paste(side: Side) {
        val copied = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val figure = Amounts.accept("", copied, "", style)
        if (figure.isEmpty()) return
        activate(side)
        write(figure)
    }

    private val clipboard get() = context.getSystemService(ClipboardManager::class.java)

    // ---------- currencies ----------

    private fun openPicker(side: Side) {
        closeRateEditor(insist = false)
        val picker = picker ?: CurrencyPicker(view.findViewById<ViewStub>(R.id.pickerStub).inflate(), locale)
            .also { picker = it }
        main.visibility = View.GONE
        picker.open(converter.currency(side), pair.recent, onBack = { closePicker() }) { code ->
            converter.choose(side, code)
            fresh = true
            pairChanged()
            closePicker()
        }
    }

    private fun closePicker() {
        picker?.close()
        main.visibility = View.VISIBLE
    }

    // ---------- rate ----------

    private fun openRateEditor() {
        rateBefore = converter.rate?.let { style.fullRate(it.value) }.orEmpty()
        rateText = rateBefore
        editingRate = true
        fresh = true
        render()
    }

    /**
     * Keeps the rate if it was changed. With [insist], one that makes no sense leaves the
     * editor open and says so; otherwise the rate stays as it was.
     */
    private fun closeRateEditor(insist: Boolean = true) {
        if (!editingRate) return
        val typed = Amounts.parse(rateText, style)
        val valid = typed != null && typed.signum() > 0
        val changed = rateText.isNotEmpty() && rateText != rateBefore
        invalidRate = changed && !valid && insist
        if (!invalidRate) {
            editingRate = false
            fresh = true
            if (changed && valid) {
                rates.useOwn(Rate(converter.top, converter.bottom, typed!!, 1.toBigDecimal()))
            }
        }
        render()
    }

    // ---------- on screen ----------

    @SuppressLint("SetTextI18n") // «1 AUD =» is written the same everywhere
    private fun render() {
        val top = converter.top
        val bottom = converter.bottom
        val status = rates.status(top, bottom)
        val rate = rates.rate(top, bottom)
        converter.rate = rate
        for (row in rows) renderRow(row)

        rateBox.visibility = if (editingRate) View.GONE else View.VISIBLE
        rateEditor.visibility = if (editingRate) View.VISIBLE else View.GONE
        if (editingRate) {
            rateFrom.text = "1 $top ="
            rateEdit.text = selected(rateText.ifEmpty { "0" }, fresh)
            rateTo.text = bottom
        }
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
        val typed = row.side == converter.typedIn
        val writing = row.side == active && !editingRate
        row.code.text = code
        val figure = if (typed) {
            style.grouped(converter.amount).ifEmpty { "0" }
        } else {
            converter.result?.let { style.money(it, Currencies.decimals(code)) }
                ?: context.getString(R.string.unknown)
        }
        row.figure.text = selected(figure, writing && fresh)
        // The answer is the one that stands out, whichever side it is on.
        row.figure.typeface = if (typed) REGULAR else MEDIUM
        row.figure.accessibilityLiveRegion =
            if (typed) View.ACCESSIBILITY_LIVE_REGION_NONE else View.ACCESSIBILITY_LIVE_REGION_POLITE
        row.line.setBackgroundColor(context.getColor(if (writing) R.color.accent else R.color.line))
        row.copy.visibility = if (plain(row.side) != null) View.VISIBLE else View.INVISIBLE
    }

    /** Looks like selected text, because it behaves like it. */
    private fun selected(text: String, yes: Boolean): CharSequence =
        if (!yes) text else SpannableString(text).apply {
            setSpan(BackgroundColorSpan(context.getColor(R.color.selection)), 0, length, 0)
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
        val offer = offerWidget
        when {
            invalidRate -> tell(R.string.notice_invalid, R.color.caution)
            editingRate && status is RateStatus.Own ->
                tell(R.string.notice_own, R.color.muted, R.string.use_official) {
                    editingRate = false
                    fresh = true
                    rates.useOfficial(converter.top, converter.bottom)
                }
            editingRate -> notice.visibility = View.INVISIBLE
            status == RateStatus.Missing(loading = false) ->
                tell(R.string.notice_missing, R.color.caution, R.string.retry) { rates.refresh(force = true) }
            status is RateStatus.Official && status.old && status.failed ->
                tell(R.string.notice_old, R.color.caution, R.string.retry) { rates.refresh(force = true) }
            offer != null && status !is RateStatus.Missing ->
                tell(R.string.notice_widget, R.color.muted, R.string.add_widget) { offer() }
            else -> notice.visibility = View.INVISIBLE
        }
    }

    private fun tell(text: Int, color: Int, button: Int? = null, action: () -> Unit = {}) {
        notice.visibility = View.VISIBLE
        noticeTxt.setText(text)
        noticeTxt.setTextColor(context.getColor(color))
        noticeBtn.visibility = if (button == null) View.GONE else View.VISIBLE
        button?.let { noticeBtn.setText(it) }
        noticeBtn.setOnClickListener { action() }
    }

    private fun day(date: LocalDate) = shortDay(context, date)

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

    companion object {
        const val DELETE = '\b'
        private const val AMOUNT = "last_input"
        private const val IN_BOTTOM = "typed_in_bottom"
        private const val COPIED_MS = 1500L
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private val REGULAR = Typeface.create("sans-serif", Typeface.NORMAL)
        private val MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
}
