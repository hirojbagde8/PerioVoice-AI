package com.periovoice.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** The web and Android engines must agree. The expected answers come from the web engine (tools/make-parity.js). */
class ParityTest {
    private val data = Json.parse(listOf("../shared/parity.json", "shared/parity.json").map { File(it) }.first { it.exists() }.readText()) as Map<*, *>

    @Test fun sameDiagnosisAndFigures() {
        (data["charts"] as List<*>).forEachIndexed { i, c ->
            c as Map<*, *>
            val e = Exam.fromMap(c["exam"] as Map<*, *>); val s = Stats(e)
            assertEquals("chart $i", Json.write(c["dx"]), Json.write(Classifier.classify(e).toMap()))
            assertEquals("chart $i", Json.write(c["stats"]), Json.write(listOf(s.bop, s.plaque, s.meanPd, s.meanCal, s.pd4, s.pd6, s.present, s.missing).map { if (it == NONE) null else it }))
            assertEquals("chart $i", c["exam"], Json.parse(e.toJson()))
        }
    }

    @Test fun sameVoiceResults() {
        (data["voice"] as List<*>).forEachIndexed { i, v ->
            v as Map<*, *>; val o = v["opt"] as Map<*, *>
            val e = Exam("e", "p", "2026-01-01")
            val s = VoiceSession(e, VoiceOptions().apply { universal = o["universal"] == true; archSweep = o["archSweep"] == true; mesialFirst = o["mesialFirst"] == true })
            (v["steps"] as List<*>).forEachIndexed { n, st ->
                st as List<*>
                val r = s.hear(st[0] as String, (st[1] as Long).toInt())
                assertEquals("session $i step $n", Json.write(st), Json.write(listOf(st[0], st[1], r.kind.name, r.say, r.brief, s.tooth, s.aspect, s.slot)))
            }
            assertEquals("session $i", v["exam"], Json.parse(e.toJson()))
        }
    }
}
