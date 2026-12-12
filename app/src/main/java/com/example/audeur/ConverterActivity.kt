package com.example.audeur

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale

class ConverterActivity : Activity() {
    private var rate = 1.65 // dólares australianos por 1 €
    private lateinit var input: EditText
    private lateinit var out: TextView
    private lateinit var rateTxt: TextView
    private val nf: NumberFormat = NumberFormat.getInstance(Locale("es", "ES")).apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(R.layout.activity_converter)
        if (Build.VERSION.SDK_INT >= 31) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.also { it.blurBehindRadius = 40 }
        }
        input = findViewById(R.id.input)
        out = findViewById(R.id.out)
        rateTxt = findViewById(R.id.rateTxt)
        findViewById<View>(R.id.root).setOnClickListener { finish() }

        val prefs = getSharedPreferences("p", MODE_PRIVATE)
        rate = prefs.getFloat("rate", 1.65f).toDouble()
        refresh()

        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = refresh()
            override fun beforeTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, c: Int, d: Int) {}
        })
        input.requestFocus()
        input.post {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0)
        }

        Thread {
            try {
                val c = URL("https://api.frankfurter.dev/v1/latest?base=EUR&symbols=AUD")
                    .openConnection() as HttpURLConnection
                c.connectTimeout = 4000; c.readTimeout = 4000
                val r = JSONObject(c.inputStream.bufferedReader().readText())
                    .getJSONObject("rates").getDouble("AUD")
                prefs.edit().putFloat("rate", r.toFloat()).apply()
                runOnUiThread { rate = r; refresh() }
            } catch (_: Exception) { /* se queda el último cambio guardado */ }
        }.start()
    }

    private fun refresh() {
        val a = input.text.toString().replace(',', '.').toDoubleOrNull() ?: 0.0
        out.text = nf.format(a / rate)
        rateTxt.text = "1 € = ${nf.format(rate)} A$"
    }
}
