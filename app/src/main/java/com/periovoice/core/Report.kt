package com.periovoice.core

private val MONTHS = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(" ")

/** "2026-08-14" as "14 Aug 2026"; anything else is returned unchanged. */
fun nice(date: String): String {
    val m = Regex("(\\d{4})-(\\d\\d)-(\\d\\d)").matchEntire(date) ?: return date
    val month = MONTHS.getOrNull(m.groupValues[2].toInt() - 1) ?: return date
    return "${m.groupValues[3].toInt()} $month ${m.groupValues[1]}"
}

/** Lays out the A4 report. One unit is one point. */
class Report(val p: Patient, val e: Exam, val before: Exam?, val clinic: String, val universal: Boolean, val skin: Skin,
             private val open: () -> Pen, private val close: () -> Unit) {
    private lateinit var pen: Pen
    private var y = 0f
    private var page = 0
    private val left = 32f
    private val right = W - 32f

    companion object { const val W = 595f; const val H = 842f
        const val NOTE = "Suggested classification for clinician review. It does not replace clinical judgement or radiographs." }

    private fun newPage() {
        if (page > 0) { foot(); close() }
        page++; pen = open(); y = 40f
        if (page > 1) {
            pen.text("${p.name}${if (p.code != "") " · ${p.code}" else ""}", left, y, 10f, skin.mute)
            pen.text(nice(e.date), right, y, 10f, skin.mute, 2); y += 22f
        }
    }

    private fun foot() {
        pen.line(left, H - 34, right, H - 34, skin.line, 0.6f)
        pen.text(NOTE, left, H - 21, 8f, skin.mute)
        pen.text("Page $page", right, H - 21, 8f, skin.mute, 2)
        pen.text("Made with HirojPerioChart AI by $MAKER", left, H - 11, 7f, skin.mute)
    }

    private fun need(h: Float) { if (y + h > H - 44) newPage() }

    private fun para(s: String, size: Float = 10.5f, color: Int = skin.ink, x: Float = left, bold: Boolean = false, max: Float = right) {
        for (para in s.split('\n')) {
            var line = ""
            for (word in para.split(' ')) {
                val next = if (line == "") word else "$line $word"
                if (pen.width(next, size, bold) > max - x && line != "") { need(size * 1.4f); pen.text(line, x, y, size, color, 0, bold); y += size * 1.4f; line = word } else line = next
            }
            need(size * 1.4f); pen.text(line, x, y, size, color, 0, bold); y += size * 1.4f
        }
    }

    private fun title(s: String) { need(44f); y += 14f; pen.text(s, left, y, 13f, skin.brand, 0, true); y += 18f }

    private fun bullets(items: List<String>) { for (s in items) { need(16f); pen.circle(left + 3, y - 3.5f, 1.8f, skin.brand); para(s, x = left + 12) ; y += 2f } }

    fun draw() {
        val s = Stats(e); val dx = Classifier.classify(e)
        newPage()
        pen.rect(0f, 0f, W, 62f, skin.soft)
        pen.text("Periodontal chart", left, 40f, 21f, skin.ink, 0, true)
        pen.text(if (clinic == "") "HirojPerioChart AI" else clinic, right, 32f, 11f, skin.ink, 2, true)
        pen.text("${e.type} · ${nice(e.date)}", right, 47f, 10f, skin.mute, 2)
        y = 82f
        val bits = listOf(p.name.ifEmpty { "Unnamed patient" }, if (p.code == "") "" else "ID ${p.code}",
            if (e.risk.age != NONE) "${e.risk.age} years" else "", p.sex, if (e.examiner == "") "" else "Examiner: ${e.examiner}").filter { it != "" }
        para(bits.joinToString("  ·  "), 11f, bold = true)
        y += 8f
        val nums = listOf("Teeth" to s.present.toString(), "Bleeding" to Stats.pct(s.bop), "Plaque" to Stats.pct(s.plaque), "Mean PD" to Stats.mm(s.meanPd),
            "Mean CAL" to Stats.mm(s.meanCal), "Sites ≥4 mm" to s.pd4.toString(), "Sites ≥6 mm" to s.pd6.toString())
        val cw = (right - left) / nums.size
        nums.forEachIndexed { i, (k, v) -> pen.text(v, left + i * cw, y + 8, 15f, skin.ink, 0, true); pen.text(k, left + i * cw, y + 20, 8.5f, skin.mute) }
        y += 32f
        val chart = Chart(); val scale = minOf((right - left) / chart.width, (H - 62 - y) / chart.height)
        chart.draw(Scaled(pen, left + (right - left - chart.width * scale) / 2, y, scale), e, skin, universal)
        y += chart.height * scale + 11f
        pen.text("${if (universal) "Universal" else "FDI"} numbers. Red dot: bleeding. Yellow: pus. Blue: plaque. Furcation: open I, half II, filled III. Lines every 2 mm. CAL = probing depth + recession.", left, y, 7.4f, skin.mute)

        newPage()
        y += 4f
        if (e.finalDx != "") { title("Diagnosis"); para(e.finalDx, 13f, bold = true); title("Suggested classification (2017 AAP/EFP)"); para(dx.title, 11f) }
        else { title("Suggested classification (2017 AAP/EFP)"); para(dx.title, 13f, bold = true) }
        y += 4f; bullets(dx.reasons)
        if (dx.checks.isNotEmpty()) { title("For the clinician to check"); bullets(dx.checks) }
        if (dx.gaps.isNotEmpty()) { title("Not recorded"); bullets(dx.gaps) }

        if (before != null) {
            val b = Stats(before)
            title("Change since ${nice(before.date)} (${before.type.lowercase()})")
            val cols = floatArrayOf(left, left + 200, left + 310, left + 420)
            fun line(a: String, x: String, z: String, d: String, bold: Boolean) { need(18f); listOf(a, x, z, d).forEachIndexed { i, t -> pen.text(t, cols[i], y, 10.5f, if (bold) skin.mute else skin.ink, 0, bold) }; y += 5f; pen.line(left, y, right, y, skin.line, 0.5f); y += 13f }
            fun diff(a: Int, z: Int, f: (Int) -> String): String = if (a == NONE || z == NONE) "–" else if (z == a) "no change" else (if (z > a) "+" else "−") + f(Math.abs(z - a))
            line("", nice(before.date), nice(e.date), "Change", true)
            line("Bleeding on probing", Stats.pct(b.bop), Stats.pct(s.bop), diff(b.bop, s.bop) { Stats.pct(it) }, false)
            line("Plaque", Stats.pct(b.plaque), Stats.pct(s.plaque), diff(b.plaque, s.plaque) { Stats.pct(it) }, false)
            line("Mean probing depth (mm)", Stats.mm(b.meanPd), Stats.mm(s.meanPd), diff(b.meanPd, s.meanPd) { Stats.mm(it) }, false)
            line("Mean CAL (mm)", Stats.mm(b.meanCal), Stats.mm(s.meanCal), diff(b.meanCal, s.meanCal) { Stats.mm(it) }, false)
            line("Sites 4 mm or more", "${b.pd4}", "${s.pd4}", diff(b.pd4, s.pd4) { "$it" }, false)
            line("Sites 6 mm or more", "${b.pd6}", "${s.pd6}", diff(b.pd6, s.pd6) { "$it" }, false)
        }

        val deep = e.teeth.values.filter { t -> t.status != Status.MISSING && t.pd.any { it >= 4 } }
        if (deep.isNotEmpty()) {
            title("Teeth with pockets of 4 mm or more")
            for (t in deep) {
                need(18f)
                pen.text(Teeth.label(t.fdi, universal), left, y, 10.5f, skin.ink, 0, true)
                val sites = (0..5).filter { t.pd[it] >= 4 }.joinToString(",  ") { i ->
                    arrayOf("mesio", "mid-", "disto")[i % 3] + Teeth.aspectName(t.fdi, i / 3) + " ${t.pd[i]}" + (if (t.bop[i]) " bleeding" else "") + (if (t.sup[i]) " pus" else "") }
                val more = ArrayList<String>()
                Teeth.furcations(t.fdi).filter { t.furc[it] > 0 }.forEach { more.add("furcation ${Teeth.FURC_NAMES[it]} ${arrayOf("", "I", "II", "III")[t.furc[it]]}") }
                if (t.mob > 0) more.add("mobility ${t.mob}")
                if (t.status == Status.IMPLANT) more.add("implant")
                para(sites + (if (more.isEmpty()) "" else ".  " + more.joinToString(", ")), 10f, x = left + 30)
                y += 3f
            }
        }
        if (e.notes != "") { title("Notes"); para(e.notes) }
        need(60f); y += 40f
        pen.line(right - 190, y, right, y, skin.ink, 0.7f); pen.text("Clinician's signature and date", right - 190, y + 12, 9f, skin.mute)
        foot(); close()
    }
}

/** Draws at an offset and scale. */
class Scaled(private val p: Pen, private val dx: Float, private val dy: Float, private val k: Float) : Pen {
    override fun rect(x: Float, y: Float, w: Float, h: Float, fill: Int, stroke: Int, sw: Float, r: Float) = p.rect(dx + x * k, dy + y * k, w * k, h * k, fill, stroke, sw * k, r * k)
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, w: Float) = p.line(dx + x1 * k, dy + y1 * k, dx + x2 * k, dy + y2 * k, color, w * k)
    override fun shape(s: Shape, fill: Int, stroke: Int, sw: Float, dash: Boolean) {
        val t = Shape(); t.ops.addAll(s.ops); s.v.forEachIndexed { i, v -> t.v.add((if (i % 2 == 0) dx else dy) + v * k) }
        p.shape(t, fill, stroke, sw * k, dash)
    }
    override fun circle(x: Float, y: Float, r: Float, fill: Int, stroke: Int, sw: Float) = p.circle(dx + x * k, dy + y * k, r * k, fill, stroke, sw * k)
    override fun text(s: String, x: Float, y: Float, size: Float, color: Int, align: Int, bold: Boolean) = p.text(s, dx + x * k, dy + y * k, size * k, color, align, bold)
    override fun width(s: String, size: Float, bold: Boolean) = p.width(s, size * k, bold) / k
}
