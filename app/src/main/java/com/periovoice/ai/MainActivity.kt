package com.periovoice.ai

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import com.periovoice.core.Classifier
import com.periovoice.core.Exam
import com.periovoice.core.MAKER
import com.periovoice.core.NONE
import com.periovoice.core.Patient
import com.periovoice.core.Skin
import com.periovoice.core.Status
import com.periovoice.core.VoiceOptions
import com.periovoice.core.VoiceSession
import com.periovoice.core.nice
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

/** Settings kept on the phone. They hold no patient information. */
class Prefs(private val p: SharedPreferences) {
    private fun s(k: String, d: String) = p.getString(k, d) ?: d
    private fun set(k: String, v: Any) { p.edit().apply { when (v) { is Boolean -> putBoolean(k, v); is Int -> putInt(k, v); is Float -> putFloat(k, v); else -> putString(k, v.toString()) } }.apply() }
    var theme: String get() = s("theme", "rose"); set(v) = set("theme", v)
    var hue: Int get() = p.getInt("hue", 340); set(v) = set("hue", v)
    var depth: Int get() = p.getInt("depth", 1); set(v) = set("depth", v)
    var lightHeader: Boolean get() = p.getBoolean("lightHeader", false); set(v) = set("lightHeader", v)
    var tintedPage: Boolean get() = p.getBoolean("tintedPage", false); set(v) = set("tintedPage", v)
    var universal: Boolean get() = p.getBoolean("universal", false); set(v) = set("universal", v)
    var archSweep: Boolean get() = p.getBoolean("archSweep", true); set(v) = set("archSweep", v)
    var mesialFirst: Boolean get() = p.getBoolean("mesialFirst", false); set(v) = set("mesialFirst", v)
    var confirmAt: Int get() = p.getInt("confirmAt", 10); set(v) = set("confirmAt", v)
    var readback: String get() = s("readback", "full"); set(v) = set("readback", v)
    var rate: Float get() = p.getFloat("rate", 1.1f); set(v) = set("rate", v)
    var clinic: String get() = s("clinic", ""); set(v) = set("clinic", v)
    var examiner: String get() = s("examiner", ""); set(v) = set("examiner", v)
    var lock: Boolean get() = p.getBoolean("lock", false); set(v) = set("lock", v)
    var secure: Boolean get() = p.getBoolean("secure", true); set(v) = set("secure", v)
    var last: String get() = s("last", ""); set(v) = set("last", v)

    fun apply(o: VoiceOptions) { o.universal = universal; o.archSweep = archSweep; o.mesialFirst = mesialFirst; o.confirmAt = confirmAt; o.minConf = 70 }
}

class MainActivity : Activity() {
    lateinit var prefs: Prefs
    lateinit var store: Store
    lateinit var ui: Ui
    /** The chosen colours on white, as used on reports. */
    val paper get() = Skin.of(prefs.theme, prefs.hue, prefs.depth)
    val skin get() = paper.let { if (prefs.lightHeader) it.lightHeader() else it }.let { if (prefs.tintedPage) it.tintedPage() else it }
    var exam: Exam? = null
    var patient: Patient? = null
    var session: VoiceSession? = null
    private var tab = "patients"
    private var chart: ChartScreen? = null
    private lateinit var body: FrameLayout
    private lateinit var who: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private val disk = Executors.newSingleThreadExecutor()
    private var opened = false
    private var unlocked = false
    private var leftAt = 0L
    private var write: ((Uri) -> Unit)? = null
    private var allowed: (() -> Unit)? = null

    override fun onCreate(saved: Bundle?) {
        super.onCreate(null)
        prefs = Prefs(getSharedPreferences("settings", MODE_PRIVATE))
        Fonts.load(this)
        shield()
        Documents.clean(this)
        cover("Opening…")
        disk.execute {
            try {
                val s = Store(this)
                val e = s.exam(prefs.last); val p = e?.let { s.patient(it.patientId) }
                main.post { store = s; opened = true; if (e != null && p != null) { use(p, e); tab = "chart" }; enter() }
            } catch (x: Throwable) {
                android.util.Log.e("HirojPerioChart", "Could not open the database", x)
                main.post { cover("The encrypted chart database could not be opened.\n\n${x.message ?: x.javaClass.simpleName}\n\nNothing has been deleted. Restart the phone and try again.") }
            }
        }
    }

    fun shield() { window.setFlags(if (prefs.secure) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE) }

    private fun cover(message: String, button: String? = null, go: () -> Unit = {}) {
        ui = Ui(this, skin); window.statusBarColor = skin.head
        setContentView(ui.col(ui.logo(72).apply { (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL }, ui.gap(16), ui.text("HirojPerioChart AI", 26, skin.onHead, true).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, ui.dp(12)) }, ui.text(message, 17, skin.onHead).apply { gravity = Gravity.CENTER; setPadding(ui.dp(24), 0, ui.dp(24), ui.dp(24)) })
            .apply { setGravity(Gravity.CENTER); setBackgroundColor(skin.head); fitsSystemWindows = true; systemUiVisibility = bars()
                addView(ui.text("Made by $MAKER", 15, skin.onHead).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, ui.dp(24)) })
                if (button != null) addView(ui.button(button, false, go = go), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)) })
        chart = null
    }

    /** Shows the app, or the screen lock first when the app lock is on. */
    private fun enter() {
        val guard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (!prefs.lock || unlocked || !guard.isDeviceSecure) { unlocked = true; render(); return }
        cover("HirojPerioChart AI is locked", "Unlock") { askLock() }
        askLock()
    }

    @Suppress("DEPRECATION")
    private fun askLock() {
        val guard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        guard.createConfirmDeviceCredentialIntent("HirojPerioChart AI", "Unlock to see patient charts")?.let { startActivityForResult(it, 1) }
    }

    // ---- Screen frame ----

    /** Dark icons on the light navigation bar, and on the status bar when the header is light. */
    private fun bars() = 0x10 or if (prefs.lightHeader) 0x2000 else 0

    fun render(from: Int = 0) {
        ui = Ui(this, skin); window.statusBarColor = skin.head
        window.navigationBarColor = if (tab == "chart") skin.tint else skin.bg
        val wide = resources.configuration.screenWidthDp >= 700
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(skin.bg); fitsSystemWindows = true; systemUiVisibility = bars() }
        val name = ui.row(ui.logo(30).apply { (layoutParams as LinearLayout.LayoutParams).rightMargin = ui.dp(8) }, ui.text("HirojPerioChart AI", 18, skin.onHead, true))
        who = ui.col().apply { isClickable = true; isFocusable = true; setOnClickListener { go("patients") }; minimumHeight = ui.dp(44); setGravity(Gravity.CENTER_VERTICAL) }
        val tabs = LinearLayout(this)
        for ((id, label) in listOf("chart" to "Chart", "summary" to "Diagnosis", "patients" to "Patients", "settings" to "Settings")) {
            val on = id == tab
            tabs.addView(ui.text(label, 16, if (on) skin.brand else skin.onHead, true).apply { gravity = Gravity.CENTER; minHeight = ui.dp(46); setPadding(ui.dp(15), 0, ui.dp(15), 0); isSelected = on; isClickable = true; isFocusable = true
                if (on) background = ui.box(skin.bg).apply { val r = ui.dp(12).toFloat(); setCornerRadii(floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)) }
                setAccessibilityDelegate(Ui.AsButton); setOnClickListener { go(id) } })
        }
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tabs) }
        val head = LinearLayout(this).apply { setBackgroundColor(skin.head); setPadding(ui.dp(12), ui.dp(6), ui.dp(12), 0) }
        if (wide) {
            head.setGravity(Gravity.BOTTOM)
            head.addView(name); head.addView(scroll, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = ui.dp(16) }); head.addView(who, LinearLayout.LayoutParams(ui.dp(200), WRAP_CONTENT))
        } else {
            head.orientation = LinearLayout.VERTICAL
            head.addView(ui.row(name).apply { addView(who, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }); head.addView(scroll)
        }
        root.addView(head)
        body = FrameLayout(this)
        root.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        chart = null
        title()
        val view: View = when {
            tab == "settings" -> SettingsScreen(this).view(from)
            tab == "patients" || exam == null -> PatientsScreen(this).view()
            tab == "summary" -> SummaryScreen(this).view()
            else -> ChartScreen(this, wide).also { chart = it }.view()
        }
        body.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
    }

    fun title() {
        who.removeAllViews()
        val e = exam; val p = patient
        who.addView(ui.text(p?.name ?: "No patient", 16, skin.onHead, true).apply { gravity = Gravity.END; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        who.addView(ui.text(if (e == null) "Choose or add one" else "${nice(e.date)}, ${e.type}", 14, skin.onHead).apply { gravity = Gravity.END; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
    }

    fun go(to: String) { flush(); chart?.stop(); tab = to; render() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (opened && unlocked && tab != "chart" && exam != null) go("chart") else @Suppress("DEPRECATION") super.onBackPressed() }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); if (opened && unlocked) render() }

    // ---- Patients and examinations ----

    fun use(p: Patient, e: Exam) {
        patient = p; exam = e
        val s = VoiceSession(e, VoiceOptions().also { prefs.apply(it) }); session = s
        s.stops().firstOrNull { st -> e.t(st.tooth).status != Status.MISSING && (0..2).any { e.t(st.tooth).pd[st.aspect * 3 + it] == NONE } }?.let { s.select(it.tooth, it.aspect) }
        prefs.last = e.id
    }

    fun open(p: Patient, id: String) { flush(); val e = store.exam(id) ?: return; use(p, e); go("chart") }

    fun newVisit(p: Patient) {
        flush()
        val e = Exam(UUID.randomUUID().toString(), p.id, today()); e.examiner = prefs.examiner
        store.visits(p.id).firstOrNull()?.let { store.exam(it.id) }?.let { last ->
            e.type = "Re-evaluation"
            for (t in last.teeth.values) { e.t(t.fdi).status = t.status; e.t(t.fdi).calExcluded = t.calExcluded }
            val a = e.risk; val b = last.risk
            a.age = b.age; a.rbl = b.rbl; a.vertical = b.vertical; a.ridge = b.ridge; a.lost = b.lost; a.cigs = b.cigs; a.diabetes = b.diabetes; a.hba1c = b.hba1c; a.rehab = b.rehab
            a.treated = b.treated || Classifier.classify(last).kind == "periodontitis"
        }
        if (p.birthYear != NONE) e.risk.age = Calendar.getInstance().get(Calendar.YEAR) - p.birthYear
        store.save(e); use(p, e); go("chart")
    }

    fun close() { exam = null; patient = null; session = null; dirty = false; prefs.last = "" }

    private val saver = Runnable { flush() }
    private var dirty = false
    /** Saves shortly after the last change. */
    fun changed() { dirty = true; main.removeCallbacks(saver); main.postDelayed(saver, 400) }
    fun flush() {
        main.removeCallbacks(saver)
        val e = exam ?: return
        if (!dirty) return
        try { store.save(e); dirty = false } catch (x: Exception) { toast("This chart could not be saved: ${x.message}") }
    }

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    fun background(work: () -> (() -> Unit)) { disk.execute { val then = try { work() } catch (x: Exception) { { toast(x.message ?: "That did not work.") } }; main.post { if (!isDestroyed) then() } } }

    // ---- Leaving and coming back ----

    override fun onPause() { super.onPause(); if (opened) { chart?.stop(); flush() } }
    override fun onStop() { super.onStop(); leftAt = SystemClock.elapsedRealtime() }
    override fun onStart() {
        super.onStart()
        if (opened && unlocked && prefs.lock && write == null && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 60_000) { unlocked = false; enter() }
    }
    override fun onDestroy() { voice?.close(); speaker?.close(); disk.shutdown(); super.onDestroy() }

    // ---- Voice, kept across screens so the model loads once ----

    var voice: Listener? = null
    var speaker: Speaker? = null
    fun screenOn(on: Boolean) { if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    fun withMic(go: () -> Unit) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { go(); return }
        allowed = go; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<String>, results: IntArray) {
        val go = allowed; allowed = null
        if (code != 2) return
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) go?.invoke()
        else toast("Voice charting needs the microphone. You can allow it in the phone's settings for HirojPerioChart AI, or use the keypad.")
    }

    // ---- Files ----

    fun saveAs(name: String, type: String, data: ByteArray) {
        write = { uri ->
            try { contentResolver.openOutputStream(uri)!!.use { it.write(data) }; toast("Saved $name") } catch (x: Exception) { toast("The file could not be saved: ${x.message}") }
        }
        start(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).putExtra(Intent.EXTRA_TITLE, name))
    }

    fun openFile(read: (String) -> Unit) {
        write = { uri ->
            try {
                val b = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                read(String(b, Charsets.UTF_8))
            } catch (x: Exception) { toast("The file could not be opened: ${x.message}") }
        }
        start(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))
    }

    private fun start(i: Intent) { try { startActivityForResult(i, 3) } catch (x: Exception) { write = null; toast("This phone has no file picker.") } }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (code == 1) { if (result == RESULT_OK) { unlocked = true; render() }; return }
        if (code == 3) { val w = write; write = null; leftAt = 0; val uri = data?.data; if (result == RESULT_OK && uri != null) w?.invoke(uri) }
    }
}
