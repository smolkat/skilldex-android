package com.smolkat.skilldex.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * Custom Canvas circular progress ring used in the 24-skill grid and Skill Planner header.
 */
class SkillRingView(context: Context) : View(context) {

    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var trackColor: Int = 0xFF293044.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var arcColor: Int = 0xFF10B981.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var textColor: Int = 0xFFF2F4F8.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var centerText: String = "1"
        set(value) {
            field = value
            invalidate()
        }

    var strokeDp: Float = 3.5f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        fontFeatureSettings = "tnum"
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = UiTheme.dp(context, strokeDp).toFloat().coerceAtLeast(3f)
        val pad = stroke / 2f + 1.5f
        val size = minOf(width, height).toFloat()
        val left = (width - size) / 2f + pad
        val top = (height - size) / 2f + pad
        rect.set(left, top, left + size - pad * 2f, top + size - pad * 2f)

        trackPaint.strokeWidth = stroke
        trackPaint.color = trackColor
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)

        if (progress > 0f) {
            arcPaint.strokeWidth = stroke
            arcPaint.color = arcColor
            canvas.drawArc(rect, -90f, progress * 360f, false, arcPaint)
        }

        textPaint.color = textColor
        textPaint.textSize = (size * 0.34f).coerceAtLeast(16f)
        val y = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(centerText, width / 2f, y, textPaint)
    }
}

/**
 * Stacked horizontal Canvas bar visualizing Optimal Roadmap bracket hours or goal progress.
 */
class StackedBarView(context: Context) : View(context) {

    data class Segment(val weight: Float, val color: Int)

    var trackColor: Int = 0xFF293044.toInt()
    var segments: List<Segment> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f

        paint.color = trackColor
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, paint)

        val total = segments.sumOf { it.weight.toDouble() }.toFloat()
        if (total <= 0f) return

        var x = 0f
        segments.forEachIndexed { idx, seg ->
            if (seg.weight <= 0f) return@forEachIndexed
            val segW = (seg.weight / total) * w
            val gap = if (idx < segments.lastIndex) UiTheme.dp(context, 1.5f).toFloat() else 0f
            paint.color = seg.color
            val right = (x + segW - gap).coerceAtLeast(x + 2f).coerceAtMost(w)
            rect.set(x, 0f, right, h)
            canvas.drawRoundRect(rect, if (segments.size == 1) r else r * 0.7f, r, paint)
            x += segW
        }
    }
}
