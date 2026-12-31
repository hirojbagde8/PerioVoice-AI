package com.periovoice.core

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A cell is null, text, a number, or a [Formula] with its current value. */
class Formula(val f: String, val value: Int?)

class Sheet(val name: String, val widths: List<Int>, val freeze: Int = 0) {
    val rows = ArrayList<List<Any?>>()
    /** Rows drawn bold on a tint. */
    val heads = HashSet<Int>()
    fun head(vararg c: Any?) { heads.add(rows.size); rows.add(c.toList()) }
    fun row(vararg c: Any?) { rows.add(c.toList()) }
}

/** Writes a plain Excel workbook without a third-party library. */
object Xlsx {
    fun esc(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            c < ' ' && c != '\n' && c != '\t' -> {}
            else -> append(c)
        }
    }

    fun col(i: Int): String = if (i < 26) ('A' + i).toString() else col(i / 26 - 1) + ('A' + i % 26)

    fun parts(sheets: List<Sheet>): Map<String, String> {
        val x = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val ct = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        val out = LinkedHashMap<String, String>()
        out["[Content_Types].xml"] = x + "<Types xmlns=\"$pkg/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$ct.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"$ct.styles+xml\"/>" +
            sheets.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"$ct.worksheet+xml\"/>" } + "</Types>"
        out["_rels/.rels"] = x + "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>"
        out["xl/workbook.xml"] = x + "<workbook xmlns=\"$main\" xmlns:r=\"$rel\"><sheets>" +
            sheets.mapIndexed { i, s -> "<sheet name=\"${esc(s.name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("") + "</sheets></workbook>"
        out["xl/_rels/workbook.xml.rels"] = x + "<Relationships xmlns=\"$pkg/relationships\">" +
            sheets.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
            "<Relationship Id=\"rId${sheets.size + 1}\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>"
        out["xl/styles.xml"] = x + "<styleSheet xmlns=\"$main\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFFBE3E4\"/></patternFill></fill></fills><borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"2\"><xf xfId=\"0\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf><xf xfId=\"0\" fontId=\"1\" fillId=\"2\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>"
        sheets.forEachIndexed { n, s ->
            val b = StringBuilder(x).append("<worksheet xmlns=\"$main\">")
            if (s.freeze > 0) b.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"${s.freeze}\" topLeftCell=\"A${s.freeze + 1}\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
            b.append("<cols>"); s.widths.forEachIndexed { i, w -> b.append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>") }; b.append("</cols><sheetData>")
            s.rows.forEachIndexed { r, cells ->
                b.append("<row r=\"${r + 1}\">")
                cells.forEachIndexed { c, v ->
                    val at = "r=\"${col(c)}${r + 1}\" s=\"${if (r in s.heads) 1 else 0}\""
                    when (v) {
                        null -> if (r in s.heads) b.append("<c $at/>")
                        is Number -> b.append("<c $at><v>$v</v></c>")
                        is Formula -> b.append("<c $at${if (v.value == null) " t=\"str\"" else ""}><f>${esc(v.f)}</f><v>${v.value ?: ""}</v></c>")
                        else -> b.append("<c $at t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v.toString())}</t></is></c>")
                    }
                }
                b.append("</row>")
            }
            out["xl/worksheets/sheet${n + 1}.xml"] = b.append("</sheetData></worksheet>").toString()
        }
        return out
    }

    fun write(sheets: List<Sheet>, to: OutputStream) {
        val z = ZipOutputStream(to)
        for ((name, body) in parts(sheets)) { z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray(Charsets.UTF_8)); z.closeEntry() }
        z.finish(); z.flush()
    }

    private fun n(v: Int): Int? = if (v == NONE) null else v
    private fun yes(b: Boolean) = if (b) 1 else null

    /** The whole exam as a workbook. CAL is a live formula, so correcting a reading in Excel updates it. */
    fun exam(p: Patient, e: Exam, universal: Boolean): List<Sheet> {
        val s = Stats(e); val dx = Classifier.classify(e)
        val sum = Sheet("Summary", listOf(30, 70))
        sum.head("Periodontal examination", "HirojPerioChart AI")
        sum.row("Patient", p.name); sum.row("Patient ID", p.code); sum.row("Date", nice(e.date)); sum.row("Examination", e.type); sum.row("Examiner", e.examiner)
        sum.head("Findings", null)
        sum.row("Natural teeth", s.present); sum.row("Implants", s.implants); sum.row("Sites probed", s.probed)
        sum.row("Bleeding on probing", Stats.pct(s.bop)); sum.row("Plaque", if (s.plaque == NONE) "Not recorded" else Stats.pct(s.plaque))
        sum.row("Mean probing depth (mm)", Stats.mm(s.meanPd)); sum.row("Mean CAL (mm)", Stats.mm(s.meanCal))
        sum.row("Sites 4 mm or more", s.pd4); sum.row("Sites 6 mm or more", s.pd6); sum.row("Sites with pus", s.pusSites)
        sum.head("Diagnosis", null)
        if (e.finalDx != "") sum.row("Clinician's diagnosis", e.finalDx)
        sum.row("Suggested, for clinician review", dx.title)
        dx.reasons.forEach { sum.row("Finding", it) }; dx.checks.forEach { sum.row("Check", it) }; dx.gaps.forEach { sum.row("Missing", it) }
        if (e.notes != "") { sum.head("Notes", null); sum.row("", e.notes) }
        sum.row(null, null); sum.row("Made with", "HirojPerioChart AI by $MAKER")

        val ch = Sheet("Chart", listOf(8, 10) + List(41) { 7 }, 2)
        val sites = arrayOf("MB", "B", "DB", "ML", "L", "DL")
        fun group(name: String) = listOf<Any?>(name, null, null, null, null, null)
        ch.heads.add(0); ch.rows.add(listOf<Any?>("Tooth", "Status") + group("Probing depth") + group("Recession") + group("CAL") + group("Bleeding") + group("Pus") + group("Plaque") + listOf("Furcation", null, null, null, "Mobility", "Tissue width"))
        ch.heads.add(1); ch.rows.add(listOf<Any?>(if (universal) "Universal" else "FDI", null) + List(6) { sites.toList() }.flatten() + listOf("B", "M", "D", "L", null, null))
        for (t in e.teeth.values) {
            val r = ch.rows.size + 1
            val natural = t.status == Status.PRESENT
            ch.rows.add(listOf<Any?>(Teeth.label(t.fdi, universal).toInt(), t.status.name.lowercase()) + t.pd.map { n(it) } + t.rec.map { n(it) } +
                (0..5).map { i -> val a = "${col(2 + i)}$r"; val b = "${col(8 + i)}$r"
                    if (natural) Formula("IF(OR($a=\"\",$b=\"\"),\"\",MAX(0,$a+$b))", n(t.cal(i))) else null } +
                t.bop.map { yes(it) } + t.sup.map { yes(it) } + t.plq.map { yes(it) } + t.furc.map { n(it) } + listOf(n(t.mob), n(t.ktw)))
        }
        return listOf(sum, ch)
    }
}
