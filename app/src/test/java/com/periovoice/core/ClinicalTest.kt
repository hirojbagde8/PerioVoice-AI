package com.periovoice.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Worked examples of the 2017 World Workshop classification and of the charting rules. */
class ClinicalTest {
    /** Every tooth healthy: 2 mm probing, margin 2 mm above the CEJ, third molars missing. */
    private fun healthy() = Exam("e", "p", "2026-01-01").apply {
        for (t in teeth.values) { if (t.fdi % 10 == 8) t.status = Status.MISSING else { t.pd.fill(2); t.rec.fill(-2) } }
    }
    private fun Exam.loss(f: Int, pd: Int, rec: Int) { for (i in intArrayOf(0, 2)) { t(f).pd[i] = pd; t(f).rec[i] = rec } }
    private fun Exam.bleed(sites: Int) { var n = sites; for (t in natural()) for (i in 0..5) if (n > 0) { t.bop[i] = true; n-- } }
    private fun dx(e: Exam) = Classifier.classify(e)

    @Test fun calIsProbingPlusRecession() {
        val t = Tooth(16); t.pd[0] = 5; assertEquals(NONE, t.cal(0))
        t.rec[0] = 2; assertEquals(7, t.cal(0))
        t.rec[0] = -3; assertEquals(2, t.cal(0))
        t.rec[0] = -6; assertEquals(0, t.cal(0))
        t.status = Status.IMPLANT; assertEquals(NONE, t.cal(0))
    }

    @Test fun healthAndGingivitisThresholds() {
        // 28 teeth, 168 sites: 16 is 9.5%, 17 is 10.1%, 50 is 29.8%, 51 is 30.4%
        assertEquals("health", dx(healthy().apply { bleed(16) }).kind)
        assertEquals("Localised gingivitis, intact periodontium", dx(healthy().apply { bleed(17) }).title)
        assertEquals("Localised gingivitis, intact periodontium", dx(healthy().apply { bleed(50) }).title)
        assertEquals("Generalised gingivitis, intact periodontium", dx(healthy().apply { bleed(51) }).title)
    }

    @Test fun caseNeedsTwoNonAdjacentTeeth() {
        assertFalse(dx(healthy().apply { loss(16, 4, 0) }).kind == "periodontitis")
        assertFalse(dx(healthy().apply { loss(16, 4, 0); loss(17, 4, 0) }).kind == "periodontitis")
        assertTrue(dx(healthy().apply { loss(16, 4, 0); loss(14, 4, 0) }).kind == "periodontitis")
        // 11 and 21 are neighbours across the midline
        assertFalse(dx(healthy().apply { loss(11, 4, 0); loss(21, 4, 0) }).kind == "periodontitis")
    }

    @Test fun buccalCriterion() {
        val e = healthy(); for (f in intArrayOf(33, 34)) { e.t(f).pd[1] = 4; e.t(f).rec[1] = 0 }
        assertEquals("periodontitis", dx(e).kind)
        val r = healthy(); for (f in intArrayOf(33, 34)) { r.t(f).pd[1] = 2; r.t(f).rec[1] = 3 }
        assertFalse("recession without pocketing", dx(r).kind == "periodontitis")
    }

    @Test fun stageFollowsCalThenComplexity() {
        fun stage(pd: Int, rec: Int, change: Exam.() -> Unit = {}) = dx(healthy().apply { loss(16, pd, rec); loss(36, pd, rec); change() }).stage
        assertEquals(1, stage(3, -1)); assertEquals(2, stage(4, 0)); assertEquals(3, stage(4, 1))
        assertEquals("5 mm pocket raises Stage I to II", 2, stage(5, -3))
        assertEquals("6 mm pocket raises Stage II to III", 3, stage(6, -2))
        assertEquals("furcation II", 3, stage(4, 0) { t(46).furc[0] = 2 })
        assertEquals("furcation I does not", 2, stage(4, 0) { t(46).furc[0] = 1 })
        assertEquals(3, stage(4, 0) { risk.lost = 4 }); assertEquals(4, stage(4, 0) { risk.lost = 5 })
        assertEquals(4, stage(5, 1) { risk.rehab = true })
        assertEquals("rehabilitation alone does not lift Stage II", 2, stage(4, 0) { risk.rehab = true })
        assertTrue(dx(healthy().apply { loss(16, 6, 0); loss(36, 6, 0); t(16).mob = 2 }).checks.any { "Stage IV" in it })
    }

    @Test fun extentUsesThirtyPercent() {
        fun extent(vararg f: Int) = dx(healthy().apply { f.forEach { loss(it, 4, 0) } }).extent
        assertEquals("localised", extent(17, 15, 13, 23, 25, 27, 37, 35)) // 8 of 28 = 28.6%
        assertEquals("generalised", extent(17, 15, 13, 23, 25, 27, 37, 35, 33)) // 32.1%
        assertEquals("molar–incisor pattern", extent(16, 26, 36, 46, 11, 31))
    }

    @Test fun grades() {
        fun grade(change: Risk.() -> Unit) = dx(healthy().apply { loss(16, 4, 1); loss(36, 4, 1); risk.change() }).grade
        assertEquals("B", grade {})
        assertEquals("A", grade { rbl = 10; age = 50 }); assertEquals("B", grade { rbl = 40; age = 50 }); assertEquals("B", grade { rbl = 50; age = 50 }); assertEquals("C", grade { rbl = 60; age = 50 })
        assertEquals("B", grade { progress = 1; cigs = 5 }); assertEquals("C", grade { progress = 1; cigs = 10 })
        assertEquals("B", grade { progress = 1; diabetes = true; hba1c = 69 }); assertEquals("C", grade { progress = 1; diabetes = true; hba1c = 70 })
    }

    @Test fun currentStatus() {
        fun status(change: Exam.() -> Unit) = dx(healthy().apply { loss(16, 3, 1); loss(36, 3, 1); change() }).status
        assertEquals("currently stable", status {}); assertEquals("currently in remission", status { bleed(20) })
        assertEquals("currently stable", status { t(16).pd[0] = 4 })
        assertEquals("currently unstable", status { t(16).pd[0] = 4; t(16).bop[0] = true }); assertEquals("currently unstable", status { t(16).pd[0] = 5 })
    }

    @Test fun nonPeriodontalLossIsLeftOut() {
        val e = healthy().apply { loss(16, 6, 1); loss(36, 6, 1); t(16).calExcluded = true }
        assertFalse(dx(e).kind == "periodontitis")
    }

    @Test fun unknownRecessionIsNotZero() {
        val e = healthy(); for (t in e.natural()) { t.pd.fill(4); t.rec.fill(NONE) }
        assertEquals("need_cal", dx(e).kind)
    }

    @Test fun numbering() {
        assertEquals(listOf(1, 8, 9, 16, 17, 24, 25, 32), listOf(18, 11, 21, 28, 38, 31, 41, 48).map { Teeth.universal(it) })
        for (n in 1..32) assertEquals(n, Teeth.universal(Teeth.fromUniversal(n)))
    }

    @Test fun voiceFillsSitesInReadingOrder() {
        val e = Exam("e", "p", "d"); val s = VoiceSession(e, VoiceOptions())
        s.hear("tooth one six three two five")
        // Upper right buccal is swept towards the midline: distal, middle, mesial
        assertEquals(listOf(5, 2, 3), e.t(16).pd.toList().subList(0, 3)); assertEquals(15, s.tooth)
        s.hear("bleeding distal"); assertTrue(e.t(16).bop[2]); assertFalse(e.t(15).bop.any { it })
        s.hear("tooth two six four two three"); assertEquals(listOf(4, 2, 3), e.t(26).pd.toList().subList(0, 3))
        s.hear("tooth two six palatal five two three"); assertEquals("palatal is swept back: distal first on the left", listOf(3, 2, 5), e.t(26).pd.toList().subList(3, 6))
    }

    @Test fun soundAlikesFromTheOfflineRecogniser() {
        val e = Exam("e", "p", "d"); val s = VoiceSession(e, VoiceOptions())
        s.hear("number one six"); s.hear("one tooth three"); assertEquals(listOf(3, 2, 1), e.t(16).pd.toList().subList(0, 3))
        s.hear("bleeding me zeal distal"); assertEquals(listOf(true, false, true), e.t(16).bop.toList().subList(0, 3))
        s.hear("for occasion two"); assertEquals(2, e.t(16).furc[0]); s.hear("tooth one six palate all for occasion messy all one"); assertEquals(1, e.t(16).furc[1])
        s.hear("tooth four six link will four four four"); assertEquals(4, e.t(46).pd[4])
    }

    @Test fun partlyFilledSurfaceIsAnnounced() {
        val s = VoiceSession(Exam("e", "p", "d"), VoiceOptions())
        assertEquals("1 8 buccal: 4, 5. 1 more", s.hear("four five").say); assertEquals("1 8 buccal: 5", s.hear("five").say)
    }

    @Test fun unclearSpeechChangesNothing() {
        val e = Exam("e", "p", "d"); val s = VoiceSession(e, VoiceOptions()); val was = e.toJson()
        for (u in listOf("three [unk] two", "tooth one nine", "three two hello", "mobility five", "tooth one three furcation two", "tooth five one")) assertEquals(u, Kind.ERROR, s.hear(u).kind)
        assertEquals(Kind.ASK, s.hear("eleven two three").kind); assertEquals(Kind.ASK, s.hear("three two three", 40).kind)
        assertEquals(was, e.toJson())
        s.hear("eleven two three"); s.hear("yes"); assertEquals(11, e.t(18).pd[2])
        s.hear("undo"); assertEquals(was, e.toJson())
    }

    @Test fun everyThemeColourStaysReadable() {
        for (h in 0..359) for (d in 0..2) for (k in listOf(Skin.own(h, d), Skin.own(h, d).lightHeader().tintedPage())) {
            assertTrue("$h/$d", Skin.contrast(k.brand, k.onBrand) >= 4.5 && Skin.contrast(k.onHead, k.head) >= 4.5 && Skin.contrast(k.mute, k.soft) >= 4.5 && Skin.contrast(k.mute, k.bg) >= 4.5 && Skin.contrast(k.ink, k.soft) >= 7)
        }
        for (k in Skin.ALL) assertTrue(k.name, Skin.contrast(k.brand, k.onBrand) >= 4.5 && Skin.contrast(k.mute, k.soft) >= 4.5)
    }

    @Test fun backupRoundTrip() {
        val sealed = Backup.seal("नमस्ते {}", "correct horse", 2000)
        assertEquals("नमस्ते {}", Backup.open(sealed, "correct horse"))
        assertFalse("नमस्ते" in sealed)
        assertThrows(IllegalArgumentException::class.java) { Backup.open(sealed, "wrong") }
        assertThrows(IllegalArgumentException::class.java) { Backup.open("{}", "x") }
    }

    @Test fun damagedFileCannotPutImpossibleValuesOnTheChart() {
        val e = Exam.fromJson("""{"teeth":{"16":{"s":"P","pd":[99,-4,3,"7",null,2],"mob":9},"99":{}}}""")
        assertEquals(listOf(NONE, NONE, 3, NONE, NONE, 2), e.t(16).pd.toList()); assertEquals(NONE, e.t(16).mob)
    }
}
