package com.periovoice.ai

import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.periovoice.core.BUCCAL
import com.periovoice.core.Chart
import com.periovoice.core.Clinical
import com.periovoice.core.Kind
import com.periovoice.core.NONE
import com.periovoice.core.ORAL
import com.periovoice.core.Reply
import com.periovoice.core.Status
import com.periovoice.core.Teeth

/** The chart with manual entry and voice underneath (or beside it on a wide screen). */
class ChartScreen(private val a: MainActivity, private val wide: Boolean) {
    private val ui = a.ui
    private val k = a.skin
    private val exam = a.exam!!
    private val s = a.session!!
    private val white = 0xFFFFFFFF.toInt()
    private val site = arrayOf("Mesial", "Middle", "Distal")
    private val chart = ChartView(a, ::tapped)
    private var shift = false
    private var listening = false

    private val here = ui.text("", 23, bold = true)
    private val name = ui.text("", 13, k.mute)
    private val aspect = FrameLayout(a)

    private class Col(val box: LinearLayout, val label: TextView, val pd: TextView, val more: TextView, val flags: List<TextView>)
    private val cols = List(3) { column(it) }
    private val probe = key("Probe", true) { s.recMode = false; shift = false; update() }
    private val rec = key("Rec.", true) { s.recMode = true; shift = false; update() }
    private val plus = key("10 +", true) { shift = !shift; update() }
    private val undo = key("Undo", true) { reply(s.undoLast()); changed() }
    private val heard = ui.text("Tap the mic and say the readings, or use the keypad.", 15)
    private val answers = LinearLayout(a).apply { visibility = View.GONE
        addView(ui.button("Yes, enter it") { hear("yes", 100) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); addView(ui.button("No", false) { hear("no", 100) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ui.dp(8) }) }
    private val mic: ImageView = ImageView(a).apply { setImageResource(R.drawable.mic); scaleType = ImageView.ScaleType.CENTER; background = ui.press(ui.box(k.brand, 32)); contentDescription = "Start listening"; isFocusable = true; setAccessibilityDelegate(Ui.AsButton); setOnClickListener { if (listening) stop("Mic off.") else start() } }

    fun view(): View {
        chart.show(exam, s, k, a.prefs.universal)
        val arrow = { t: String, d: String, go: () -> Unit -> ui.button(t, false, 22, go).apply { contentDescription = d; setPadding(0, 0, 0, 0) } }
        val title = ui.col(here, name)
        val where = ui.row().apply {
            addView(arrow("‹", "Previous surface") { s.move(-1); moved() }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(46)))
            addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ui.dp(8) })
            addView(aspect, LinearLayout.LayoutParams(ui.dp(152), WRAP_CONTENT).apply { rightMargin = ui.dp(6) })
            addView(arrow("›", "Next surface") { s.move(1); moved() }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(46)))
        }
        fun digit(n: Int) = key(n.toString(), false) { number(n) }
        val pad = ui.grid(7, listOf<View>(probe) + (1..5).map { digit(it) } + plus + rec + listOf(6, 7, 8, 9, 0).map { digit(it) } + undo, 5)
        heard.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE)
        val talk = ui.row().apply { addView(mic, LinearLayout.LayoutParams(ui.dp(60), ui.dp(60))); addView(ui.col(heard, answers), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ui.dp(12) }) }
        val extra = ui.grid(2, listOf(ui.button("Tooth details", false, 15) { details() }, ui.button("Voice commands", false, 15) { commands() }))
        val panel = ui.col(where, ui.gap(8), ui.grid(3, cols.map { it.box }), ui.gap(8), pad, ui.gap(8), talk, ui.gap(8), extra).apply { setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(10)) }
        val scroll = object : ScrollView(a) {
            // On a phone the chart always keeps at least 38% of the height.
            override fun onMeasure(w: Int, h: Int) { val full = MeasureSpec.getSize(h); super.onMeasure(w, if (wide) h else MeasureSpec.makeMeasureSpec((full * 0.62f).toInt(), MeasureSpec.AT_MOST)) }
        }.apply { setBackgroundColor(k.tint); addView(panel) }
        update()
        return LinearLayout(a).apply {
            if (wide) { addView(chart, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)); addView(scroll, LinearLayout.LayoutParams(ui.dp(380), MATCH_PARENT)) }
            else { orientation = LinearLayout.VERTICAL; addView(chart, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        }
    }

    private fun key(t: String, small: Boolean, go: () -> Unit) = ui.text(t, if (small) 14 else 20, bold = true).apply { gravity = Gravity.CENTER; minHeight = ui.dp(44); maxLines = 1; isClickable = true; isFocusable = true; setAccessibilityDelegate(Ui.AsButton)
        background = ui.press(if (small) ui.box(k.soft, 10) else ui.box(white, 10, k.line, 1)); setOnClickListener { go() } }

    private fun column(n: Int): Col {
        val label = ui.note("").apply { gravity = Gravity.CENTER }
        val pd = ui.text("–", 27, bold = true).apply { gravity = Gravity.CENTER; minWidth = ui.dp(46); includeFontPadding = false; setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2)) }
        val more = ui.text("", 13).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        val flags = listOf("Bl", "Pus", "Pl").mapIndexed { f, t -> ui.text(t, 13, k.mute, true).apply { gravity = Gravity.CENTER; minHeight = ui.dp(38); isClickable = true; isFocusable = true; setAccessibilityDelegate(Ui.AsButton); setOnClickListener { flag(f, s.order()[n]) } } }
        val box = ui.col(label).apply { addView(pd, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL }); addView(more); addView(ui.grid(3, flags, 4).apply { setPadding(0, ui.dp(4), 0, 0) })
            setPadding(ui.dp(5), ui.dp(4), ui.dp(5), ui.dp(5)); isClickable = true; isFocusable = true; setOnClickListener { s.select(s.tooth, s.aspect, n); update() } }
        return Col(box, label, pd, more, flags)
    }

    // ---- Showing the state ----

    private fun update() {
        val f = s.tooth; val t = exam.t(f)
        here.text = Teeth.label(f, a.prefs.universal) + when (t.status) { Status.MISSING -> "  missing"; Status.IMPLANT -> "  implant"; else -> "" }
        name.text = Teeth.name(f)
        aspect.removeAllViews()
        aspect.addView(ui.choice(listOf(BUCCAL to "Buccal", ORAL to if (Teeth.isUpper(f)) "Palatal" else "Lingual"), s.aspect) { s.select(f, it); moved() })
        s.order().forEachIndexed { n, p ->
            val i = s.aspect * 3 + p; val v = t.pd[i]; val r = t.rec[i]; val c = t.cal(i); val col = cols[n]
            fun show(x: Int) = if (x == NONE) "–" else x.toString().replace("-", "−")
            col.label.text = site[p]; col.pd.text = show(v); col.more.text = "Rec ${show(r)} · CAL ${show(c)}"
            col.pd.setTextColor(if (v >= 6) Clinical.RED else if (v >= 4) Clinical.AMBER else k.ink)
            col.pd.background = if (v >= 6) ui.box(Clinical.RED_BG, 9) else if (v >= 4) ui.box(Clinical.AMBER_BG, 9) else null
            col.box.background = if (n == s.slot) ui.box(white, 12, k.brand, 2.5) else ui.box(white, 12, k.line, 1)
            col.box.contentDescription = "${site[p]}: probing ${if (v == NONE) "not recorded" else v}, recession ${if (r == NONE) "not recorded" else r}"
            listOf(t.bop, t.sup, t.plq).forEachIndexed { x, on -> val b = col.flags[x]
                b.background = ui.box(if (on[i]) intArrayOf(Clinical.BLOOD, Clinical.PUS, Clinical.PLAQUE)[x] else k.soft, 9); b.setTextColor(if (!on[i]) k.mute else if (x == 1) 0xFF2B1C00.toInt() else white)
                b.contentDescription = "${arrayOf("Bleeding", "Pus", "Plaque")[x]}, ${site[p].lowercase()}, ${if (on[i]) "yes" else "no"}" }
        }
        fun mode(v: TextView, on: Boolean) { v.background = ui.press(ui.box(if (on) k.brand else k.soft, 10)); v.setTextColor(if (on) k.onBrand else k.ink); v.isSelected = on }
        mode(probe, !s.recMode); mode(rec, s.recMode); mode(plus, shift)
        plus.text = if (s.recMode) "Minus" else "10 +"
        undo.alpha = if (s.canUndo) 1f else 0.45f
        chart.refresh()
    }

    private fun moved() { update(); chart.reveal() }
    private fun changed(move: Boolean = true) { a.changed(); update(); if (move) chart.reveal() }

    // ---- Manual entry ----

    private fun number(n: Int) {
        val r = if (shift && s.recMode) s.signedKey(-n) else s.key(if (shift) 10 + n else n)
        shift = false; reply(r); changed()
    }

    private fun flag(kind: Int, p: Int) {
        val t = exam.t(s.tooth); if (t.status == Status.MISSING) return
        val i = s.aspect * 3 + p; val list = arrayOf(t.bop, t.sup, t.plq)[kind]
        s.edit { list[i] = !list[i] }; changed(false)
    }

    private fun tapped(h: Chart.Hit) {
        val asp = if (h.row == Chart.Row.NUM) s.aspect else h.aspect
        s.select(h.tooth, asp, 0)
        if (h.row != Chart.Row.NUM) s.select(h.tooth, asp, s.order().indexOf(h.slot))
        if (h.row == Chart.Row.REC) s.recMode = true else if (h.row == Chart.Row.PD) s.recMode = false
        if (h.row == Chart.Row.BOP) flag(0, h.slot) else if (h.row == Chart.Row.PLQ) flag(2, h.slot) else update()
    }

    private fun details() {
        val f = s.tooth; val t = exam.t(f)
        val numbers = { max: Int -> listOf(NONE to "Not recorded") + (0..max).map { it to it.toString() } }
        var status = t.status; var mob = t.mob; var ktw = t.ktw; var out = t.calExcluded; val furc = t.furc.copyOf()
        val body = ui.col(ui.field("Status", ui.pick(listOf(Status.PRESENT to "Present", Status.MISSING to "Missing", Status.IMPLANT to "Implant"), status) { status = it }),
            ui.field("Mobility (Miller)", ui.pick(numbers(3), mob) { mob = it }), ui.field("Keratinised tissue, mm", ui.pick(numbers(12), ktw) { ktw = it }))
        for (e in Teeth.furcations(f)) body.addView(ui.field("Furcation, ${Teeth.FURC_NAMES[e]} (Hamp)", ui.pick(listOf(NONE to "Not recorded", 0 to "0", 1 to "I", 2 to "II", 3 to "III"), furc[e]) { furc[e] = it }))
        body.addView(ui.check("Attachment loss here has another cause (trauma, caries, root fracture, third molar). Leave it out of staging.", out) { out = it })
        ui.form("Tooth ${Teeth.label(f, a.prefs.universal)}", body, "Save") {
            val save = { s.edit { if (status == Status.MISSING) t.clear() else { t.mob = mob; t.ktw = ktw; t.calExcluded = out; furc.copyInto(t.furc); if (status == Status.IMPLANT) t.furc.fill(NONE) }; t.status = status }; changed(false) }
            if (status == Status.MISSING && t.hasData && t.status != Status.MISSING) ui.ask("Mark this tooth missing?", "Its readings will be erased. You can still undo it.", "Mark missing") { save() } else save()
            null
        }
    }

    private fun commands() {
        val list = listOf("three two four" to "Three readings, then moves on", "tooth one six" to "Go to tooth 16", "buccal, palatal, lingual" to "Choose the surface", "recession two one two" to "Recession for the last surface",
            "recession minus one zero one" to "Minus: margin above the CEJ", "recession / pocket" to "Switch what plain numbers mean", "bleeding mesial distal" to "Mark sites, or just “bleeding” for all three", "pus distal, plaque all" to "Mark pus or plaque",
            "clear bleeding" to "Remove marks", "furcation two" to "Add mesial or distal when needed", "mobility one, width four" to "Mobility; keratinised tissue", "missing, implant" to "Status of the current tooth",
            "correction distal five" to "Fix one site", "next, back, skip, undo, repeat" to "Move around", "yes, no, stop" to "Answer, or pause the mic")
        val body = ui.col(ui.note("If a word is not picked up, these mean the same: facial or cheek for buccal, palate or tongue for the inner side, fork for furcation, number for tooth."))
        for ((x, y) in list) body.addView(ui.col(ui.text(x, 16, bold = true), ui.note(y)).apply { setPadding(0, ui.dp(10), 0, 0) })
        ui.form("Voice commands", body, "Done") { null }
    }

    // ---- Voice ----

    private fun reply(r: Reply) {
        if (r.kind == Kind.NONE) return
        heard.text = r.say.replace(" -", " −")
        heard.setTextColor(if (r.kind == Kind.ERROR) 0xFFB3231A.toInt() else if (r.kind == Kind.ASK) Clinical.AMBER else k.ink)
        answers.visibility = if (r.kind == Kind.ASK) View.VISIBLE else View.GONE
        if (!listening) return
        val m = a.prefs.readback; val problem = r.kind == Kind.ASK || r.kind == Kind.ERROR
        if (problem || m == "full" || m == "short" || m == "alerts" && r.kind == Kind.INFO) a.speaker?.say(if (m == "short" && r.kind == Kind.OK) r.brief else r.say, a.prefs.rate)
    }

    private fun hear(text: String, sure: Int) {
        val r = s.hear(text, sure)
        if (r.kind == Kind.STOP) { stop("Paused."); return }
        reply(r)
        if (r.kind == Kind.OK || r.kind == Kind.INFO) changed() else update()
    }

    private fun start() = a.withMic {
        heard.setTextColor(k.ink); heard.text = "Getting the mic ready. The first time takes a few seconds."
        a.speaker = a.speaker ?: Speaker(a) { on -> a.voice?.pause(on) }
        val v = a.voice ?: Listener(a).also { a.voice = it }
        v.stop()
        v.partial = { p -> if (listening) { heard.setTextColor(k.mute); heard.text = "… $p" } }
        v.heard = { t, c -> if (listening) hear(t, c) }
        v.failed = { m -> stop(m); heard.setTextColor(0xFFB3231A.toInt()) }
        v.start {
            listening = true; a.screenOn(true); mic.contentDescription = "Stop listening"
            mic.background = ui.press(ui.box(Clinical.BLOOD, 32, k.soft, 5))
            heard.text = "Listening on this phone. Start with ${Teeth.label(s.tooth, a.prefs.universal)} ${Teeth.aspectName(s.tooth, s.aspect)}."
        }
    }

    fun stop(message: String? = null) {
        a.voice?.stop(); a.speaker?.quiet(); listening = false; a.screenOn(false)
        mic.background = ui.press(ui.box(k.brand, 32)); mic.contentDescription = "Start listening"
        if (message != null) { heard.setTextColor(k.ink); heard.text = message }
    }

}
