package com.periovoice.core

/** A made-up patient with two visits, so the app can be tried without real data. */
object Sample {
    private class Dice(var seed: Long) {
        fun next(): Double { seed = (seed * 1103515245 + 12345) % 2147483648L; return seed / 2147483648.0 }
        fun bell() = next() + next() + next() - 1.5
    }

    fun patient() = Patient("sample").apply { name = "Sample patient"; code = "DEMO"; sex = "Female"; birthYear = 1980 }

    fun exams(year: Int): List<Exam> {
        val d = Dice(77)
        return listOf(make(d, "sample-1", "$year-08-14", "Baseline", 1.0), make(d, "sample-2", "$year-12-02", "Re-evaluation", 0.6))
    }

    private fun make(d: Dice, id: String, date: String, type: String, sev: Double): Exam {
        val e = Exam(id, "sample", date); e.type = type
        for (t in e.teeth.values) {
            val u = t.fdi % 10
            if (u == 8 || t.fdi == 25) { t.status = Status.MISSING; continue }
            if (t.fdi == 36) t.status = Status.IMPLANT
            for (i in 0..5) {
                val inter = i % 3 != 1
                t.pd[i] = Math.round(2.3 + ((if (u >= 6) 2 else 0) + (if (inter) 1 else -1)) * sev + d.bell() * 1.3).toInt().coerceIn(1, 8)
                t.rec[i] = Math.round((if (inter) 0.4 else 0.8) + d.bell()).toInt().coerceAtLeast(-1)
                t.bop[i] = d.next() < if (t.pd[i] >= 4) 0.55 else 0.12 * sev
                t.sup[i] = t.pd[i] >= 6 && d.next() < 0.3
                t.plq[i] = inter && d.next() < 0.4 * sev
            }
            if (u == 1 || u == 3 || u == 4) t.ktw = 2 + (d.next() * 4).toInt()
        }
        intArrayOf(2, 1, 2).copyInto(e.t(16).furc); e.t(46).furc[0] = 2; e.t(46).furc[3] = 1
        e.t(31).mob = if (sev > 0.8) 2 else 1; e.t(41).mob = e.t(31).mob
        e.risk.age = 46; e.risk.rbl = 38; e.risk.vertical = true; e.risk.lost = 1; e.risk.cigs = 0
        return e
    }
}
