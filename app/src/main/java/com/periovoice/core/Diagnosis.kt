package com.periovoice.core

/** Whole-mouth figures. Percentages use only natural teeth and only sites that were actually probed. */
class Stats(e: Exam) {
    val natural = e.natural()
    val present = natural.size
    val implants = e.teeth.values.count { it.status == Status.IMPLANT }
    val missing = e.teeth.values.count { it.status == Status.MISSING }
    val probed = natural.sumOf { t -> t.pd.count { it != NONE } }
    val calKnown = natural.sumOf { t -> (0..5).count { t.cal(it) != NONE } }
    val fullTeeth = natural.count { t -> t.pd.all { it != NONE } }
    private val bopSites = natural.sumOf { t -> (0..5).count { t.bop[it] && t.pd[it] != NONE } }
    private val plqSites = natural.sumOf { t -> (0..5).count { t.plq[it] && t.pd[it] != NONE } }
    val pusSites = natural.sumOf { t -> t.sup.count { it } }
    val plaqueRecorded = natural.any { t -> t.plq.any { it } }
    /** Tenths of a percent, or NONE when nothing was probed. */
    val bop = ratio(bopSites * 1000, probed)
    val plaque = if (plaqueRecorded) ratio(plqSites * 1000, probed) else NONE
    val maxPd = natural.maxOfOrNull { t -> t.pd.max() }?.takeIf { it >= 0 } ?: NONE
    /** Hundredths of a millimetre. */
    val meanPd = ratio(natural.sumOf { t -> t.pd.filter { it != NONE }.sum() } * 100, probed)
    val meanCal = ratio(natural.sumOf { t -> (0..5).map { t.cal(it) }.filter { it != NONE }.sum() } * 100, calKnown)
    val pd4 = natural.sumOf { t -> t.pd.count { it >= 4 } }
    val pd6 = natural.sumOf { t -> t.pd.count { it >= 6 } }

    companion object {
        fun ratio(n: Int, d: Int) = if (d == 0) NONE else (2 * n + d) / (2 * d)
        fun pct(v: Int) = if (v == NONE) "–" else "${v / 10}.${v % 10}%"
        fun mm(v: Int) = if (v == NONE) "–" else "${v / 100}.${(v % 100).toString().padStart(2, '0')}"
    }
}

/** A suggestion for the clinician to confirm, with the findings behind it. */
class Dx(val kind: String, val title: String) {
    var stage = 0
    var grade = ""
    var extent = ""
    var status = ""
    val reasons = ArrayList<String>()
    /** Findings that could raise the stage and need a clinical decision. */
    val checks = ArrayList<String>()
    /** Missing information. */
    val gaps = ArrayList<String>()

    fun toMap() = linkedMapOf("kind" to kind, "title" to title, "stage" to stage, "grade" to grade, "extent" to extent,
        "status" to status, "reasons" to reasons, "checks" to checks, "gaps" to gaps)
}

/**
 * 2017 World Workshop (AAP/EFP) classification of periodontal diseases, with the BSP implementation
 * wording for current disease status. Tonetti, Greenwell and Kornman 2018; Dietrich et al. 2019.
 */
object Classifier {
    private val ROMAN = arrayOf("", "I", "II", "III", "IV")
    private val INTER = intArrayOf(0, 2, 3, 5)

    private fun interCal(t: Tooth) = INTER.maxOf { t.cal(it) }

    fun classify(e: Exam): Dx {
        val s = Stats(e)
        val r = e.risk
        val gaps = ArrayList<String>()
        if (s.probed == 0) return Dx("none", "No probing depths charted yet").apply { gaps.add("Chart probing depths at six sites per tooth.") }
        if (s.fullTeeth < s.present) gaps.add("${s.fullTeeth} of ${s.present} teeth have all six probing depths. Percentages cover probed sites only.")
        if (s.calKnown < s.probed) gaps.add("Recession is missing at ${s.probed - s.calKnown} probed sites, so CAL is unknown there.")

        val usable = s.natural.filter { !it.calExcluded }
        val inter = usable.filter { interCal(it) >= 1 }
        val interCase = inter.any { a -> inter.any { b -> a !== b && !Teeth.adjacent(a.fdi, b.fdi) } }
        val facial = usable.filter { t -> intArrayOf(1, 4).any { t.cal(it) >= 3 && t.pd[it] > 3 } }
        val facialCase = facial.size >= 2

        if (!interCase && !facialCase && !r.treated) return notPeriodontitis(s, gaps)

        val reasons = ArrayList<String>()
        val checks = ArrayList<String>()
        if (interCase) reasons.add("Interdental CAL at ${inter.size} teeth, at least two of them non-adjacent.")
        else if (facialCase) reasons.add("Buccal or oral CAL of 3 mm or more with pockets over 3 mm at ${facial.size} teeth.")
        else reasons.add("Known periodontitis patient.")

        // Severity: interdental CAL first, bone loss when CAL is not available.
        var perTooth: (Tooth) -> Int = { interCal(it) }
        var worst = usable.maxOfOrNull { perTooth(it) } ?: NONE
        var severity: Int
        val byBone = if (r.rbl == NONE) 0 else if (r.rbl < 15) 1 else if (r.rbl <= 33) 2 else 3
        if (worst >= 1) {
            severity = bySeverity(worst)
            reasons.add("Greatest interdental CAL $worst mm: severity of Stage ${roman34(severity)}.")
            if (byBone > severity) checks.add("Bone loss of ${r.rbl}% points to a higher stage than CAL does.")
        } else if (byBone > 0) {
            severity = byBone
            reasons.add("Bone loss ${r.rbl}% of root length: severity of Stage ${roman34(severity)}.")
        } else if (facialCase) {
            perTooth = { t -> maxOf(t.cal(1), t.cal(4)) }
            worst = facial.maxOf { perTooth(it) }
            severity = bySeverity(worst)
            reasons.add("Greatest buccal or oral CAL $worst mm, used because no interdental CAL was found.")
        } else severity = 0

        var stage = severity
        fun raise(to: Int, why: String) { if (stage < to) stage = to; reasons.add(why) }
        val maxPd = usable.maxOfOrNull { it.pd.max() } ?: NONE
        if (severity > 0) {
            if (maxPd >= 6) raise(3, "Deepest probing depth $maxPd mm (6 mm or more: Stage III complexity).")
            else if (maxPd == 5) raise(2, "Deepest probing depth 5 mm (Stage II complexity).")
            val furc = usable.filter { t -> t.furc.any { it >= 2 } }
            if (furc.isNotEmpty()) raise(3, "Furcation degree II or III at ${furc.size} ${if (furc.size == 1) "tooth" else "teeth"}.")
            if (r.vertical) raise(3, "Vertical bone loss of 3 mm or more.")
            if (r.ridge == 1) raise(3, "Moderate ridge defect.")
            if (r.lost in 1..4) raise(3, "${r.lost} ${if (r.lost == 1) "tooth" else "teeth"} lost to periodontitis.")
            if (r.lost >= 5) raise(4, "${r.lost} teeth lost to periodontitis (5 or more: Stage IV).")
            if (r.ridge == 2) raise(4, "Severe ridge defect.")
            if (stage >= 3 && r.rehab) raise(4, "Complex rehabilitation needed.")
            if (stage == 3) {
                val mobile = usable.count { it.mob >= 2 }
                if (mobile > 0) checks.add("Mobility degree 2 or more at $mobile ${if (mobile == 1) "tooth" else "teeth"}: Stage IV if this is secondary occlusal trauma.")
                if (s.present < 20) checks.add("${s.present} natural teeth left (under 20): Stage IV if fewer than 10 opposing pairs remain.")
            }
            if (r.lost == NONE && s.missing > 0) gaps.add("${s.missing} missing: enter how many teeth were lost to periodontitis.")
        } else gaps.add("Staging needs interdental CAL or radiographic bone loss.")

        // Extent: share of teeth at the severity that defines the stage.
        val limit = intArrayOf(0, 1, 3, 5)[severity]
        val hit = if (worst >= 1 && severity > 0) usable.filter { perTooth(it) >= limit } else emptyList()
        var extent = ""
        if (hit.isNotEmpty()) {
            val pct = Stats.ratio(hit.size * 100, s.present)
            val firstMolar = hit.any { it.fdi % 10 == 6 }
            val incisor = hit.any { Teeth.isIncisor(it.fdi) }
            extent = if (firstMolar && incisor && hit.all { it.fdi % 10 == 6 || Teeth.isIncisor(it.fdi) }) "molar–incisor pattern"
                else if (hit.size * 10 < s.present * 3) "localised" else "generalised"
            reasons.add("CAL of $limit mm or more at ${hit.size} of ${s.present} teeth ($pct%): $extent.")
        }

        val grade = grade(r, reasons, gaps)

        // Current status, BSP implementation of the 2017 classification.
        val bleedingPocket = s.natural.any { t -> (0..5).any { t.pd[it] >= 4 && t.bop[it] } }
        val status = if (s.maxPd >= 5 || bleedingPocket) "currently unstable" else if (s.bop < 100) "currently stable" else "currently in remission"
        reasons.add(when (status) {
            "currently unstable" -> if (s.maxPd >= 5) "Pocket of 5 mm or more present: unstable." else "Bleeding pocket of 4 mm present: unstable."
            "currently stable" -> "Bleeding under 10%, no pocket over 4 mm and no bleeding 4 mm site: stable."
            else -> "Bleeding 10% or more, no pocket over 4 mm and no bleeding 4 mm site: remission."
        })

        val parts = ArrayList<String>()
        parts.add("Periodontitis")
        if (extent != "") parts.add(extent)
        if (stage > 0) parts.add("Stage ${ROMAN[stage]}")
        parts.add("Grade $grade")
        parts.add(status)
        return Dx("periodontitis", parts.joinToString(", ")).also {
            it.stage = stage; it.grade = grade; it.extent = extent; it.status = status
            it.reasons.addAll(reasons); it.checks.addAll(checks); it.gaps.addAll(gaps)
        }
    }

    private fun bySeverity(cal: Int) = if (cal <= 2) 1 else if (cal <= 4) 2 else 3
    private fun roman34(s: Int) = if (s == 3) "III or IV" else ROMAN[s]

    private fun grade(r: Risk, reasons: MutableList<String>, gaps: MutableList<String>): String {
        var g: Int
        if (r.progress > 0) {
            g = r.progress - 1
            reasons.add(arrayOf("No loss over five years: Grade A.", "Loss under 2 mm over five years: Grade B.", "Loss of 2 mm or more over five years: Grade C.")[g])
        } else if (r.rbl != NONE && r.age != NONE && r.age > 0) {
            val q = Stats.ratio(r.rbl * 100, r.age)
            g = if (r.rbl * 4 < r.age) 0 else if (r.rbl <= r.age) 1 else 2
            reasons.add("Bone loss divided by age is ${q / 100}.${(q % 100).toString().padStart(2, '0')}: Grade ${"ABC"[g]}.")
        } else {
            g = 1
            gaps.add("Grade B is assumed. Add bone loss and age, or five-year progression, to grade properly.")
        }
        if (r.cigs >= 10) { g = 2; reasons.add("Smokes 10 or more cigarettes a day: Grade C.") }
        else if (r.cigs >= 1) { if (g < 1) g = 1; reasons.add("Smokes under 10 cigarettes a day: at least Grade B.") }
        if (r.diabetes) {
            if (r.hba1c == NONE) { if (g < 1) g = 1; gaps.add("Diabetes noted without HbA1c. 7.0% or more makes it Grade C.") }
            else if (r.hba1c >= 70) { g = 2; reasons.add("Diabetes with HbA1c 7.0% or more: Grade C.") }
            else { if (g < 1) g = 1; reasons.add("Diabetes with HbA1c under 7.0%: at least Grade B.") }
        }
        return "ABC"[g].toString()
    }

    private fun notPeriodontitis(s: Stats, gaps: List<String>): Dx {
        val loss = s.natural.any { t -> (0..5).any { t.cal(it) >= 1 } }
        val bed = if (loss) "reduced periodontium" else "intact periodontium"
        val bleed = "Bleeding on probing ${Stats.pct(s.bop)} of probed sites."
        if (s.maxPd >= 4 && s.calKnown == 0) return Dx("need_cal", "Pockets present: chart recession to classify").apply {
            reasons.add("Deepest probing depth ${s.maxPd} mm."); reasons.add(bleed)
            this.gaps.addAll(gaps)
        }
        val gingivitis = s.bop >= 100
        val title = if (gingivitis) (if (s.bop <= 300) "Localised" else "Generalised") + " gingivitis, " + bed
            else if (s.maxPd >= 4) "Pockets without attachment loss, $bed" else "Periodontal health, $bed"
        return Dx(if (gingivitis) "gingivitis" else if (s.maxPd >= 4) "review" else "health", title).apply {
            reasons.add("No periodontitis pattern of attachment loss charted."); reasons.add(bleed)
            if (s.maxPd >= 4) checks.add("Deepest probing depth ${s.maxPd} mm: check for a pseudo-pocket or early periodontitis.")
            else reasons.add("All probing depths 3 mm or less.")
            this.gaps.addAll(gaps)
        }
    }
}
