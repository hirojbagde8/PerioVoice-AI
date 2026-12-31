package com.periovoice.ai

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.SeekBar
import android.widget.LinearLayout
import android.widget.TextView
import com.periovoice.core.Backup
import com.periovoice.core.Classifier
import com.periovoice.core.MAKER
import com.periovoice.core.NONE
import com.periovoice.core.Patient
import com.periovoice.core.Report
import com.periovoice.core.Sample
import com.periovoice.core.Skin
import com.periovoice.core.Stats
import com.periovoice.core.nice
import java.util.Calendar
import java.util.UUID

class PatientsScreen(private val a: MainActivity) {
    private val ui = a.ui
    private val list = ui.col()
    private var query = ""

    fun view(): View {
        val top = ui.row(ui.text("Patients", 30, bold = true)).apply { (getChildAt(0).layoutParams as LinearLayout.LayoutParams).apply { width = 0; weight = 1f }; addView(ui.button("New patient") { edit(null) }) }
        val search = ui.input("", "Search by name or ID") { query = it; fill() }
        fill()
        return ui.page(ui.col(top, ui.gap(12), search, ui.gap(8), list, ui.note("HirojPerioChart AI, made by $MAKER").apply { setPadding(0, ui.dp(28), 0, 0) }))
    }

    private fun fill() {
        list.removeAllViews()
        val all = a.store.patients()
        val shown = all.filter { query.trim().lowercase() in "${it.name} ${it.code}".lowercase() }
        if (all.isEmpty()) {
            list.addView(ui.text("No patients yet. Add one to start charting, or look around with made-up readings.").apply { setPadding(0, ui.dp(18), 0, ui.dp(12)) })
            list.addView(ui.button("Add a sample patient", false) {
                a.store.save(Sample.patient()); Sample.exams(Calendar.getInstance().get(Calendar.YEAR) - 1).forEach { a.store.save(it) }; fill()
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        } else if (shown.isEmpty()) list.addView(ui.text("No patient matches that search.").apply { setPadding(0, ui.dp(18), 0, 0) })
        for (p in shown) list.addView(card(p))
    }

    private fun card(p: Patient): View {
        val about = listOf(p.code, p.sex, if (p.birthYear == NONE) "" else "born ${p.birthYear}", if (p.id == "sample") "made-up readings" else "").filter { it != "" }.joinToString(", ")
        val head = ui.row(ui.col(ui.text(p.name, 19, bold = true), ui.note(about))).apply { (getChildAt(0).layoutParams as LinearLayout.LayoutParams).apply { width = 0; weight = 1f }
            addView(cross("Delete ${p.name}") { ui.ask("Delete ${p.name}?", "This removes the patient and all their charts from this phone. It cannot be undone.", "Delete") { a.flush(); a.store.deletePatient(p.id); if (a.patient?.id == p.id) { a.close(); a.title() }; fill() } }) }
        val box = ui.col(head, ui.gap(8), ui.grid(2, listOf(ui.button("New chart", false) { a.newVisit(p) }, ui.button("Edit", false) { edit(p) })))
        for (v in a.store.visits(p.id)) {
            val current = v.id == a.exam?.id
            val words = if (v.probed == 0) "Not started" else "Bleeding ${Stats.pct(v.bop)}, ${v.pd4} sites 4 mm or more"
            box.addView(ui.row(ui.col(ui.text("${nice(v.date)}  ${v.type}", 16, bold = true), ui.note(words))).apply {
                (getChildAt(0).layoutParams as LinearLayout.LayoutParams).apply { width = 0; weight = 1f }
                background = ui.press(ui.box(if (current) a.skin.soft else a.skin.tint)); setPadding(ui.dp(14), ui.dp(6), ui.dp(4), ui.dp(6)); minimumHeight = ui.dp(56); isFocusable = true; setOnClickListener { a.open(p, v.id) }
                addView(cross("Delete the chart of ${nice(v.date)}") { ui.ask("Delete this chart?", "The readings of ${nice(v.date)} will be removed from this phone. It cannot be undone.", "Delete") { a.flush(); a.store.deleteExam(v.id); if (current) { a.close(); a.title() }; fill() } })
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = ui.dp(8) })
        }
        return box.apply { setPadding(0, ui.dp(16), 0, ui.dp(16)) }
    }

    private fun cross(label: String, go: () -> Unit) = ui.text("✕", 18, a.skin.mute).apply { gravity = Gravity.CENTER; contentDescription = label; isClickable = true; isFocusable = true; layoutParams = LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)); setAccessibilityDelegate(Ui.AsButton); setOnClickListener { go() } }

    private fun edit(old: Patient?) {
        val p = old ?: Patient(UUID.randomUUID().toString())
        val words = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val name = ui.input(p.name, type = words); val code = ui.input(p.code, type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val year = ui.input(if (p.birthYear == NONE) "" else p.birthYear.toString(), type = InputType.TYPE_CLASS_NUMBER); var sex = p.sex
        val phone = ui.input(p.phone, type = InputType.TYPE_CLASS_PHONE); val medical = ui.input(p.medical, lines = 2)
        val body = ui.col(ui.field("Name", name), ui.field("Patient ID", code), ui.field("Birth year", year), ui.field("Sex", ui.pick(listOf("" to "Not given", "Female" to "Female", "Male" to "Male", "Other" to "Other"), sex) { sex = it }), ui.field("Phone", phone), ui.field("Medical history", medical))
        ui.form(if (old == null) "New patient" else "Edit patient", body, if (old == null) "Save and chart" else "Save") {
            val y = year.text.toString().trim(); val now = Calendar.getInstance().get(Calendar.YEAR)
            if (name.text.isBlank()) "Enter a name."
            else if (y != "" && (y.toIntOrNull() ?: 0) !in 1900..now) "Enter a birth year from 1900 to $now."
            else {
                p.name = name.text.toString().trim(); p.code = code.text.toString().trim(); p.birthYear = y.toIntOrNull() ?: NONE; p.sex = sex; p.phone = phone.text.toString().trim(); p.medical = medical.text.toString().trim()
                a.store.save(p)
                if (old == null) a.newVisit(p) else { if (a.patient?.id == p.id) { a.patient = p; a.title() }; fill() }
                null
            }
        }
    }
}

class SummaryScreen(private val a: MainActivity) {
    private val ui = a.ui
    private val e = a.exam!!
    private val verdict = ui.col()
    private val why = ui.col()
    private val change = ui.col()

    fun view(): View {
        a.flush()
        val r = e.risk
        val side = maxOf(ui.dp(16), (a.resources.displayMetrics.widthPixels - ui.dp(760)) / 2)
        verdict.apply { setBackgroundColor(a.skin.soft); setPadding(side, ui.dp(22), side, ui.dp(22)) }
        val hb = ui.field("HbA1c, %", ui.input(if (r.hba1c == NONE) "" else "${r.hba1c / 10}.${r.hba1c % 10}", "For example 7.2", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL) { t -> val v = t.toDoubleOrNull(); r.hba1c = if (v == null || v < 3 || v > 20) NONE else Math.round(v * 10).toInt(); again() }).apply { visibility = if (r.diabetes) View.VISIBLE else View.GONE }
        fun number(label: String, now: Int, max: Int, set: (Int) -> Unit) = ui.field(label, ui.input(if (now == NONE) "" else now.toString(), type = InputType.TYPE_CLASS_NUMBER) { set(it.toIntOrNull()?.takeIf { v -> v in 0..max } ?: NONE); again() })
        val finalDx = ui.input(e.finalDx, "Leave empty to show only the suggestion", lines = 2) { e.finalDx = it; a.changed() }
        val rest = ui.col(why, ui.head("Case details that set stage and grade"),
            ui.grid(2, listOf(number("Age", r.age, 120) { r.age = it }, number("Worst bone loss, % of root", r.rbl, 100) { r.rbl = it }, number("Teeth lost to periodontitis", r.lost, 32) { r.lost = it }, number("Cigarettes a day", r.cigs, 200) { r.cigs = it })),
            ui.field("Bone or attachment loss over 5 years", ui.pick(listOf(0 to "Not known", 1 to "None", 2 to "Under 2 mm", 3 to "2 mm or more"), r.progress) { r.progress = it; again() }),
            ui.field("Ridge defect", ui.pick(listOf(0 to "None", 1 to "Moderate", 2 to "Severe"), r.ridge) { r.ridge = it; again() }), ui.gap(8),
            ui.check("Diabetes", r.diabetes) { r.diabetes = it; hb.visibility = if (it) View.VISIBLE else View.GONE; again() }, hb,
            ui.check("Vertical bone loss of 3 mm or more", r.vertical) { r.vertical = it; again() },
            ui.check("Needs complex rehabilitation: lost chewing function, secondary occlusal trauma, bite collapse, drifting or flaring", r.rehab) { r.rehab = it; again() },
            ui.check("Already treated for periodontitis", r.treated) { r.treated = it; again() },
            change, ui.head("Your diagnosis and notes"), ui.field("Final diagnosis", finalDx), ui.gap(8), ui.button("Use the suggestion", false) { finalDx.setText(Classifier.classify(e).title) },
            ui.field("Visit", ui.pick(listOf("Baseline", "Re-evaluation", "Maintenance").map { it to it }, e.type) { e.type = it; a.changed(); a.title() }),
            ui.field("Examiner", ui.input(e.examiner) { e.examiner = it; a.changed() }), ui.field("Notes", ui.input(e.notes, lines = 4) { e.notes = it; a.changed() }),
            ui.head("Report"), ui.grid(2, listOf(ui.button("Share PDF") { file(true, true) }, ui.button("Save PDF", false) { file(true, false) }, ui.button("Share Excel", false) { file(false, true) }, ui.button("Save Excel", false) { file(false, false) })),
            ui.gap(12), ui.note("${Report.NOTE} Shared and saved files are not encrypted.")).apply { setPadding(side, ui.dp(8), side, ui.dp(48)) }
        fill()
        return android.widget.ScrollView(a).apply { addView(ui.col(verdict, rest)) }
    }

    private fun again() { a.changed(); fill() }

    private fun fill() {
        val s = Stats(e); val d = Classifier.classify(e)
        verdict.removeAllViews(); why.removeAllViews(); change.removeAllViews()
        verdict.addView(ui.text("Suggested, 2017 AAP/EFP classification", 14)); verdict.addView(ui.text(d.title, 29, bold = true).apply { setPadding(0, ui.dp(8), 0, ui.dp(16)); setLineSpacing(0f, 1f) })
        val nums = listOf("Teeth" to "${s.present}", "Bleeding" to Stats.pct(s.bop), "Plaque" to Stats.pct(s.plaque), "Mean PD, mm" to Stats.mm(s.meanPd), "Mean CAL, mm" to Stats.mm(s.meanCal), "Sites 4 mm+" to "${s.pd4}", "Sites 6 mm+" to "${s.pd6}")
        verdict.addView(ui.grid(if (a.resources.configuration.screenWidthDp >= 700) 7 else 3, nums.map { (k, v) -> ui.col(ui.text(v, 26, bold = true), ui.text(k, 14, a.skin.mute)) }, 10))
        why.addView(ui.head("Why")); why.addView(ui.bullets(d.reasons))
        if (d.checks.isNotEmpty()) { why.addView(ui.head("For you to check")); why.addView(ui.bullets(d.checks, 0xFFE3A008.toInt())) }
        if (d.gaps.isNotEmpty()) { why.addView(ui.head("Not recorded")); why.addView(ui.bullets(d.gaps, 0xFFE3A008.toInt())) }
        val before = a.store.before(e) ?: return
        val b = Stats(before)
        change.addView(ui.head("Change since ${nice(before.date)}"))
        fun line(vararg t: String, bold: Boolean = false) = change.addView(LinearLayout(a).apply { setPadding(0, ui.dp(8), 0, ui.dp(8)); t.forEachIndexed { i, x -> addView(ui.text(x, 15, if (bold) a.skin.mute else a.skin.ink, bold).apply { if (i > 0) gravity = Gravity.END }, LinearLayout.LayoutParams(0, WRAP_CONTENT, if (i == 0) 2.2f else 1f)) } })
        fun diff(x: Int, y: Int, f: (Int) -> String) = if (x == NONE || y == NONE) "–" else if (x == y) "same" else (if (y > x) "+" else "−") + f(Math.abs(y - x))
        line("", "Then", "Now", "Change", bold = true)
        line("Bleeding on probing", Stats.pct(b.bop), Stats.pct(s.bop), diff(b.bop, s.bop) { Stats.pct(it) }); line("Plaque", Stats.pct(b.plaque), Stats.pct(s.plaque), diff(b.plaque, s.plaque) { Stats.pct(it) })
        line("Mean probing depth", Stats.mm(b.meanPd), Stats.mm(s.meanPd), diff(b.meanPd, s.meanPd) { Stats.mm(it) }); line("Mean CAL", Stats.mm(b.meanCal), Stats.mm(s.meanCal), diff(b.meanCal, s.meanCal) { Stats.mm(it) })
        line("Sites 4 mm or more", "${b.pd4}", "${s.pd4}", diff(b.pd4, s.pd4) { "$it" }); line("Sites 6 mm or more", "${b.pd6}", "${s.pd6}", diff(b.pd6, s.pd6) { "$it" })
    }

    private fun file(pdf: Boolean, share: Boolean) {
        a.flush(); val p = a.patient ?: return
        try {
            val data = if (pdf) Documents.pdf(p, e, a.store.before(e), a.prefs.clinic, a.prefs.universal, a.paper) else Documents.xlsx(p, e, a.prefs.universal)
            val name = Documents.name(p, e, if (pdf) "pdf" else "xlsx"); val type = if (pdf) Documents.PDF else Documents.XLSX
            if (share) Documents.share(a, name, type, data) else a.saveAs(name, type, data)
        } catch (x: Exception) { a.toast("The report could not be made: ${x.message}") }
    }
}

class SettingsScreen(private val a: MainActivity) {
    private val ui = a.ui
    private val p = a.prefs

    private fun split(x: Int, y: Int) = LayerDrawable(arrayOf(ui.box(y, 10), InsetDrawable(ui.box(x, 10), 0, 0, ui.dp(28), 0)))

    /** Redraws in the new colours and stays at the same place on the page. */
    private fun again() { val y = scroll?.scrollY ?: 0; a.render(y) }
    private var scroll: android.widget.ScrollView? = null

    fun view(from: Int = 0): View {
        fun options(f: () -> Unit) { f(); a.session?.let { p.apply(it.opt) } }
        val swatch = { id: String, name: String, brand: Int, soft: Int, go: () -> Unit -> val on = p.theme == id
            ui.col(View(a).apply { background = split(brand, soft); layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(40)) }, ui.text(name, 14, bold = true).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, ui.dp(5), 0, 0) }).apply {
                background = ui.box(Skin.WHITE, 14, if (on) brand else a.skin.line, if (on) 2.5 else 1); setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(7)); isSelected = on; isFocusable = true; contentDescription = "$name theme"; setAccessibilityDelegate(Ui.AsButton); setOnClickListener { go() } } }
        val mine = Skin.own(p.hue, p.depth)
        val themes = ui.col(ui.grid(4, Skin.ALL.map { k -> swatch(k.id, k.name, k.brand, k.soft) { p.theme = k.id; again() } }), ui.gap(8), swatch("own", "My own colour", mine.brand, mine.soft) { p.theme = "own"; again() })
        if (p.theme == "own") {
            val look = View(a).apply { background = split(mine.brand, mine.soft); layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(28)) }
            val slider = SeekBar(a).apply { max = 359; progress = p.hue; contentDescription = "Colour"; setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12)); splitTrack = false
                progressDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, IntArray(13) { Skin.own((it * 30).coerceAtMost(359), 0).brand }).apply { setCornerRadius(ui.dp(6).toFloat()); setSize(-1, ui.dp(12)) }
                thumb = GradientDrawable().apply { shape = GradientDrawable.OVAL; setSize(ui.dp(30), ui.dp(30)); setColor(Skin.WHITE); setStroke(ui.dp(4), a.skin.ink) }; thumbOffset = 0
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: SeekBar?, v: Int, byUser: Boolean) { val k = Skin.own(v, p.depth); look.background = split(k.brand, k.soft); if (byUser) p.hue = v }
                    override fun onStartTrackingTouch(b: SeekBar?) {}
                    override fun onStopTrackingTouch(b: SeekBar?) { again() }
                }) }
            for (v in listOf(ui.text("Slide to pick a colour").apply { setPadding(0, ui.dp(14), 0, ui.dp(2)) }, slider, look, ui.gap(10), ui.choice(listOf(0 to "Softer", 1 to "Normal", 2 to "Deeper"), p.depth) { p.depth = it; again() })) themes.addView(v)
        }
        for (v in listOf(ui.text("Header").apply { setPadding(0, ui.dp(14), 0, ui.dp(5)) }, ui.choice(listOf(false to "In colour", true to "Light"), p.lightHeader) { p.lightHeader = it; again() },
            ui.text("Page background").apply { setPadding(0, ui.dp(12), 0, ui.dp(5)) }, ui.choice(listOf(false to "White", true to "Tinted"), p.tintedPage) { p.tintedPage = it; again() })) themes.addView(v)
        val label = { s: String -> ui.text(s).apply { setPadding(0, ui.dp(12), 0, ui.dp(5)) } }
        return ui.page(ui.col(ui.text("Settings", 30, bold = true), ui.head("Theme"), themes, ui.head("Voice"),
            label("Read back"), ui.choice(listOf("full" to "Everything", "short" to "Numbers", "alerts" to "Problems", "off" to "Off"), p.readback, 14) { p.readback = it },
            label("Speaking speed"), ui.choice(listOf(0.9f to "Slow", 1.1f to "Normal", 1.4f to "Fast"), p.rate) { p.rate = it },
            ui.gap(6), ui.note("Speech is recognised on this phone. Nothing is recorded or sent."),
            ui.head("Charting"), label("Tooth numbers"), ui.choice(listOf(false to "FDI (11 to 48)", true to "Universal (1 to 32)"), p.universal) { options { p.universal = it } },
            label("Route"), ui.choice(listOf(true to "Along the arch", false to "Tooth by tooth"), p.archSweep) { options { p.archSweep = it } },
            label("Order of the three readings"), ui.choice(listOf(false to "As you travel", true to "Mesial first"), p.mesialFirst) { options { p.mesialFirst = it } },
            label("Ask before entering pockets of"), ui.choice(listOf(8 to "8 mm+", 10 to "10 mm+", 16 to "Never"), p.confirmAt) { options { p.confirmAt = it } },
            ui.head("On reports"), ui.field("Clinic name", ui.input(p.clinic) { p.clinic = it }), ui.field("Examiner for new charts", ui.input(p.examiner) { p.examiner = it }),
            ui.head("Privacy"), ui.check("Ask for the phone's screen lock when the app opens", p.lock) { p.lock = it }, ui.check("Block screenshots and hide the app in recents", p.secure) { p.secure = it; a.shield() },
            ui.head("Your data"), ui.text("Charts are kept only on this phone, in an AES-256 encrypted database. Uninstalling the app deletes them, so save backups."), ui.gap(10),
            ui.grid(2, listOf(ui.button("Save backup") { backup() }, ui.button("Restore backup", false) { restore() })), ui.gap(8), ui.note("Backups are password-protected and open in both the Android and web apps. A forgotten password cannot be recovered."),
            ui.head("Made by"), ui.text(MAKER, 20, bold = true), ui.note("Creator of HirojPerioChart AI"),
            ui.head("How it classifies"), ui.text("CAL is probing depth plus recession. Periodontitis needs interdental CAL at two or more non-adjacent teeth, or buccal or oral CAL of 3 mm or more with pockets over 3 mm at two or more teeth. Stage comes from the worst interdental CAL, then complexity; grade from bone loss for age or five-year change, smoking and HbA1c. Extent is localised under 30% of teeth."), ui.gap(8),
            ui.note("Sources: Tonetti, Greenwell and Kornman 2018 (stage and grade); Chapple et al. 2018 (health and gingivitis); Dietrich et al. 2019 (current status). Furcation: Hamp. Mobility: Miller.\n\nSuggestions are for the clinician to review. This app is not a certified medical device.\n\nBuilt with Vosk (Apache 2.0), SQLCipher Community Edition (© Zetetic LLC, BSD licence), JNA (Apache 2.0) and Hanken Grotesk (SIL OFL).\n\nVersion ${a.packageManager.getPackageInfo(a.packageName, 0).versionName}"))).also { v -> scroll = v; if (from > 0) v.post { v.scrollTo(0, from) } }
    }

    private fun secret() = ui.input("", type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
    private fun EditText.value() = text.toString()

    private fun backup() {
        a.flush(); val one = secret(); val two = secret()
        ui.form("Save a backup", ui.col(ui.text("Choose a password for this file. You need it to restore."), ui.field("Password", one), ui.field("Repeat it", two)), "Save") {
            if (one.value().length < 8) "Use at least 8 characters." else if (one.value() != two.value()) "The two don't match."
            else { val word = one.value(); a.toast("Encrypting…"); a.background { val sealed = Backup.seal(a.store.export(), word).toByteArray(); { a.saveAs("HirojPerioChart backup ${a.today()}.json", "application/json", sealed) } }; null }
        }
    }

    private fun restore() = a.openFile { text ->
        val word = secret()
        ui.form("Restore a backup", ui.col(ui.text("Charts in the backup replace charts here with the same identity. Others are kept."), ui.field("Backup password", word)), "Restore") {
            val w = word.value()
            a.background { val (ps, es) = a.store.restore(Backup.open(text, w)); { a.close(); a.toast("Restored $ps patients and $es charts"); a.go("patients") } }; null
        }
    }
}
