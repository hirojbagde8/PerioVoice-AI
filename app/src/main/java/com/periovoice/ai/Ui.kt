package com.periovoice.ai

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.periovoice.core.Skin

/** Small building blocks in the current light theme. */
class Ui(val c: Context, val k: Skin) {
    private val density = c.resources.displayMetrics.density
    fun dp(v: Number) = Math.round(v.toFloat() * density)

    fun box(fill: Int, radius: Number = 12, stroke: Int = 0, sw: Number = 0) = GradientDrawable().apply { setColor(fill); setCornerRadius(dp(radius).toFloat()); if (stroke != 0) setStroke(dp(sw), stroke) }
    fun press(d: GradientDrawable) = RippleDrawable(ColorStateList.valueOf(0x22000000), d, null)

    fun text(s: CharSequence, size: Number = 16, color: Int = k.ink, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size.toFloat(); setTextColor(color); typeface = if (bold) Fonts.bold else Fonts.regular; setLineSpacing(0f, 1.08f)
    }
    fun head(s: String) = text(s, 19, bold = true).apply { setPadding(0, dp(22), 0, dp(6)); if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeadingCompat(this) }
    private fun isAccessibilityHeadingCompat(v: View) { try { View::class.java.getMethod("setAccessibilityHeading", Boolean::class.javaPrimitiveType).invoke(v, true) } catch (e: Exception) { } }
    fun note(s: String) = text(s, 14, k.mute)

    fun button(s: CharSequence, main: Boolean = true, size: Number = 16, go: () -> Unit) = text(s, size, if (main) k.onBrand else k.ink, true).apply {
        gravity = Gravity.CENTER; minHeight = dp(46); setPadding(dp(16), dp(6), dp(16), dp(6)); background = press(box(if (main) k.brand else k.soft)); isClickable = true; isFocusable = true
        setOnClickListener { go() }; setAccessibilityDelegate(AsButton)
    }

    object AsButton : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(host, info); info.className = "android.widget.Button" }
    }

    fun col(vararg v: View) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; v.forEach { addView(it, it.layoutParams ?: LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) } }
    fun row(vararg v: View) = LinearLayout(c).apply { setGravity(Gravity.CENTER_VERTICAL); v.forEach { addView(it) } }
    /** The app's tooth mark, with its voice bars in the theme colour. */
    fun logo(size: Number) = android.widget.FrameLayout(c).apply {
        for (id in intArrayOf(R.drawable.mark_tooth, R.drawable.mark_bars)) addView(android.widget.ImageView(c).apply { setImageResource(id); imageTintList = ColorStateList.valueOf(if (id == R.drawable.mark_bars) k.bars else k.mark) }, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }
    fun gap(h: Number) = View(c).apply { layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(h)) }

    /** Children share the width, a gap apart; they wrap into rows of [per]. */
    fun grid(per: Int, items: List<View>, space: Number = 8): LinearLayout = col().apply {
        items.chunked(per).forEachIndexed { n, r ->
            val line = LinearLayout(c)
            r.forEachIndexed { i, v -> line.addView(v, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (i > 0) leftMargin = dp(space) }) }
            repeat(per - r.size) { line.addView(LinearLayout(c), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { leftMargin = dp(space) }) }
            addView(line, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { if (n > 0) topMargin = dp(space) })
        }
    }

    fun page(content: LinearLayout): ScrollView = ScrollView(c).apply {
        isFillViewport = true
        setBackgroundColor(k.bg)
        val side = maxOf(dp(16), (resources.displayMetrics.widthPixels - dp(760)) / 2)
        content.setPadding(side, dp(18), side, dp(48)); addView(content, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    /** One choice out of a few. */
    fun <T> choice(options: List<Pair<T, String>>, now: T, size: Number = 15, pick: (T) -> Unit): LinearLayout = LinearLayout(c).apply {
        background = box(k.soft, 11); setPadding(dp(3), dp(3), dp(3), dp(3))
        val views = options.map { (v, l) -> text(l, size, k.ink, true).apply { gravity = Gravity.CENTER; minHeight = dp(40); setPadding(dp(8), dp(4), dp(8), dp(4)); isClickable = true; isFocusable = true; tag = v } }
        fun mark(sel: Any?) { views.forEach { val on = it.tag == sel; it.isSelected = on; it.background = if (on) box(0xFFFFFFFF.toInt(), 9) else null; it.setTextColor(if (on) k.brand else k.ink) } }
        views.forEach { v -> v.setOnClickListener { mark(v.tag); @Suppress("UNCHECKED_CAST") pick(v.tag as T) }; v.setAccessibilityDelegate(AsButton); addView(v, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)) }
        mark(now)
    }

    fun input(value: String, hint: String = "", type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines: Int = 1, changed: ((String) -> Unit)? = null) = EditText(c).apply {
        inputType = if (lines > 1) type or InputType.TYPE_TEXT_FLAG_MULTI_LINE else type
        setText(value); this.hint = hint; setHintTextColor(k.mute); setTextColor(k.ink); textSize = 16f; typeface = Fonts.regular; minHeight = dp(48); minLines = lines
        gravity = if (lines > 1) Gravity.TOP else Gravity.CENTER_VERTICAL
        background = box(0xFFFFFFFF.toInt(), 10, k.line, 1); setPadding(dp(12), dp(8), dp(12), dp(8))
        if (changed != null) addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = changed(s.toString())
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
        })
    }

    fun field(label: String, v: View): LinearLayout = col(note(label).apply { setPadding(0, dp(8), 0, dp(4)) }, v).apply { v.contentDescription = if (v is EditText) null else label; if (v is EditText) { v.id = View.generateViewId(); (getChildAt(0) as TextView).labelFor = v.id } }

    fun <T> pick(options: List<Pair<T, String>>, now: T, chosen: (T) -> Unit) = Spinner(c).apply {
        val rows = options.map { it.second }
        adapter = object : ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, rows) {
            override fun getView(p: Int, v: View?, g: ViewGroup) = style(super.getView(p, v, g), 0)
            override fun getDropDownView(p: Int, v: View?, g: ViewGroup) = style(super.getDropDownView(p, v, g), 48)
            private fun style(v: View, h: Int): View { (v as TextView).apply { textSize = 16f; typeface = Fonts.regular; setTextColor(k.ink); if (h > 0) { minHeight = dp(h); setPadding(dp(14), 0, dp(14), 0); gravity = Gravity.CENTER_VERTICAL } }; return v }
        }.apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        background = android.graphics.drawable.LayerDrawable(arrayOf(box(0xFFFFFFFF.toInt(), 10, k.line, 1), background)); minimumHeight = dp(48)
        val first = options.indexOfFirst { it.first == now }.coerceAtLeast(0)
        setSelection(first, false)
        var last = first
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(a: AdapterView<*>?, v: View?, p: Int, id: Long) { if (p != last) { last = p; chosen(options[p].first) } }
            override fun onNothingSelected(a: AdapterView<*>?) {}
        }
    }

    fun check(label: String, now: Boolean, changed: (Boolean) -> Unit) = CheckBox(c).apply {
        text = label; isChecked = now; textSize = 16f; typeface = Fonts.regular; setTextColor(k.ink); minHeight = dp(48); buttonTintList = ColorStateList.valueOf(k.brand); setPadding(dp(8), dp(6), 0, dp(6))
        setOnCheckedChangeListener { _, v -> changed(v) }
    }

    fun bullets(items: List<String>, dot: Int = k.brand) = col().apply {
        for (s in items) addView(LinearLayout(c).apply { setPadding(0, dp(4), 0, dp(4))
            addView(View(c).apply { background = box(dot, 4) }, LinearLayout.LayoutParams(dp(7), dp(7)).apply { topMargin = dp(8); rightMargin = dp(11) })
            addView(text(s), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) })
    }

    fun ask(title: String, body: String, ok: String, cancel: (() -> Unit)? = null, go: () -> Unit) {
        AlertDialog.Builder(c).setTitle(title).setMessage(body).setPositiveButton(ok) { _, _ -> go() }.setNegativeButton("Cancel") { _, _ -> cancel?.invoke() }.setOnCancelListener { cancel?.invoke() }.show().also(::tint)
    }

    /** A form. [save] returns an error to show, or null when it is finished. */
    fun form(title: String, body: View, ok: String, save: () -> String?) {
        val err = text("", 15, 0xFFB3231A.toInt(), true)
        val inside = col(body, err).apply { setPadding(dp(22), dp(8), dp(22), dp(8)) }
        val d = AlertDialog.Builder(c).setTitle(title).setView(ScrollView(c).apply { addView(inside) }).setPositiveButton(ok, null).setNegativeButton("Cancel", null).show()
        tint(d)
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { val e = save(); if (e == null) d.dismiss() else err.text = e }
    }

    private fun tint(d: AlertDialog) { for (b in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE)) d.getButton(b)?.setTextColor(k.brand) }
}
