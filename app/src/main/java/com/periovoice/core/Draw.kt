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

/** A light colour theme. */
class Skin(val id: String, val name: String, val bg: Int, val panel: Int, val ink: Int, val mute: Int, val line: Int,
           val brand: Int, val onBrand: Int, val soft: Int, val tint: Int) {
    companion object {
        private fun c(h: Long) = h.toInt()
        val ALL = listOf(
            Skin("rose", "Rose", c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF3A1220), c(0xFF7D5A64), c(0xFFEAD5D8), c(0xFFB9304F), c(0xFFFFFFFF), c(0xFFFBE3E4), c(0xFFFDF3F3)),
            Skin("mint", "Mint", c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF0B2F2C), c(0xFF4C6E6A), c(0xFFCBE3DF), c(0xFF0A776B), c(0xFFFFFFFF), c(0xFFD8F1EC), c(0xFFEFF9F7)),
            Skin("sky", "Sky", c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF10243F), c(0xFF52667F), c(0xFFCFDDEC), c(0xFF1C5FB8), c(0xFFFFFFFF), c(0xFFDCEAFB), c(0xFFF0F6FD)),
            Skin("lilac", "Lilac", c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFF261A45), c(0xFF665C82), c(0xFFDDD5EE), c(0xFF6241AD), c(0xFFFFFFFF), c(0xFFE9E1F8), c(0xFFF6F2FC)))
        fun of(id: String?) = ALL.firstOrNull { it.id == id } ?: ALL[0]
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
