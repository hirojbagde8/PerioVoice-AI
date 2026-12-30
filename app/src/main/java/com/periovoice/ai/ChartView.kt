package com.periovoice.ai

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Picture
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.periovoice.core.Chart
import com.periovoice.core.Exam
import com.periovoice.core.NONE
import com.periovoice.core.Skin
import com.periovoice.core.Stats
import com.periovoice.core.VoiceSession

/** The chart on screen: drag to move, pinch to zoom, tap a reading to select it. Row names stay in view. */
class ChartView(c: Context, private val tapped: (Chart.Hit) -> Unit) : View(c) {
    private val chart = Chart()
    private val dp = resources.displayMetrics.density
    private var zoom = 0f
    private var x0 = 0f
    private var y0 = 0f
    private var picture: Picture? = null
    private var exam: Exam? = null
    private var session: VoiceSession? = null
    private var skin = Skin.ALL[0]
    private var universal = false
    private var move: ValueAnimator? = null
    private val white = Paint().apply { color = Color.WHITE }

    init { contentDescription = "Periodontal chart"; isFocusable = true }

    fun show(e: Exam, s: VoiceSession, k: Skin, uni: Boolean) { exam = e; session = s; skin = k; universal = uni; refresh() }

    fun refresh() {
        val e = exam ?: return; val s = session ?: return
        val pic = Picture()
        val w = Math.ceil(chart.width.toDouble()).toInt(); val h = Math.ceil(chart.height.toDouble()).toInt()
        val site = s.order()[s.slot.coerceAtMost(2)]
        chart.draw(AndroidPen(pic.beginRecording(w, h)), e, skin, universal, s.tooth, s.aspect, site)
        pic.endRecording()
        picture = pic
        val st = Stats(e)
        contentDescription = "Periodontal chart. ${st.probed} sites probed" + if (st.bop == NONE) "" else ", bleeding ${Stats.pct(st.bop)}, ${st.pd4} sites of 4 millimetres or more"
        invalidate()
    }

    private fun scale() = zoom * dp
    private fun clamp() {
        val k = scale()
        x0 = x0.coerceIn(0f, maxOf(0f, chart.width * k - width)); y0 = y0.coerceIn(0f, maxOf(0f, chart.height * k - height))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (zoom == 0f) zoom = (w / dp / chart.width).coerceIn(1.05f, 1.7f)
        clamp(); post { reveal(false) }
    }

    /** Brings the selected surface to the middle. */
    fun reveal(smooth: Boolean = true) {
        val s = session ?: return
        if (width == 0) return
        val a = chart.area(s.tooth, s.aspect); val k = scale(); val label = Chart.LABEL * k
        val tx = ((a[0] + a[2] / 2) * k - (width + label) / 2).coerceIn(0f, maxOf(0f, chart.width * k - width))
        val ty = ((a[1] + a[3] / 2) * k - height / 2f).coerceIn(0f, maxOf(0f, chart.height * k - height))
        move?.cancel()
        if (!smooth) { x0 = tx; y0 = ty; invalidate(); return }
        val fx = x0; val fy = y0
        move = ValueAnimator.ofFloat(0f, 1f).apply { duration = 220
            addUpdateListener { val t = it.animatedValue as Float; x0 = fx + (tx - fx) * t; y0 = fy + (ty - fy) * t; invalidate() }; start() }
    }

    override fun onDraw(c: Canvas) {
        val pic = picture ?: return; val k = scale()
        c.drawColor(Color.WHITE)
        c.save(); c.translate(-x0, -y0); c.scale(k, k); c.drawPicture(pic); c.restore()
        if (x0 > 0) {
            val w = (Chart.LABEL - 1) * k
            c.save(); c.clipRect(0f, 0f, w, height.toFloat()); c.drawRect(0f, 0f, w, height.toFloat(), white)
            c.translate(0f, -y0); c.scale(k, k); c.drawPicture(pic); c.restore()
        }
    }

    private val gestures = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { move?.cancel(); return true }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean { x0 += dx; y0 += dy; clamp(); invalidate(); return true }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (e.x < Chart.LABEL * scale() && x0 > 0) return true
            chart.hit((e.x + x0) / scale(), (e.y + y0) / scale())?.let(tapped); performClick(); return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            val fx = x0; val fy = y0
            move = ValueAnimator.ofFloat(0f, 1f).apply { duration = 420; interpolator = android.view.animation.DecelerateInterpolator(1.6f)
                addUpdateListener { val t = it.animatedValue as Float; x0 = fx - vx * 0.18f * t; y0 = fy - vy * 0.18f * t; clamp(); invalidate() }; start() }
            return true
        }
    })

    private val pinch = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val was = zoom; zoom = (zoom * d.scaleFactor).coerceIn(0.4f, 3.5f)
            val r = zoom / was; x0 = (x0 + d.focusX) * r - d.focusX; y0 = (y0 + d.focusY) * r - d.focusY
            clamp(); invalidate(); return true
        }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        pinch.onTouchEvent(e)
        if (!pinch.isInProgress) gestures.onTouchEvent(e)
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
