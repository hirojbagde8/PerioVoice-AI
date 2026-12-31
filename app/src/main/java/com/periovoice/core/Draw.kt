package com.periovoice.core

/** A vector path in chart units. */
class Shape {
    val ops = ArrayList<Char>()
    val v = ArrayList<Float>()
    fun move(x: Float, y: Float): Shape { ops.add('M'); v.add(x); v.add(y); return this }
    fun line(x: Float, y: Float): Shape { ops.add('L'); v.add(x); v.add(y); return this }
    fun curve(a: Float, b: Float, c: Float, d: Float, x: Float, y: Float): Shape { ops.add('C'); v.addAll(listOf(a, b, c, d, x, y)); return this }
    fun close(): Shape { ops.add('Z'); return this }
}

/** What the chart and the report draw on: an Android canvas, a PDF page, or an image in tests. Colours are ARGB; 0 means none. */
interface Pen {
    fun rect(x: Float, y: Float, w: Float, h: Float, fill: Int, stroke: Int = 0, sw: Float = 0f, r: Float = 0f)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, w: Float)
    fun shape(s: Shape, fill: Int, stroke: Int = 0, sw: Float = 0f, dash: Boolean = false)
    fun circle(x: Float, y: Float, r: Float, fill: Int, stroke: Int = 0, sw: Float = 0f)
    /** [y] is the baseline; [align] is 0 start, 1 centre, 2 end. */
    fun text(s: String, x: Float, y: Float, size: Float, color: Int, align: Int = 0, bold: Boolean = false)
    fun width(s: String, size: Float, bold: Boolean = false): Float
}

/** Who made the app. Shown on the opening screen, in Settings and in small print on reports. */
const val MAKER = "Dr Hiroj Siddharth Bagde"

/** A light colour theme. [tint] is the quiet panel colour; [head] to [bars] colour the header and its tooth mark. */
data class Skin(val id: String, val name: String, val bg: Int, val ink: Int, val mute: Int, val line: Int, val brand: Int, val soft: Int, val tint: Int,
                val head: Int = brand, val onHead: Int = WHITE, val mark: Int = WHITE, val bars: Int = brand) {
    val onBrand get() = WHITE

    /** Light header: ink on a pale band. */
    fun lightHeader() = copy(head = soft, onHead = ink, mark = brand, bars = WHITE)
    /** Tinted pages: the page takes the tint and the panels turn white. */
    fun tintedPage() = copy(bg = tint, tint = WHITE)

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        private fun make(id: String, name: String, vararg c: Int) = c.map { it or 0xFF000000.toInt() }.let { Skin(id, name, WHITE, it[0], it[1], it[2], it[3], it[4], it[5]) }
        val ALL = listOf(
            make("rose", "Rose", 0x3A1220, 0x7D5A64, 0xEAD5D8, 0xB9304F, 0xFBE3E4, 0xFDF3F3), make("mint", "Mint", 0x0B2F2C, 0x4C6E6A, 0xCBE3DF, 0x0A776B, 0xD8F1EC, 0xEFF9F7),
            make("sky", "Sky", 0x10243F, 0x52667F, 0xCFDDEC, 0x1C5FB8, 0xDCEAFB, 0xF0F6FD), make("lilac", "Lilac", 0x261A45, 0x665C82, 0xDDD5EE, 0x6241AD, 0xE9E1F8, 0xF6F2FC),
            own(18, 1).copy(id = "coral", name = "Coral"), own(42, 1).copy(id = "honey", name = "Honey"), own(205, 2).copy(id = "ocean", name = "Ocean"), own(318, 1).copy(id = "orchid", name = "Orchid"))

        /** A theme from the user's own colour: [hue] 0 to 359, [depth] 0 soft, 1 normal, 2 deep. White text on it always stays readable. */
        fun own(hue: Int, depth: Int): Skin {
            val brand = darken(hue, 0.62, 0.60, doubleArrayOf(4.6, 5.8, 8.5)[depth.coerceIn(0, 2)])
            return Skin("own", "My colour", WHITE, hsl(hue, 0.50, 0.14), darken(hue, 0.18, 0.50, 5.8), hsl(hue, 0.35, 0.88), brand, hsl(hue, 0.72, 0.94), hsl(hue, 0.65, 0.975))
        }

        fun of(id: String?, hue: Int = 340, depth: Int = 1) = if (id == "own") own(hue, depth) else ALL.firstOrNull { it.id == id } ?: ALL[0]

        /** Lowers the lightness until the colour reaches the wanted contrast against white. */
        private fun darken(h: Int, s: Double, from: Double, want: Double): Int { var l = from; while (contrast(hsl(h, s, l), WHITE) < want) l -= 0.01; return hsl(h, s, l) }

        fun hsl(h: Int, s: Double, l: Double): Int {
            val a = s * minOf(l, 1 - l)
            fun f(n: Int): Int { val k = (n + h / 30.0) % 12; return Math.floor((l - a * maxOf(-1.0, minOf(k - 3, 9 - k, 1.0))) * 255 + 0.5).toInt() }
            return 0xFF000000.toInt() or (f(0) shl 16) or (f(8) shl 8) or f(4)
        }

        fun contrast(a: Int, b: Int): Double {
            fun lum(c: Int) = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (sh, w) -> val v = (c shr sh and 255) / 255.0; w * if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
            val x = lum(a) + 0.05; val y = lum(b) + 0.05; return maxOf(x, y) / minOf(x, y)
        }
    }
}

/** Clinical colours, the same in every theme and on paper. */
object Clinical {
    val AMBER = 0xFF8A4B00.toInt(); val AMBER_BG = 0xFFFFDF9E.toInt()
    val RED = 0xFFFFFFFF.toInt(); val RED_BG = 0xFFC3261B.toInt()
    val BLOOD = 0xFFD7261E.toInt(); val PUS = 0xFFE3A008.toInt(); val PLAQUE = 0xFF2F62D9.toInt()
    val GUM = 0x4DF08C96; val GUM_LINE = 0xFFCF3F58.toInt()
    val BASE = 0xFF26408B.toInt(); val SHALLOW = 0x664F86D9
    val ENAMEL = 0xFFFFFEFA.toInt(); val DENTIN = 0xFFF5E6C8.toInt(); val EDGE = 0xFFB8A48A.toInt()
    val BACK = 0xFFEBD9B7.toInt(); val METAL = 0xFFC9CFD6.toInt(); val METAL_EDGE = 0xFF7F8A96.toInt()
}
