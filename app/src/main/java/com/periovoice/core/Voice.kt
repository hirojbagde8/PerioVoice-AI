package com.periovoice.core

/**
 * The constrained dental vocabulary. The offline recogniser may only hear the phrases in assets/speech-grammar.json
 * (made by tools/make-grammar.js). [WORDS] also maps common mis-hearings onto the same meanings.
 */
object Vocab {
    private val NUMBERS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")

    /** The words to say, by meaning. */
    val SPOKEN = linkedMapOf(
        "TOOTH" to listOf("tooth", "number"),
        "BUCCAL" to listOf("buccal", "facial", "cheek", "outer"),
        "ORAL" to listOf("palatal", "lingual", "palate", "tongue", "inner"),
        "MESIAL" to listOf("mesial"),
        "MID" to listOf("middle", "center"),
        "DISTAL" to listOf("distal"),
        "ALL" to listOf("all"),
        "PD" to listOf("pocket", "depth", "probing"),
        "REC" to listOf("recession", "margin"),
        "MINUS" to listOf("minus"),
        "WIDTH" to listOf("width"),
        "BOP" to listOf("bleeding", "blood"),
        "SUP" to listOf("suppuration", "pus"),
        "PLQ" to listOf("plaque"),
        "FURC" to listOf("furcation", "fork"),
        "MOB" to listOf("mobility", "mobile"),
        "MISSING" to listOf("missing", "absent"),
        "IMPLANT" to listOf("implant"),
        "PRESENT" to listOf("present"),
        "NEXT" to listOf("next"),
        "PREV" to listOf("previous", "back"),
        "SKIP" to listOf("skip"),
        "UNDO" to listOf("undo", "wrong"),
        "REPEAT" to listOf("repeat"),
        "FIX" to listOf("correction", "correct", "change"),
        "YES" to listOf("yes", "confirm"),
        "NO" to listOf("no", "cancel"),
        "CLEAR" to listOf("clear"),
        "STOP" to listOf("stop", "pause"),
        "FILL" to listOf("grade", "degree", "class", "and"))

    private val HEARD = mapOf(
        "TOOTH" to "teeth truth", "BUCCAL" to "buckle bucal buccle buckel buckled bucco labial",
        "ORAL" to "palette pallet palatial palatals linguel lingo", "MESIAL" to "medial mezial misial measial missile messial",
        "MID" to "mid centre central", "DISTAL" to "distil distill distel distall distale", "PD" to "pockets depths pd ppd",
        "REC" to "recessions receding", "MINUS" to "negative -", "WIDTH" to "keratinized keratinised", "BOP" to "bleed bleeds bop",
        "SUP" to "puss bus separation", "PLQ" to "plaques plack black", "FURC" to "furcations bifurcation vocation frication", "MOB" to "mobil",
        "UNDO" to "undue", "REPEAT" to "again", "FIX" to "corrections", "YES" to "yeah yep okay ok", "NO" to "nope not",
        "STOP" to "paws", "FILL" to "the a is at on of please mm millimeter millimeters millimetre millimetres reading readings stage")

    private val HEARD_NUMBERS = mapOf("oh" to 0, "won" to 1, "to" to 2, "too" to 2, "tree" to 3, "free" to 3, "for" to 4,
        "fore" to 4, "ate" to 8, "nein" to 9)

    /** Meaning of each word: a name from [SPOKEN], or "#n" for a number. */
    val WORDS: Map<String, String> = HashMap<String, String>().apply {
        for ((k, v) in SPOKEN) for (w in v) put(w, k)
        for ((k, v) in HEARD) for (w in v.split(' ')) put(w, k)
        NUMBERS.forEachIndexed { i, w -> put(w, "#$i") }
        for ((w, n) in HEARD_NUMBERS) put(w, "#$n")
        put("twenty", "#20"); put("thirty", "#30"); put("forty", "#40")
    }

    /** Sound-alikes for dental words that speech engines do not know. */
    val ALIKE = listOf(Regex("\\b(me|knee|new) zeal\\b|\\bmessy (all|ill|old)\\b") to "mesial", Regex("\\b(for|four|five) occasions?\\b") to "furcation",
        Regex("\\b(palate|pallet) (all|middle|tongue|while)\\b") to "palatal", Regex("\\blink (will|while)\\b|\\blink one$") to "lingual", Regex("\\b(this|just|does) still\\b") to "distal")
}

class VoiceOptions {
    var universal = false
    /** true: sweep a whole arch side; false: buccal then palatal/lingual of each tooth. */
    var archSweep = true
    /** true: always read mesial, middle, distal; false: read in the direction of travel. */
    var mesialFirst = false
    /** Probing depths at or above this are held until confirmed. */
    var confirmAt = 10
    /** Utterances recognised below this confidence (percent) are held until confirmed. */
    var minConf = 60
}

enum class Kind { OK, ASK, ERROR, INFO, STOP, NONE }

/** [say] is the full read-back, [brief] the values only. */
class Reply(val kind: Kind, val say: String, val brief: String = say)

private class Unclear(message: String) : Exception(message)

/** Turns recognised words into chart entries. Every utterance is applied completely or not at all. */
class VoiceSession(val exam: Exam, val opt: VoiceOptions) {
    var tooth = 18; private set
    var aspect = BUCCAL; private set
    var slot = 0; private set
    /** true while plain numbers are recession readings. */
    var recMode = false
    /** The place that "bleeding", "furcation" and corrections refer to: the last one entered. */
    var focusTooth = 18; private set
    var focusAspect = BUCCAL; private set
    private var pending: List<String>? = null
    val asking get() = pending != null
    private var last = Reply(Kind.INFO, "")

    private class Snap(val teeth: List<Tooth>, val at: IntArray, val rec: Boolean)
    private val undo = ArrayList<Snap>()
    val canUndo get() = undo.isNotEmpty()

    init { goFirst() }

    private fun goFirst() { place(stops().firstOrNull { !gone(it.tooth) } ?: Stop(18, BUCCAL, true)) }

    // ---- Route through the mouth ----

    class Stop(val tooth: Int, val aspect: Int, val forward: Boolean)

    fun stops(): List<Stop> {
        val lowerRightToLeft = Teeth.LOWER
        if (!opt.archSweep) return (Teeth.UPPER + lowerRightToLeft).flatMap { listOf(Stop(it, BUCCAL, true), Stop(it, ORAL, true)) }
        return Teeth.UPPER.map { Stop(it, BUCCAL, true) } + Teeth.UPPER.reversed().map { Stop(it, ORAL, false) } +
            lowerRightToLeft.map { Stop(it, BUCCAL, true) } + lowerRightToLeft.reversed().map { Stop(it, ORAL, false) }
    }

    private fun gone(f: Int) = exam.t(f).status == Status.MISSING

    /** Order in which the three sites of a surface are read. */
    fun order(f: Int = tooth, a: Int = aspect): IntArray {
        if (opt.mesialFirst) return intArrayOf(MESIAL, MID, DISTAL)
        val forward = !opt.archSweep || a == BUCCAL
        return if (Teeth.onRight(f) == forward) intArrayOf(DISTAL, MID, MESIAL) else intArrayOf(MESIAL, MID, DISTAL)
    }

    private fun place(s: Stop) { tooth = s.tooth; aspect = s.aspect; slot = 0 }

    /** Returns false at the end of the route. */
    private fun step(dir: Int): Boolean {
        val all = stops()
        var i = all.indexOfFirst { it.tooth == tooth && it.aspect == aspect } + dir
        while (i in all.indices) { if (!gone(all[i].tooth)) { place(all[i]); return true }; i += dir }
        slot = 0
        return false
    }

    private fun focusHere() { focusTooth = tooth; focusAspect = aspect }

    // ---- Undo ----

    private fun snap() = Snap(exam.teeth.values.map { t -> Tooth(t.fdi).also { it.copyFrom(t) } },
        intArrayOf(tooth, aspect, slot, focusTooth, focusAspect), recMode)

    private fun restore(s: Snap) {
        for (t in s.teeth) exam.t(t.fdi).copyFrom(t)
        tooth = s.at[0]; aspect = s.at[1]; slot = s.at[2]; focusTooth = s.at[3]; focusAspect = s.at[4]; recMode = s.rec
    }

    private fun push(s: Snap) { undo.add(s); if (undo.size > 200) undo.removeAt(0) }

    fun undoLast(): Reply {
        pending = null
        if (undo.isEmpty()) return Reply(Kind.INFO, "Nothing to undo")
        restore(undo.removeAt(undo.size - 1))
        return Reply(Kind.INFO, "Undone. ${where(tooth, aspect)}", "Undone")
    }

    /** A manual change from the screen, recorded so that it can be undone. */
    fun edit(change: () -> Unit) { pending = null; val s = snap(); change(); push(s) }

    fun select(f: Int, a: Int, s: Int = 0) { pending = null; tooth = f; aspect = a; slot = s; focusHere() }

    /** Keypad entry: one reading at the cursor. */
    fun key(value: Int): Reply = run(listOf("#$value"), 100, true)
    /** Keypad entry of a recession value, which may be negative. */
    fun signedKey(value: Int): Reply = run(if (value < 0) listOf("MINUS", "#${-value}") else listOf("#$value"), 100, true)
    fun move(dir: Int) { pending = null; step(dir); focusHere() }

    // ---- Speech ----

    private fun label(f: Int) = Teeth.spoken(f, opt.universal)
    private fun where(f: Int, a: Int) = "${label(f)} ${Teeth.aspectName(f, a)}"

    fun hear(text: String, confidence: Int = 100): Reply {
        val toks: List<String>
        try { toks = tokens(text) } catch (e: Unclear) { return done(Reply(Kind.ERROR, e.message!!)) }
        if (toks.isEmpty()) return Reply(Kind.NONE, "")
        val held = pending
        if (held != null) {
            pending = null
            if (toks[0] == "YES") return run(held, 100, true)
            if (toks[0] == "NO" || toks[0] == "UNDO") return done(Reply(Kind.INFO, "Dropped. Say it again.", "Dropped"))
        }
        if (toks[0] == "YES") return Reply(Kind.NONE, "")
        if (toks[0] == "STOP") return Reply(Kind.STOP, "Paused")
        if (toks[0] == "REPEAT") return Reply(last.kind, last.say, last.say)
        if (toks[0] == "UNDO" || toks == listOf("NO")) return done(undoLast())
        return run(toks, confidence, false)
    }

    private fun done(r: Reply): Reply { last = r; return r }

    private fun run(toks: List<String>, confidence: Int, force: Boolean): Reply {
        val before = snap()
        val run = Run(toks)
        try { run.go() } catch (e: Unclear) { restore(before); return done(Reply(Kind.ERROR, e.message!!)) }
        val say = run.said.joinToString(". ") { if (it.where == "") it.text else if (it.text == "") it.where else "${it.where}: ${it.text}" }
        val brief = run.said.joinToString(". ") { if (it.text == "") it.where else it.text }
        if (!force && (run.doubt != "" || confidence < opt.minConf)) {
            restore(before); pending = toks
            return done(Reply(Kind.ASK, "$say.${if (run.doubt != "") " " + run.doubt else ""} Yes or no?"))
        }
        push(before)
        // Say when a surface is only partly filled: a dropped word would otherwise shift every later reading.
        if (run.lastGroup != "" && slot > 0) return done(Reply(Kind.OK, "$say. ${3 - slot} more", "$brief. ${3 - slot} more"))
        if (run.ended) return done(Reply(Kind.OK, "$say. End of chart", "$brief. End of chart"))
        return done(Reply(Kind.OK, say, brief))
    }

    private fun tokens(text: String): List<String> {
        var low = text.lowercase().trim()
        for ((a, b) in Vocab.ALIKE) low = low.replace(a, b)
        val raw = low.replace(Regex("[,.;:!?]+(?=\\s|$)"), " ").replace(Regex("(?<=\\d)[-–/](?=\\d)"), " ")
            .replace(Regex("-(?=\\d)"), "minus ").trim().split(Regex("\\s+")).filter { it != "" }
        if (raw.all { it == "[unk]" }) return emptyList()
        val out = ArrayList<String>()
        for (w in raw) {
            if (w == "[unk]") throw Unclear("Part of that was unclear. Say it again.")
            if (w.all { it in '0'..'9' }) { digits(w, out); continue }
            val m = Vocab.WORDS[w] ?: throw Unclear("I don't know the word \"$w\".")
            if (w == "number" && out.lastOrNull() == "TOOTH") continue
            if (m != "FILL") out.add(m)
        }
        // "one two three" is sometimes heard as "one tooth three": a tooth needs two digits, so this can only be a 2.
        if (!opt.universal) for (i in 1 until out.size - 1) if (out[i] == "TOOTH" && out[i - 1][0] == '#' && out[i + 1].length == 2 && out[i + 1][0] == '#' && (i + 2 >= out.size || out[i + 2][0] != '#')) out[i] = "#2"
        return out
    }

    /** Open dictation often joins numbers: "324" is three readings, "16" after "tooth" is one tooth. */
    private fun digits(w: String, out: MutableList<String>) {
        val afterTooth = out.lastOrNull() == "TOOTH"
        val n = w.length
        if (afterTooth && n <= 2) { out.add("#${w.toInt()}"); return }
        if (afterTooth && n == 5 && !opt.universal) { out.add("#${w.substring(0, 2).toInt()}"); w.substring(2).forEach { out.add("#$it") }; return }
        if (n == 1 || n == 2 && w.toInt() in 10..12) { out.add("#${w.toInt()}"); return }
        if (n == 2 || n % 3 == 0) { w.forEach { out.add("#$it") }; return }
        throw Unclear("I heard $w. Say the readings one by one.")
    }

    private class Said(val where: String, var text: String)

    private inner class Run(val k: List<String>) {
        var i = 0
        val said = ArrayList<Said>()
        var doubt = ""
        var ended = false
        var lastGroup = ""

        fun has(vararg t: String) = i < k.size && k[i] in t
        fun isNum(j: Int = i) = j < k.size && k[j][0] == '#'
        fun num(): Int = k[i++].substring(1).toInt()
        fun fail(m: String): Nothing = throw Unclear(m)

        fun go() {
            while (i < k.size) {
                val t = k[i]
                if (t[0] != '#' && t != "MINUS") lastGroup = ""
                when {
                    isNum() || t == "MINUS" -> series()
                    t == "TOOTH" -> { i++; toothNumber() }
                    t == "BUCCAL" || t == "ORAL" -> { i++; aspect = if (t == "BUCCAL") BUCCAL else ORAL; slot = 0; focusHere()
                        val prev = said.lastOrNull()
                        if (prev != null && prev.text == "") said.removeAt(said.size - 1)
                        said.add(Said(where(tooth, aspect), "")) }
                    t == "PD" -> { i++; recMode = false; if (i == k.size) said.add(Said("", "Probing depth")) }
                    t == "REC" -> { i++; recession() }
                    t == "BOP" || t == "SUP" || t == "PLQ" -> { i++; flag(t, true) }
                    t == "NO" || t == "CLEAR" -> { i++; if (!has("BOP", "SUP", "PLQ")) fail("Say what to clear, for example clear bleeding.")
                        flag(k[i++], false) }
                    t == "MESIAL" || t == "MID" || t == "DISTAL" || t == "ALL" -> single(recMode)
                    t == "FIX" -> { i++; if (isNum() || has("MINUS")) triple(recMode) else if (i == k.size) fail("Say the site and the new value.") }
                    t == "FURC" -> { i++; furcation() }
                    t == "MOB" -> { i++; val v = small("Mobility", 3); val tt = here(); tt.mob = v; said.add(Said(label(focusTooth), "mobility $v")) }
                    t == "WIDTH" -> { i++; val v = small("Width", 15); here().ktw = v; said.add(Said(label(focusTooth), "tissue width $v")) }
                    t == "MISSING" || t == "IMPLANT" || t == "PRESENT" -> { i++; status(t) }
                    t == "NEXT" -> { i++; if (!step(1)) ended = true; focusHere(); said.add(Said(where(tooth, aspect), "")) }
                    t == "PREV" -> { i++; step(-1); focusHere(); said.add(Said(where(tooth, aspect), "")) }
                    t == "SKIP" -> { i++; focusHere(); slot++; if (slot == 3 && !step(1)) ended = true; said.add(Said("", "Skipped")) }
                    else -> fail("I didn't follow that. Say it again.")
                }
            }
        }

        fun here(): Tooth {
            val t = exam.t(focusTooth)
            if (t.status == Status.MISSING) fail("${label(focusTooth)} is marked missing.")
            return t
        }

        fun small(what: String, max: Int): Int {
            if (!isNum()) fail("$what needs a number.")
            val v = num(); if (v > max) fail("$what goes from 0 to $max."); return v
        }

        fun toothNumber() {
            if (!isNum()) fail("Say the tooth number.")
            var f: Int
            val a = num()
            if (opt.universal) {
                var n = a
                if ((a == 20 || a == 30) && isNum()) {
                    var run = 0; while (isNum(i + run)) run++
                    val b = k[i].substring(1).toInt()
                    if (run % 3 != 0 && b in 1..9) { n = a + b; i++ }
                }
                f = Teeth.fromUniversal(n)
                if (f == 0) fail("There is no tooth $n.")
            } else {
                f = a
                if (a in 1..9 || a >= 20 && a % 10 == 0) {
                    if (!isNum()) fail("Say both digits of the tooth number.")
                    f = (if (a < 10) a * 10 else a) + num()
                }
                if (!Teeth.isTooth(f)) fail("There is no tooth $f.")
            }
            tooth = f; slot = 0
            if (!opt.archSweep) aspect = BUCCAL
            focusHere()
            said.add(Said(where(tooth, aspect), ""))
        }

        fun signed(): Int { val neg = has("MINUS"); if (neg) i++; if (!isNum()) fail("Say a number after minus."); val v = num(); return if (neg) -v else v }

        fun check(rec: Boolean, v: Int): Int {
            if (rec) { if (v !in REC_MIN..REC_MAX) fail("Recession $v is out of range.") }
            else { if (v !in 0..PD_MAX) fail("Probing depth $v is out of range.")
                if (v >= opt.confirmAt) doubt = "Probing depth $v is unusually deep." }
            return v
        }

        fun series() {
            val v = signed()
            val t = exam.t(tooth)
            if (t.status == Status.MISSING) fail("${label(tooth)} is marked missing.")
            check(recMode, v)
            (if (recMode) t.rec else t.pd)[aspect * 3 + order()[slot]] = v
            focusHere()
            val key = "$tooth/$aspect"
            val name = where(tooth, aspect)
            if (lastGroup == key) said.last().text += ", $v"
            else {
                if (said.isNotEmpty() && said.last().text == "" && said.last().where == name) said.removeAt(said.size - 1)
                said.add(Said(name, (if (recMode) "recession " else "") + v))
            }
            lastGroup = key
            slot++
            if (slot == 3 && !step(1)) { ended = true; if (i < k.size && isNum()) fail("That goes past the end of the chart.") }
        }

        /** Three readings for the surface in focus, without moving on. */
        fun triple(rec: Boolean) {
            val t = here(); val v = ArrayList<Int>()
            while (isNum() || has("MINUS")) v.add(check(rec, signed()))
            if (v.size != 3) fail("Say three readings, or a site and one reading.")
            order(focusTooth, focusAspect).forEachIndexed { n, p -> (if (rec) t.rec else t.pd)[focusAspect * 3 + p] = v[n] }
            said.add(Said(where(focusTooth, focusAspect), (if (rec) "recession " else "") + v.joinToString(", ")))
        }

        fun recession() {
            when {
                i == k.size -> { recMode = true; said.add(Said("", "Recession")) }
                recMode && (isNum() || has("MINUS")) -> {}
                isNum() || has("MINUS") -> triple(true)
                has("MESIAL", "MID", "DISTAL", "ALL") -> single(true)
                else -> fail("Say three recession readings, or a site and one reading.")
            }
        }

        fun sites(): List<Int> {
            val s = ArrayList<Int>()
            while (has("MESIAL", "MID", "DISTAL", "ALL")) when (k[i++]) {
                "MESIAL" -> s.add(MESIAL); "MID" -> s.add(MID); "DISTAL" -> s.add(DISTAL)
                else -> s.addAll(listOf(MESIAL, MID, DISTAL))
            }
            return s.distinct().sorted()
        }

        fun siteNames(s: List<Int>) = if (s.size == 3) "all" else s.joinToString(" ") { arrayOf("mesial", "middle", "distal")[it] }

        fun single(recKind: Boolean) {
            var rec = recKind
            val s = sites()
            if (has("REC")) { i++; rec = true } else if (has("PD")) { i++; rec = false }
            if (has("BOP", "SUP", "PLQ")) { flagSites(k[i++], true, s); return }
            if (!isNum() && !has("MINUS")) fail("Say the site and then the reading.")
            val v = check(rec, signed()); val t = here()
            for (p in s) (if (rec) t.rec else t.pd)[focusAspect * 3 + p] = v
            said.add(Said(where(focusTooth, focusAspect), (if (rec) "recession " else "") + siteNames(s) + " $v"))
        }

        fun flag(kind: String, on: Boolean) { val s = sites(); flagSites(kind, on, if (s.isEmpty()) listOf(0, 1, 2) else s) }

        fun flagSites(kind: String, on: Boolean, s: List<Int>) {
            val t = here()
            val a = when (kind) { "BOP" -> t.bop; "SUP" -> t.sup; else -> t.plq }
            for (p in s) a[focusAspect * 3 + p] = on
            val name = when (kind) { "BOP" -> "bleeding"; "SUP" -> "pus"; else -> "plaque" }
            said.add(Said(where(focusTooth, focusAspect), (if (on) "" else "no ") + name + " " + siteNames(s)))
        }

        fun furcation() {
            val t = here(); val open = Teeth.furcations(focusTooth)
            if (open.isEmpty()) fail("${label(focusTooth)} has no furcation.")
            if (t.status == Status.IMPLANT) fail("${label(focusTooth)} is an implant.")
            var at = -1; var v = -1
            while (i < k.size) {
                val e = when (k[i]) { "BUCCAL" -> 0; "MESIAL" -> 1; "DISTAL" -> 2; "ORAL" -> 3; else -> -1 }
                if (e >= 0 && at < 0) { at = e; i++ } else if (isNum() && v < 0) v = num() else break
            }
            if (v < 0) fail("Furcation needs a degree from 0 to 3.")
            if (v > 3) fail("Furcation goes from 0 to 3.")
            if (at < 0) at = if (focusAspect == BUCCAL && 0 in open) 0 else if (focusAspect == ORAL && 3 in open) 3 else -1
            if (at < 0) fail("Say furcation mesial or distal.")
            if (at !in open) fail("${label(focusTooth)} has no ${Teeth.FURC_NAMES[at]} furcation.")
            t.furc[at] = v
            said.add(Said(label(focusTooth), "furcation ${Teeth.FURC_NAMES[at]} $v"))
        }

        fun status(s: String) {
            val t = exam.t(tooth)
            if (said.isNotEmpty() && said.last().text == "") said.removeAt(said.size - 1)
            when (s) {
                "MISSING" -> { if (t.hasData) doubt = "It already has readings, which will be erased."
                    t.clear(); t.status = Status.MISSING; said.add(Said(label(tooth), "missing")); if (!step(1)) ended = true; focusHere() }
                "IMPLANT" -> { t.status = Status.IMPLANT; t.furc.fill(NONE); focusHere(); said.add(Said(label(tooth), "implant")) }
                else -> { t.status = Status.PRESENT; focusHere(); said.add(Said(label(tooth), "present")) }
            }
        }
    }
}
