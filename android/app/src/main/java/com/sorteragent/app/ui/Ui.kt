package com.sorteragent.app.ui

import android.app.Activity
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView

/** Tiny code-only view builder so every screen stays in one readable Kotlin file. */
class Ui(val a: Activity) {
    private val d = a.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(20), dp(16), dp(32)) }
    val scroll = ScrollView(a).apply { addView(root); isFillViewport = true }
    private var target: LinearLayout = root

    fun show() { a.setContentView(scroll) }

    fun title(t: String) = TextView(a).apply { text = t; textSize = 22f; setTypeface(typeface, Typeface.BOLD); setPadding(0, 0, 0, dp(8)) }.also { target.addView(it) }
    fun h(t: String) = TextView(a).apply { text = t; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(6), 0, dp(4)) }.also { target.addView(it) }
    fun p(t: CharSequence, size: Float = 14f) = TextView(a).apply { text = t; textSize = size; setTextIsSelectable(true); setPadding(0, dp(2), 0, dp(6)) }.also { target.addView(it) }

    fun card(block: Ui.() -> Unit): MaterialCardView {
        val c = MaterialCardView(a).apply { radius = dp(14).toFloat(); cardElevation = dp(1).toFloat(); useCompatPadding = true }
        val inner = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        c.addView(inner); target.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val prev = target; target = inner; block(); target = prev
        return c
    }

    fun button(t: String, outlined: Boolean = false, onClick: () -> Unit): MaterialButton {
        val b = if (outlined) MaterialButton(a, null, com.google.android.material.R.attr.materialButtonOutlinedStyle) else MaterialButton(a)
        b.text = t; b.isAllCaps = false; b.setOnClickListener { onClick() }
        target.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return b
    }

    fun edit(hint: String, value: String, multi: Boolean = false, password: Boolean = false): EditText = EditText(a).apply {
        this.hint = hint; setText(value)
        inputType = when { password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            multi -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; else -> InputType.TYPE_CLASS_TEXT }
        if (multi) { minLines = 2; gravity = Gravity.TOP or Gravity.START }
    }.also { target.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }

    fun check(t: String, value: Boolean, onChange: ((Boolean) -> Unit)? = null) = CheckBox(a).apply {
        text = t; isChecked = value; onChange?.let { cb -> setOnCheckedChangeListener { _, v -> cb(v) } } }.also { target.addView(it) }

    /** Radio group; returns a getter for the selected key. */
    fun radios(options: List<Pair<String, String>>, selected: String): () -> String {
        val g = RadioGroup(a); val ids = HashMap<Int, String>()
        options.forEach { (k, label) -> val r = RadioButton(a).apply { text = label; id = View.generateViewId() }; ids[r.id] = k; g.addView(r); if (k == selected) r.isChecked = true }
        target.addView(g)
        return { ids[g.checkedRadioButtonId] ?: selected }
    }

    fun row(block: Ui.() -> Unit): LinearLayout {
        val l = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        target.addView(l); val prev = target; target = l; block(); target = prev; return l
    }

    fun number(value: Int, min: Int, max: Int) = NumberPicker(a).apply { minValue = min; maxValue = max; this.value = value; setFormatter { "%02d".format(it) } }
        .also { target.addView(it) }

    fun label(t: String) = TextView(a).apply { text = t; setPadding(dp(6), 0, dp(6), 0) }.also { target.addView(it) }
}
