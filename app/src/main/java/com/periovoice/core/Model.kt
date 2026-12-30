package com.periovoice.core

/** Marks a value that has not been recorded. An unknown reading is never treated as zero. */
const val NONE = -99

const val BUCCAL = 0
const val ORAL = 1

const val MESIAL = 0
const val MID = 1
const val DISTAL = 2

enum class Status(val code: String) { PRESENT("P"), MISSING("M"), IMPLANT("I") }

/** Tooth numbers are stored in FDI two-digit notation and converted for display. */
object Teeth {
    val UPPER = intArrayOf(18, 17, 16, 15, 14, 13, 12, 11, 21, 22, 23, 24, 25, 26, 27, 28)
    val LOWER = intArrayOf(48, 47, 46, 45, 44, 43, 42, 41, 31, 32, 33, 34, 35, 36, 37, 38)
    val ALL = UPPER + LOWER

    fun isTooth(f: Int) = f / 10 in 1..4 && f % 10 in 1..8
    fun isUpper(f: Int) = f / 10 <= 2
    fun isMolar(f: Int) = f % 10 >= 6
    fun isIncisor(f: Int) = f % 10 <= 2

    /** Patient's right side, which is drawn on the left of the chart. */
    fun onRight(f: Int) = f / 10 == 1 || f / 10 == 4

    fun universal(f: Int): Int {
        val u = f % 10
        return when (f / 10) { 1 -> 9 - u; 2 -> 8 + u; 3 -> 25 - u; else -> 24 + u }
    }

    fun fromUniversal(n: Int): Int = ALL.firstOrNull { universal(it) == n } ?: 0

    fun label(f: Int, uni: Boolean) = if (uni) universal(f).toString() else f.toString()

    /** Spoken form: FDI is said digit by digit, "1 6". */
    fun spoken(f: Int, uni: Boolean) = if (uni) universal(f).toString() else "${f / 10} ${f % 10}"

    private val NAMES = arrayOf("central incisor", "lateral incisor", "canine", "first premolar",
        "second premolar", "first molar", "second molar", "third molar")

    fun name(f: Int) = (if (isUpper(f)) "Upper " else "Lower ") + (if (onRight(f)) "right " else "left ") + NAMES[f % 10 - 1]

    fun oralName(f: Int) = if (isUpper(f)) "palatal" else "lingual"
    fun aspectName(f: Int, aspect: Int) = if (aspect == BUCCAL) "buccal" else oralName(f)

    fun adjacent(a: Int, b: Int): Boolean {
        for (arch in arrayOf(UPPER, LOWER)) {
            val i = arch.indexOf(a)
            val j = arch.indexOf(b)
            if (i >= 0 && j >= 0) return kotlin.math.abs(i - j) == 1
        }
        return false
    }

    /** Furcation entrances: 0 buccal, 1 mesial, 2 distal, 3 lingual. */
    fun furcations(f: Int): IntArray = when {
        isUpper(f) && isMolar(f) -> intArrayOf(0, 1, 2)
        f == 14 || f == 24 -> intArrayOf(1, 2)
        !isUpper(f) && isMolar(f) -> intArrayOf(0, 3)
        else -> intArrayOf()
    }

    val FURC_NAMES = arrayOf("buccal", "mesial", "distal", "lingual")
}

class Tooth(val fdi: Int) {
    var status = Status.PRESENT
    val pd = IntArray(6) { NONE }
    /** Distance from CEJ to gingival margin. Positive = recession, negative = margin coronal to the CEJ. */
    val rec = IntArray(6) { NONE }
    val bop = BooleanArray(6)
    val sup = BooleanArray(6)
    val plq = BooleanArray(6)
    val furc = IntArray(4) { NONE }
    var mob = NONE
    var ktw = NONE
    /** Attachment loss with a non-periodontal cause (trauma, caries, root fracture, third molar): left out of staging. */
    var calExcluded = false

    /** CAL = probing depth + recession. Unknown unless both were recorded; not used for implants. */
    fun cal(i: Int): Int {
        if (status != Status.PRESENT || pd[i] == NONE || rec[i] == NONE) return NONE
        return maxOf(0, pd[i] + rec[i])
    }

    val hasData: Boolean
        get() = pd.any { it != NONE } || rec.any { it != NONE } || bop.any { it } || sup.any { it } ||
            plq.any { it } || furc.any { it != NONE } || mob != NONE || ktw != NONE

    fun clear() {
        pd.fill(NONE); rec.fill(NONE); bop.fill(false); sup.fill(false); plq.fill(false)
        furc.fill(NONE); mob = NONE; ktw = NONE; calExcluded = false
    }

    fun copyFrom(o: Tooth) {
        status = o.status
        o.pd.copyInto(pd); o.rec.copyInto(rec); o.bop.copyInto(bop); o.sup.copyInto(sup)
        o.plq.copyInto(plq); o.furc.copyInto(furc)
        mob = o.mob; ktw = o.ktw; calExcluded = o.calExcluded
    }
}

/** Case information that probing alone cannot give. */
class Risk {
    var age = NONE
    /** Radiographic bone loss at the worst site, as % of root length. */
    var rbl = NONE
    var vertical = false
    /** 0 none, 1 moderate, 2 severe. */
    var ridge = 0
    /** Teeth lost to periodontitis. */
    var lost = NONE
    var cigs = NONE
    var diabetes = false
    /** HbA1c times ten, so 7.0 % is 70. */
    var hba1c = NONE
    /** Bone or attachment loss over five years: 0 unknown, 1 none, 2 under 2 mm, 3 two mm or more. */
    var progress = 0
    /** Complex rehabilitation needed: masticatory dysfunction, secondary occlusal trauma, bite collapse, drifting, flaring. */
    var rehab = false
    /** Known periodontitis patient, so a healthy-looking chart is still "periodontitis, currently stable". */
    var treated = false
}

class Exam(var id: String, var patientId: String, var date: String) {
    var type = "Baseline"
    var examiner = ""
    var notes = ""
    /** Clinician's final diagnosis; replaces the suggested one on reports. */
    var finalDx = ""
    val risk = Risk()
    val teeth = LinkedHashMap<Int, Tooth>().apply { for (f in Teeth.ALL) put(f, Tooth(f)) }

    fun t(f: Int): Tooth = teeth[f]!!

    fun natural() = teeth.values.filter { it.status == Status.PRESENT }

    fun toMap(): Map<String, Any?> {
        val ts = LinkedHashMap<String, Any?>()
        for (t in teeth.values) if (t.status != Status.PRESENT || t.hasData || t.calExcluded) ts[t.fdi.toString()] = linkedMapOf(
            "s" to t.status.code, "pd" to nums(t.pd), "rec" to nums(t.rec), "bop" to bits(t.bop), "sup" to bits(t.sup),
            "plq" to bits(t.plq), "furc" to nums(t.furc), "mob" to num(t.mob), "ktw" to num(t.ktw), "x" to t.calExcluded)
        return linkedMapOf("v" to 1, "id" to id, "patientId" to patientId, "date" to date, "type" to type,
            "examiner" to examiner, "notes" to notes, "finalDx" to finalDx,
            "risk" to linkedMapOf("age" to num(risk.age), "rbl" to num(risk.rbl), "vertical" to risk.vertical,
                "ridge" to risk.ridge, "lost" to num(risk.lost), "cigs" to num(risk.cigs), "diabetes" to risk.diabetes,
                "hba1c" to num(risk.hba1c), "progress" to risk.progress, "rehab" to risk.rehab, "treated" to risk.treated),
            "teeth" to ts)
    }

    fun toJson() = Json.write(toMap())

    companion object {
        private fun num(v: Int): Any? = if (v == NONE) null else v
        private fun nums(a: IntArray) = a.map { num(it) }
        private fun bits(a: BooleanArray): Int { var b = 0; a.forEachIndexed { i, v -> if (v) b = b or (1 shl i) }; return b }

        private fun int(o: Any?, lo: Int, hi: Int): Int = (o as? Number)?.toInt()?.takeIf { it in lo..hi } ?: NONE

        /** Values outside the clinical range are dropped, so a damaged or edited file cannot put them on a chart. */
        fun fromMap(m: Map<*, *>): Exam {
            val e = Exam(m["id"] as? String ?: "", m["patientId"] as? String ?: "", m["date"] as? String ?: "")
            e.type = m["type"] as? String ?: "Baseline"
            e.examiner = m["examiner"] as? String ?: ""
            e.notes = m["notes"] as? String ?: ""
            e.finalDx = m["finalDx"] as? String ?: ""
            (m["risk"] as? Map<*, *>)?.let { r ->
                e.risk.age = int(r["age"], 0, 120); e.risk.rbl = int(r["rbl"], 0, 100)
                e.risk.vertical = r["vertical"] == true
                e.risk.ridge = maxOf(0, int(r["ridge"], 0, 2)); e.risk.lost = int(r["lost"], 0, 32)
                e.risk.cigs = int(r["cigs"], 0, 200); e.risk.diabetes = r["diabetes"] == true
                e.risk.hba1c = int(r["hba1c"], 30, 200); e.risk.progress = maxOf(0, int(r["progress"], 0, 3))
                e.risk.rehab = r["rehab"] == true; e.risk.treated = r["treated"] == true
            }
            (m["teeth"] as? Map<*, *>)?.forEach { (k, v) ->
                val t = e.teeth[(k as? String)?.toIntOrNull() ?: 0]
                if (t != null && v is Map<*, *>) {
                    t.status = Status.values().firstOrNull { it.code == v["s"] } ?: Status.PRESENT
                    fill(t.pd, v["pd"], 0, PD_MAX); fill(t.rec, v["rec"], REC_MIN, REC_MAX); fill(t.furc, v["furc"], 0, 3)
                    flags(t.bop, v["bop"]); flags(t.sup, v["sup"]); flags(t.plq, v["plq"])
                    t.mob = int(v["mob"], 0, 3); t.ktw = int(v["ktw"], 0, 15); t.calExcluded = v["x"] == true
                }
            }
            return e
        }

        private fun fill(a: IntArray, o: Any?, lo: Int, hi: Int) {
            (o as? List<*>)?.forEachIndexed { i, v -> if (i < a.size) a[i] = int(v, lo, hi) }
        }

        private fun flags(a: BooleanArray, o: Any?) {
            val b = (o as? Number)?.toInt() ?: 0
            for (i in a.indices) a[i] = b shr i and 1 == 1
        }

        fun fromJson(s: String) = fromMap(Json.parse(s) as Map<*, *>)
    }
}

const val PD_MAX = 15
const val REC_MIN = -10
const val REC_MAX = 15

class Patient(var id: String) {
    var name = ""
    var code = ""
    var sex = ""
    var birthYear = NONE
    var phone = ""
    var medical = ""

    fun toMap(): Map<String, Any?> = linkedMapOf("id" to id, "name" to name, "code" to code, "sex" to sex,
        "birthYear" to (if (birthYear == NONE) null else birthYear), "phone" to phone, "medical" to medical)

    companion object {
        fun fromMap(m: Map<*, *>) = Patient(m["id"] as? String ?: "").apply {
            name = m["name"] as? String ?: ""
            code = m["code"] as? String ?: ""
            sex = m["sex"] as? String ?: ""
            birthYear = (m["birthYear"] as? Number)?.toInt()?.takeIf { it in 1900..2100 } ?: NONE
            phone = m["phone"] as? String ?: ""
            medical = m["medical"] as? String ?: ""
        }
    }
}
