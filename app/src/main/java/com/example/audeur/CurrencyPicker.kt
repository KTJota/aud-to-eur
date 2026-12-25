package com.example.audeur

import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import java.util.Locale

/** The list of currencies, which takes the card's place while one is chosen. */
class CurrencyPicker(private val view: View, private val locale: Locale) {

    private val search: EditText = view.findViewById(R.id.search)
    private val list: ListView = view.findViewById(R.id.currencies)
    private var shown = emptyList<String>()
    private var current = ""
    private var recent = emptyList<String>()
    private var choose: (String) -> Unit = {}
    private var back: () -> Unit = {}

    val isOpen get() = view.visibility == View.VISIBLE

    private val rows = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, reused: View?, parent: ViewGroup): View {
            val row = reused
                ?: LayoutInflater.from(parent.context).inflate(R.layout.currency_row, parent, false)
            val code = shown[position]
            row.findViewById<TextView>(R.id.rowCode).text = code
            row.findViewById<TextView>(R.id.rowName).text = Currencies.name(code, locale)
            row.findViewById<View>(R.id.rowCheck).visibility =
                if (code == current) View.VISIBLE else View.GONE
            row.isActivated = code == current
            return row
        }
    }

    init {
        list.adapter = rows
        list.emptyView = view.findViewById(R.id.nothingFound)
        list.setOnItemClickListener { _, _, position, _ -> choose(shown[position]) }
        view.findViewById<View>(R.id.pickerBack).setOnClickListener { back() }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = filter()
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        })
        // «Search» on the keyboard takes the first one, if anything was typed.
        search.setOnEditorActionListener { _, _, _ ->
            if (search.text.isNotBlank()) shown.firstOrNull()?.let(choose)
            true
        }
        search.setOnClickListener {
            it.context.getSystemService(InputMethodManager::class.java).showSoftInput(it, 0)
        }
    }

    fun open(current: String, recent: List<String>, onBack: () -> Unit, onChoose: (String) -> Unit) {
        this.current = current
        this.recent = recent
        back = onBack
        choose = onChoose
        search.setText("")
        filter()
        view.visibility = View.VISIBLE
    }

    fun close() {
        view.visibility = View.GONE
    }

    private fun filter() {
        shown = Currencies.search(search.text.toString(), locale, recent)
        rows.notifyDataSetChanged()
        list.setSelection(0)
    }
}
