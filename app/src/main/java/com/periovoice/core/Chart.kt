package com.periovoice.core

/**
 * The periodontal chart: six sites per tooth, readings above and below a to-scale drawing of each surface.
 * One unit is one dp on screen and is scaled to fit on paper.
 */
class Chart {
    enum class Row(val label: String, val tall: Float) {
        MOB("Mobility", 14f), KTW("Tissue width", 14f), FURC("Furcation", 14f), PLQ("Plaque", 13f), BOP("Bleeding", 13f),
        REC("Recession", 15f), PD("Probing", 17f), CAL("CAL", 15f), ART("", 80f), NUM("", 20f)
    }

    class Band(val row: Row, val upper: Boolean, val aspect: Int, val y: Float, val h: Float)
    class Hit(val tooth: Int, val aspect: Int, val slot: Int, val row: Row)

    val bands = ArrayList<Band>()
    val width = LABEL + 16 * COL + GAP + 4f
    val height: Float

    init {
        var y = 2f
        fun add(upper: Boolean, aspect: Int, vararg rows: Row) { for (r in rows) { bands.add(Band(r, upper, aspect, y, r.tall)); y += r.tall } }
        add(true, BUCCAL, Row.MOB, Row.KTW, Row.FURC, Row.PLQ, Row.BOP, Row.REC, Row.PD, Row.CAL, Row.ART, Row.NUM)
        add(true, ORAL, Row.ART, Row.CAL, Row.PD, Row.REC, Row.BOP, Row.PLQ, Row.FURC)
        y += 16f
        add(false, ORAL, Row.FURC, Row.PLQ, Row.BOP, Row.REC, Row.PD, Row.CAL, Row.ART, Row.NUM)
        add(false, BUCCAL, Row.ART, Row.CAL, Row.PD, Row.REC, Row.BOP, Row.PLQ, Row.FURC, Row.KTW, Row.MOB)
        height = y + 2f
    }

    fun colX(i: Int) = LABEL + i * COL + if (i >= 8) GAP else 0f

    fun hit(x: Float, y: Float): Hit? {
        val b = bands.firstOrNull { y >= it.y && y < it.y + it.h } ?: return null
        for (i in 0..15) if (x >= colX(i) && x < colX(i) + COL) {
            val f = (if (b.upper) Teeth.UPPER else Teeth.LOWER)[i]
            return Hit(f, b.aspect, site(f, ((x - colX(i)) / (COL / 3)).toInt().coerceIn(0, 2)), b.row)
        }
        return null
    }

    /** The rectangle of one tooth surface: x, y, width, height. */
    fun area(tooth: Int, aspect: Int): FloatArray {
        val up = Teeth.isUpper(tooth)
        val i = (if (up) Teeth.UPPER else Teeth.LOWER).indexOf(tooth)
        val own = bands.filter { it.upper == up && it.aspect == aspect && it.row != Row.NUM }
        return floatArrayOf(colX(i), own.first().y, COL, own.last().y + own.last().h - own.first().y)
    }

    /** Site (mesial, mid, distal) shown in column [k] of a tooth, left to right on the page. */
    private fun site(f: Int, k: Int) = if (Teeth.onRight(f)) 2 - k else k

    fun draw(p: Pen, e: Exam, skin: Skin, universal: Boolean, curTooth: Int = 0, curAspect: Int = 0, curSite: Int = -1) {
        val right = colX(15) + COL
        for (b in bands) {
            if (b.row == Row.NUM) p.rect(0f, b.y + 1, right, b.h - 2, skin.soft, r = 5f)
            else if (b.row == Row.PD) p.rect(0f, b.y, right, b.h, skin.tint)
        }
        if (curTooth != 0) { val a = area(curTooth, curAspect); p.rect(a[0], a[1], a[2], a[3], skin.soft, r = 4f) }
        for (b in bands) {
            when (b.row) {
                Row.ART -> art(p, e, b, skin)
                Row.NUM -> {
                    p.text(if (b.upper) "Upper" else "Lower", 4f, b.y + 14f, 10.5f, skin.ink, 0, true)
                    eachTooth(b) { f, x -> val t = e.t(f)
                        if (f == curTooth) p.rect(x + 5, b.y + 1.5f, COL - 10, b.h - 3, skin.brand, r = 5f)
                        p.text(Teeth.label(f, universal), x + COL / 2, b.y + 14.2f, 11.5f,
                            if (f == curTooth) skin.onBrand else if (t.status == Status.MISSING) skin.mute else skin.ink, 1, true) }
                }
                else -> cells(p, e, b, skin, curTooth, curAspect, curSite)
            }
        }
        // Column rules, heavier at the midline.
        for (up in arrayOf(true, false)) {
            val arch = bands.filter { it.upper == up }
            val top = arch.first().y; val end = arch.last().y + arch.last().h
            for (i in 0..15) p.line(colX(i), top, colX(i), end, skin.line, 0.5f)
            p.line(right, top, right, end, skin.line, 0.5f)
            p.line(colX(8) - GAP, top, colX(8) - GAP, end, skin.line, 0.5f)
        }
    }

    private inline fun eachTooth(b: Band, f: (Int, Float) -> Unit) {
        (if (b.upper) Teeth.UPPER else Teeth.LOWER).forEachIndexed { i, t -> f(t, colX(i)) }
    }

    private fun cells(p: Pen, e: Exam, b: Band, skin: Skin, curTooth: Int, curAspect: Int, curSite: Int) {
        val base = b.y + b.h / 2 + 3.6f
        p.text(b.row.label, 4f, base, 9f, skin.mute)
        p.line(LABEL, b.y, colX(15) + COL, b.y, skin.line, 0.4f)
        eachTooth(b) { f, x ->
            val t = e.t(f)
            if (t.status == Status.MISSING) return@eachTooth
            val mid = x + COL / 2
            when (b.row) {
                Row.MOB -> if (t.mob != NONE) p.text(t.mob.toString(), mid, base, 10f, skin.ink, 1, t.mob >= 2)
                Row.KTW -> if (b.aspect == BUCCAL && t.ktw != NONE) p.text(t.ktw.toString(), mid, base, 10f, skin.ink, 1)
                Row.FURC -> for (en in Teeth.furcations(f)) if ((en == 0) == (b.aspect == BUCCAL) && t.furc[en] > 0 && t.status == Status.PRESENT) {
                    val k = if (en == 0 || en == 3) 1 else (0..2).first { site(f, it) == (if (en == 1) MESIAL else DISTAL) }
                    furcMark(p, x + COL * (k * 2 + 1) / 6, b.y + b.h / 2, t.furc[en], skin.ink)
                }
                else -> for (k in 0..2) {
                    val s = site(f, k); val n = b.aspect * 3 + s
                    val cx = x + COL * (k * 2 + 1) / 6
                    val cur = f == curTooth && b.aspect == curAspect && s == curSite
                    when (b.row) {
                        Row.PLQ -> if (t.plq[n]) p.rect(cx - 3, b.y + 3.5f, 6f, 6f, Clinical.PLAQUE, r = 1.5f)
                        Row.BOP -> { if (t.bop[n]) p.circle(cx, b.y + b.h / 2, 3.4f, Clinical.BLOOD)
                            if (t.sup[n]) p.circle(cx, b.y + b.h / 2, if (t.bop[n]) 1.5f else 3.4f, Clinical.PUS) }
                        Row.PD -> {
                            val v = t.pd[n]
                            if (v >= 4) p.rect(cx - COL / 6 + 0.6f, b.y + 1.5f, COL / 3 - 1.2f, b.h - 3, if (v >= 6) Clinical.RED_BG else Clinical.AMBER_BG, r = 2.5f)
                            if (cur) p.rect(cx - COL / 6 + 0.3f, b.y + 0.8f, COL / 3 - 0.6f, b.h - 1.6f, 0, skin.brand, 1.6f, 3f)
                            if (v == NONE) p.text("·", cx, base, 11f, skin.mute, 1)
                            else p.text(v.toString(), cx, base + 0.4f, if (v > 9) 9.5f else 11.5f, if (v >= 6) Clinical.RED else if (v >= 4) Clinical.AMBER else skin.ink, 1, true)
                        }
                        Row.REC -> if (t.rec[n] != NONE) p.text(t.rec[n].toString().replace("-", "−"), cx, base, 10f, skin.ink, 1)
                        else -> { val v = t.cal(n); if (v != NONE) p.text(v.toString(), cx, base, if (v > 9) 9f else 10f, if (v >= 5) Clinical.RED_BG else skin.ink, 1, v >= 3) }
                    }
                }
            }
        }
    }

    /** Hamp: degree I open circle, II half filled, III filled. */
    private fun furcMark(p: Pen, x: Float, y: Float, d: Int, ink: Int) {
        val r = 4f
        p.circle(x, y, r, if (d == 3) ink else 0xFFFFFFFF.toInt(), ink, 1.1f)
        if (d == 2) p.shape(Shape().move(x, y - r).curve(x + r * 1.33f, y - r, x + r * 1.33f, y + r, x, y + r).close(), ink)
    }

    // ---- The tooth drawing ----

    private fun art(p: Pen, e: Exam, b: Band, skin: Skin) {
        // Crowns face the tooth numbers in the middle of each arch, roots point away.
        val rootsUp = if (b.upper) b.aspect == BUCCAL else b.aspect == ORAL
        val s = if (rootsUp) -1f else 1f
        val cej = if (rootsUp) b.y + b.h - CROWN * MM else b.y + CROWN * MM
        fun y(mm: Float) = cej + s * mm * MM
        val right = colX(15) + COL
        for (mm in 2..14 step 2) p.line(LABEL, y(mm.toFloat()), right, y(mm.toFloat()), skin.line, if (mm % 4 == 0) 0.7f else 0.35f)
        val word = if (b.aspect == BUCCAL) "Buccal" else if (b.upper) "Palatal" else "Lingual"
        p.text(word, 4f, y(6f) + 4f, 11.5f, skin.ink, 0, true)

        eachTooth(b) { f, x ->
            val t = e.t(f); val c = x + COL / 2
            when (t.status) {
                Status.MISSING -> { p.line(c - 9, y(-5f), c + 9, y(9f), skin.mute, 1.2f); p.line(c + 9, y(-5f), c - 9, y(9f), skin.mute, 1.2f) }
                Status.IMPLANT -> implant(p, f, c, ::y)
                else -> tooth(p, f, b.aspect, c, ::y)
            }
        }
        p.line(LABEL, cej, right, cej, 0x66806A50, 0.6f)

        // Gingiva and probing, one continuous line per run of teeth.
        val arch = if (b.upper) Teeth.UPPER else Teeth.LOWER
        var i = 0
        while (i < 16) {
            if (e.t(arch[i]).status == Status.MISSING) { i++; continue }
            var j = i
            while (j < 16 && e.t(arch[j]).status != Status.MISSING && !(j == 8 && i < 8)) j++
            gums(p, e, b, arch, i, j, ::y)
            i = j
        }
    }

    private fun gums(p: Pen, e: Exam, b: Band, arch: IntArray, from: Int, to: Int, y: (Float) -> Float) {
        val xs = ArrayList<Float>(); val margin = ArrayList<Float>(); val known = ArrayList<Boolean>(); val pd = ArrayList<Int>()
        for (i in from until to) for (k in 0..2) {
            val t = e.t(arch[i]); val n = b.aspect * 3 + site(arch[i], k)
            xs.add(colX(i) + COL * (k * 2 + 1) / 6)
            known.add(t.rec[n] != NONE)
            margin.add(if (t.rec[n] != NONE) t.rec[n].toFloat().coerceIn(-CROWN, 14f) else -1f)
            pd.add(t.pd[n])
        }
        val fill = wave(xs, margin, y, colX(from), colX(to - 1) + COL)
        fill.line(colX(to - 1) + COL, y(15f)).line(colX(from), y(15f)).close()
        p.shape(fill, Clinical.GUM)
        for (i in xs.indices) if (pd[i] != NONE) {
            val end = (margin[i] + pd[i]).coerceAtMost(15f)
            val a = minOf(y(margin[i]), y(end)); val h = Math.abs(y(end) - y(margin[i]))
            p.rect(xs[i] - 3.4f, a, 6.8f, h, if (pd[i] >= 6) 0xCCC3261B.toInt() else if (pd[i] >= 4) 0xCCF0A020.toInt() else Clinical.SHALLOW, r = 1.6f)
            p.line(xs[i] - 5.2f, y(end), xs[i] + 5.2f, y(end), Clinical.BASE, 1.3f)
        }
        p.shape(wave(xs, margin, y, colX(from), colX(to - 1) + COL), 0, Clinical.GUM_LINE, 1.5f, known.none { it })
    }

    private fun wave(xs: List<Float>, mm: List<Float>, y: (Float) -> Float, x0: Float, x1: Float): Shape {
        val s = Shape().move(x0, y(mm[0])).line(xs[0], y(mm[0]))
        for (i in 1 until xs.size) { val h = (xs[i] + xs[i - 1]) / 2; s.curve(h, y(mm[i - 1]), h, y(mm[i]), xs[i], y(mm[i])) }
        return s.line(x1, y(mm.last()))
    }

    private fun tooth(p: Pen, f: Int, aspect: Int, c: Float, y: (Float) -> Float) {
        val u = f % 10
        val up = Teeth.isUpper(f)
        val w = COL * 0.46f * (0.55f + 0.45f * WIDTH[(if (up) 0 else 8) + u - 1] / 11f)
        val d = if (Teeth.onRight(f)) -1f else 1f // towards distal
        fun x(k: Float) = c + k * w
        fun root(a: Float, z: Float, apex: Float, len: Float) = Shape().move(x(a), y(-0.3f))
            .curve(x(a), y(len * 0.45f), x(apex) - w * 0.2f, y(len * 0.95f), x(apex), y(len))
            .curve(x(apex) + w * 0.2f, y(len * 0.95f), x(z), y(len * 0.45f), x(z), y(-0.3f)).close()
        fun put(s: Shape, back: Boolean = false) = p.shape(s, if (back) Clinical.BACK else Clinical.DENTIN, Clinical.EDGE, 0.8f)

        if (u >= 6) {
            val len = if (u == 8) 11f else 12.5f
            if (up && aspect == ORAL) {
                put(root(-0.88f, 0f, -0.62f, len - 1.5f), true); put(root(0f, 0.88f, 0.62f, len - 1.5f), true)
                put(root(-0.55f, 0.55f, 0.06f * d, len + 0.5f))
            } else {
                if (up) put(root(-0.4f, 0.4f, 0f, len - 1f), true)
                val furc = 3.8f
                val s = Shape().move(x(-0.88f), y(-0.3f))
                    .curve(x(-0.92f), y(len * 0.5f), x(-0.8f + 0.1f * d), y(len * 0.95f), x(-0.56f + 0.12f * d), y(len))
                    .curve(x(-0.3f + 0.1f * d), y(len * 0.9f), x(-0.22f), y(furc + 1), x(0f), y(furc))
                    .curve(x(0.22f), y(furc + 1), x(0.3f + 0.1f * d), y(len * 0.9f), x(0.56f + 0.12f * d), y(len))
                    .curve(x(0.8f + 0.1f * d), y(len * 0.95f), x(0.92f), y(len * 0.5f), x(0.88f), y(-0.3f)).close()
                put(s)
            }
        } else if (up && u == 4) {
            put(root(-0.5f, 0.75f, 0.35f, 12f), true); put(root(-0.78f, 0.6f, -0.12f, 13f))
        } else put(root(-0.78f, 0.78f, 0.14f * d, if (u == 3) 14.5f else if (up) 13f else 12.5f))

        val h = -(if (u == 3) 9.6f else if (u <= 2) (if (up) 9.8f else 8.8f) else if (u >= 6) 7.4f else 8.2f)
        val s = Shape().move(x(-0.84f), y(0f)).curve(x(-1.0f), y(h * 0.3f), x(-1.02f), y(h * 0.5f), x(-0.95f), y(h * 0.82f))
        when {
            u >= 6 -> s.curve(x(-0.9f), y(h * 1.02f), x(-0.6f), y(h * 1.08f), x(-0.46f), y(h)).curve(x(-0.3f), y(h * 0.9f), x(-0.16f), y(h * 0.88f), x(0f), y(h * 0.86f))
                .curve(x(0.16f), y(h * 0.88f), x(0.3f), y(h * 0.9f), x(0.46f), y(h)).curve(x(0.6f), y(h * 1.08f), x(0.9f), y(h * 1.02f), x(0.95f), y(h * 0.82f))
            u >= 3 -> s.curve(x(-0.8f), y(h * 0.94f), x(-0.3f), y(h), x(0f), y(h * 1.06f)).curve(x(0.3f), y(h), x(0.8f), y(h * 0.94f), x(0.95f), y(h * 0.82f))
            else -> s.curve(x(-0.93f), y(h * 0.98f), x(-0.8f), y(h), x(-0.6f), y(h)).line(x(0.6f), y(h)).curve(x(0.8f), y(h), x(0.93f), y(h * 0.98f), x(0.95f), y(h * 0.82f))
        }
        s.curve(x(1.02f), y(h * 0.5f), x(1.0f), y(h * 0.3f), x(0.84f), y(0f)).curve(x(0.4f), y(1f), x(-0.4f), y(1f), x(-0.84f), y(0f)).close()
        p.shape(s, Clinical.ENAMEL, Clinical.EDGE, 0.9f)
        if (u >= 6) p.shape(Shape().move(x(0f), y(h * 0.84f)).line(x(0f), y(h * 0.5f)), 0, 0x99B8A48A.toInt(), 0.7f)
    }

    private fun implant(p: Pen, f: Int, c: Float, y: (Float) -> Float) {
        val w = if (f % 10 >= 6) 8f else 6f
        p.shape(Shape().move(c - w, y(0.5f)).line(c - w * 0.86f, y(9.5f)).curve(c - w * 0.7f, y(11.5f), c + w * 0.7f, y(11.5f), c + w * 0.86f, y(9.5f)).line(c + w, y(0.5f)).close(), Clinical.METAL, Clinical.METAL_EDGE, 0.8f)
        for (k in 1..8) p.line(c - w, y(k + 0.6f), c + w, y(k + 1.2f), Clinical.METAL_EDGE, 0.8f)
        val h = -7.6f; val k = w * 1.5f
        p.shape(Shape().move(c - w * 0.9f, y(0f)).curve(c - k, y(h * 0.3f), c - k, y(h * 0.8f), c - k * 0.7f, y(h)).line(c + k * 0.7f, y(h))
            .curve(c + k, y(h * 0.8f), c + k, y(h * 0.3f), c + w * 0.9f, y(0f)).close(), Clinical.ENAMEL, Clinical.EDGE, 0.9f)
    }

    companion object {
        const val LABEL = 66f
        const val COL = 40f
        const val GAP = 8f
        /** Units per millimetre in the drawings; margin and pocket lines are to this scale. */
        const val MM = 3.2f
        const val CROWN = 10f
        /** Mesiodistal crown widths in mm, upper 1–8 then lower 1–8. */
        private val WIDTH = floatArrayOf(8.5f, 6.5f, 7.5f, 7f, 7f, 10f, 9f, 8.5f, 5f, 5.5f, 7f, 7f, 7f, 11f, 10.5f, 10f)
    }
}
