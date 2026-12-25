package com.example.audeur

import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.widget.TextView

private const val SMALLEST_DP = 11

/**
 * Shrinks the figure until all of it is in sight: «123456789,12» cut down to «12» would be
 * another amount. Android's own auto-size does not work in fields.
 */
fun TextView.keepWhole() {
    val largest = textSize
    val smallest = SMALLEST_DP * resources.displayMetrics.density
    fun fit() {
        val room = width - compoundPaddingLeft - compoundPaddingRight - 4 * resources.displayMetrics.density
        if (room <= 0) return
        val wanted = paint.measureText(text.toString()) * largest / textSize
        val size = if (wanted <= room) largest else (largest * room / wanted).coerceAtLeast(smallest)
        if (size != textSize) setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
    }
    addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
        if (right - left != oldRight - oldLeft) post(::fit)
    }
    addTextChangedListener(object : TextWatcher {
        override fun afterTextChanged(s: Editable?) = fit()
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
    })
}
