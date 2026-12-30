package com.periovoice.ai

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.periovoice.core.Exam
import com.periovoice.core.Patient
import com.periovoice.core.Pen
import com.periovoice.core.Report
import com.periovoice.core.Shape
import com.periovoice.core.Skin
import com.periovoice.core.Xlsx
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException

object Fonts {
    lateinit var regular: Typeface
    lateinit var bold: Typeface
    fun load(c: Context) {
        regular = Typeface.createFromAsset(c.assets, "fonts/regular.ttf")
        bold = Typeface.createFromAsset(c.assets, "fonts/bold.ttf")
    }
}

/** Draws the chart and report on an Android canvas: the screen or a PDF page. */
class AndroidPen(var canvas: Canvas) : Pen {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val path = Path()

    private inline fun paint(fill: Int, stroke: Int, sw: Float, dash: Boolean = false, draw: () -> Unit) {
        if (fill != 0) { p.style = Paint.Style.FILL; p.color = fill; draw() }
        if (stroke != 0) {
            p.style = Paint.Style.STROKE; p.color = stroke; p.strokeWidth = sw
            if (dash) p.pathEffect = DashPathEffect(floatArrayOf(sw * 3, sw * 2), 0f)
            draw(); p.pathEffect = null
        }
    }

    override fun rect(x: Float, y: Float, w: Float, h: Float, fill: Int, stroke: Int, sw: Float, r: Float) = paint(fill, stroke, sw) { canvas.drawRoundRect(x, y, x + w, y + h, r, r, p) }
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, w: Float) = paint(0, color, w) { canvas.drawLine(x1, y1, x2, y2, p) }
    override fun circle(x: Float, y: Float, r: Float, fill: Int, stroke: Int, sw: Float) = paint(fill, stroke, sw) { canvas.drawCircle(x, y, r, p) }

    override fun shape(s: Shape, fill: Int, stroke: Int, sw: Float, dash: Boolean) {
        path.rewind(); var i = 0; val v = s.v
        for (o in s.ops) when (o) {
            'M' -> { path.moveTo(v[i], v[i + 1]); i += 2 }
            'L' -> { path.lineTo(v[i], v[i + 1]); i += 2 }
            'C' -> { path.cubicTo(v[i], v[i + 1], v[i + 2], v[i + 3], v[i + 4], v[i + 5]); i += 6 }
            else -> path.close()
        }
        paint(fill, stroke, sw, dash) { canvas.drawPath(path, p) }
    }

    override fun text(s: String, x: Float, y: Float, size: Float, color: Int, align: Int, bold: Boolean) {
        font(size, bold); p.style = Paint.Style.FILL; p.color = color
        p.textAlign = if (align == 0) Paint.Align.LEFT else if (align == 1) Paint.Align.CENTER else Paint.Align.RIGHT
        canvas.drawText(s, x, y, p)
    }

    override fun width(s: String, size: Float, bold: Boolean): Float { font(size, bold); return p.measureText(s) }
    private fun font(size: Float, bold: Boolean) { p.typeface = if (bold) Fonts.bold else Fonts.regular; p.textSize = size }
}

object Documents {
    const val PDF = "application/pdf"
    const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun pdf(p: Patient, e: Exam, before: Exam?, clinic: String, universal: Boolean, skin: Skin): ByteArray {
        val doc = PdfDocument(); var page: PdfDocument.Page? = null; var n = 0
        try {
            Report(p, e, before, clinic, universal, skin,
                { page = doc.startPage(PdfDocument.PageInfo.Builder(Report.W.toInt(), Report.H.toInt(), ++n).create()); AndroidPen(page!!.canvas) },
                { doc.finishPage(page) }).draw()
            return ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray()
        } finally { doc.close() }
    }

    fun xlsx(p: Patient, e: Exam, universal: Boolean): ByteArray = ByteArrayOutputStream().also { Xlsx.write(Xlsx.exam(p, e, universal), it) }.toByteArray()

    fun name(p: Patient, e: Exam, ext: String): String {
        val who = p.code.ifEmpty { p.name }.replace(Regex("[^\\p{L}\\p{M}\\p{N} ._-]"), "").trim().ifEmpty { "chart" }
        return "Perio $who ${e.date}.$ext"
    }

    fun share(c: Context, name: String, type: String, data: ByteArray) {
        val dir = ShareProvider.folder(c); clean(c); dir.mkdirs()
        File(dir, name).writeBytes(data)
        val uri = Uri.Builder().scheme("content").authority(ShareProvider.AUTHORITY).appendPath(name).build()
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri("", uri)
        c.startActivity(Intent.createChooser(send, "Share report"))
    }

    /** Shared copies are not encrypted, so they are removed the next time the app starts or shares. */
    fun clean(c: Context) { ShareProvider.folder(c).deleteRecursively() }
}

/** Hands one report file to the app the user picks in the share sheet. */
class ShareProvider : ContentProvider() {
    companion object { const val AUTHORITY = "com.periovoice.ai.share"; fun folder(c: Context) = File(c.cacheDir, "share") }

    private fun file(uri: Uri): File {
        val dir = folder(context!!).canonicalFile
        val f = File(dir, uri.lastPathSegment ?: "").canonicalFile
        if (f.parentFile != dir || !f.isFile) throw FileNotFoundException()
        return f
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String = if (uri.lastPathSegment?.endsWith(".pdf") == true) Documents.PDF else Documents.XLSX
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read only")
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor {
        val f = file(uri); val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols).apply { addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } }.toTypedArray<Any?>()) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
}
