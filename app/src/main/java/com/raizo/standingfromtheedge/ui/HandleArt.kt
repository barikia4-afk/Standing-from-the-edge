package com.raizo.standingfromtheedge.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * Shared renderer for all eight handle styles. Used by the live overlay handle
 * and by the small style previews on the Handle screen so they always match.
 */
object HandleArt {
    val STYLES = listOf(
        "pill", "thread", "glow", "beads", "drop", "moon", "tab", "aurora"
    )

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()

    /** Draws one style centered inside [rect] using [base] and [accent] colors. */
    fun draw(
        canvas: Canvas,
        style: String,
        rect: RectF,
        base: Int,
        accent: Int
    ) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val h = rect.height()
        val w = rect.width()
        val stub = (w * 0.42f).coerceAtLeast(3f)

        when (style) {
            "thread" -> drawThread(canvas, cx, cy, h, stub, base, accent)
            "glow" -> drawGlow(canvas, cx, cy, h, w, base, accent)
            "beads" -> drawBeads(canvas, cx, cy, h, w, base, accent)
            "drop" -> drawDrop(canvas, cx, cy, h, w, base, accent)
            "moon" -> drawMoon(canvas, cx, cy, h, w, base, accent)
            "tab" -> drawTab(canvas, cx, cy, h, w, base, accent)
            "aurora" -> drawAurora(canvas, cx, cy, h, w, base, accent)
            else -> drawPill(canvas, cx, cy, h, stub, base, accent)
        }
    }

    private fun drawPill(
        canvas: Canvas, cx: Float, cy: Float, h: Float, w: Float, base: Int, accent: Int
    ) {
        val left = cx - w / 2f
        val top = cy - h / 2f
        val r = w / 2f
        fillPaint.shader = LinearGradient(left, top, left + w, top + h,
            longArrayOf(accent.toLong(), base.toLong(), darken(base, 0.72f).toLong()), floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP)
        fillPaint.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(left, top, left + w, top + h), r, r, fillPaint)
        strokePaint.color = withAlpha(accent, 110)
        strokePaint.strokeWidth = 1f
        canvas.drawRoundRect(RectF(left, top, left + w, top + h), r, r, strokePaint)
    }

    private fun drawThread(
        canvas: Canvas, cx: Float, cy: Float, h: Float, stub: Float, base: Int, accent: Int
    ) {
        strokePaint.color = base
        strokePaint.strokeWidth = stub * 0.55f
        strokePaint.strokeCap = Paint.Cap.ROUND
        val step = stub * 2.2f
        var y = cy - h / 2f + step / 2f
        while (y < cy + h / 2f) {
            canvas.drawLine(cx, y, cx, (y + step * 0.55f).coerceAtMost(cy + h / 2f), strokePaint)
            y += step
        }
        fillPaint.shader = null
        fillPaint.color = accent
        fillPaint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy - h / 2f, stub * 0.55f, fillPaint)
        canvas.drawCircle(cx, cy + h / 2f, stub * 0.55f, fillPaint)
    }

    private fun drawGlow(
        canvas: Canvas, cx: Float, cy: Float, h: Float, w: Float, base: Int, accent: Int
    ) {
        val haloR = maxOf(w * 0.75f, h * 0.18f)
        fillPaint.shader = RadialGradient(cx, cy, 0f, cx, cy, haloR,
            longArrayOf(withAlpha(accent, 150).toLong(), withAlpha(base, 65).toLong(), Color.TRANSPARENT.toLong()),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, haloR, fillPaint)
        fillPaint.shader = LinearGradient(cx, cy - h / 2f, cx, cy + h / 2f,
            longArrayOf(withAlpha(accent, 240).toLong(), base.toLong(), withAlpha(accent, 220).toLong()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(
            RectF(cx - w * 0.12f, cy - h * 0.42f, cx + w * 0.12f, cy + h * 0.42f),
            w * 0.12f, w * 0.12f, fillPaint
        )
    }

    private fun drawBeads(
        canvas: Canvas, cx: Float, cy: Float, h: Float, w: Float, base: Int, accent: Int
    ) {
        val count = 5
        val r = (w * 0.32f).coerceAtMost(h / (count * 2.2f))
        val span = h - r * 2f
        for (i in 0 until count) {
            val by = cy - span / 2f + span * i / (count - 1)
            fillPaint.shader = RadialGradient(cx - r * 0.3f, by - r * 0.3f, 0f, cx, by, r,
                longArrayOf(accent.toLong(), base.toLong(), darken(base, 0.65f).toLong()), floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, by, r, fillPaint)
            strokePaint.color = withAlpha(accent, 90)
            strokePaint.strokeWidth = 0.8f
            canvas.drawCircle(cx, by, r, strokePaint)
        }
    }

    private fun drawDrop(
        canvas: Canvas, cx: Float, cy: Float, h: Float, w: Float, base: Int, accent: Int
    ) {
        val r = w * 0.42f
        path.reset()
        path.moveTo(cx, cy + h / 2f)
        path.quadTo(cx - r * 1.45f, cy + h * 0.08f, cx - r, cy - h / 2f + r)
        path.quadTo(cx, cy - h / 2f - r * 0.25f, cx + r, cy - h / 2f + r)
        path.quadTo(cx + r * 1.45f, cy + h * 0.08f, cx, cy + h / 2f)
        path.close()
        fillPaint.shader = LinearGradient(cx - r, cy - h / 2f, cx + r, cy + h / 2f,
            longArrayOf(accent.toLong(), base.toLong(), darken(base, 0.6f).toLong()), floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP)
        canvas.drawPath(path, fillPaint)
        strokePaint.color = withAlpha(accent, 130)
        strokePaint.strokeWidth = 1f
        canvas.drawPath(path, strokePaint)
    }

    private fun drawMoon(
        canvas: Canvas, cx: Float, cy: Float, h: Float, w: Float, base: Int, accent: Int
    ) {
        val r = minOf(h * 0.46f, w * 0.8f)
        path.reset()
        // Crescent formed by two arcs bulging toward opposite sides.
        path.addArc(RectF(cx - r, cy - r, cx + r, cy + r), -80f, 160f)
        path.addArc(RectF(cx - r * 0.25f, cy - r, cx + r * 1.75f, cy + r), 100f, -160f)
        path.close()
        fillPaint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            longArrayOf(accent.toLong(), base.toLong()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(path, fillPaint)
        strokePaint.color = withAlpha(accent, 150)
        strokePaint.strokeWidth = 1f
        canvas.drawPath(path, strokePaint)
    }

    private fun drawTab(
        canvas: Canvas, cx: Float, cy: Float, h: Float, w: Float, base: Int, accent: Int
    ) {
        val halfW = w * 0.34f
        val halfH = h * 0.44f
        val rad = minOf(halfW * 0.5f, 8f)
        path.reset()
        path.moveTo(cx - halfW + rad, cy - halfH)
        path.lineTo(cx + halfW - rad, cy - halfH)
        path.quadTo(cx + halfW, cy - halfH, cx + halfW, cy - halfH + rad)
        path.lineTo(cx + halfW, cy + halfH - rad)
        path.quadTo(cx + halfW, cy + halfH, cx + halfW - rad, cy + halfH)
        path.lineTo(cx - halfW + rad, cy + halfH)
        path.quadTo(cx - halfW, cy + halfH, cx - halfW, cy + halfH - rad)
        path.lineTo(cx - halfW, cy - halfH + rad)
        path.quadTo(cx - halfW, cy - halfH, cx - halfW + rad, cy - halfH)
        path.close()
        fillPaint.shader = null
        fillPaint.color = base
        canvas.drawPath(path, fillPaint)
        strokePaint.color = accent
        strokePaint.strokeWidth = 1.6f
        canvas.drawPath(path, strokePaint)
        fillPaint.color = accent
        canvas.drawCircle(cx, cy, minOf(halfW * 0.28f, 4f), fillPaint)
    }

    private fun drawAurora(
        canvas: Canvas, cx: Float, cy: Float, h: Float, w: Float, base: Int, accent: Int
    ) {
        val halfW = w * 0.36f
        val top = cy - h / 2f
        val band = LinearGradient(cx - halfW, top, cx + halfW, top + h,
            longArrayOf(accent.toLong(), base.toLong(), lighten(accent, 0.35f).toLong(), base.toLong(), darken(base, 0.7f).toLong()),
            floatArrayOf(0f, 0.24f, 0.5f, 0.75f, 1f), Shader.TileMode.CLAMP)
        fillPaint.shader = band
        canvas.drawRoundRect(
            RectF(cx - halfW, top, cx + halfW, top + h),
            halfW * 0.7f, halfW * 0.7f, fillPaint
        )
        // Two luminous cross-bands and a sparkle make it distinct from Pill.
        strokePaint.color = withAlpha(lighten(accent, 0.5f), 160)
        strokePaint.strokeWidth = 1.4f
        for (i in 0..1) {
            val y = cy + (i - 0.5f) * h * 0.34f
            canvas.drawLine(cx - halfW * 0.7f, y, cx + halfW * 0.7f, y - h * 0.04f, strokePaint)
        }
        fillPaint.shader = null
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, minOf(halfW * 0.22f, 2.5f), fillPaint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha shl 24)

    private fun darken(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun lighten(color: Int, amount: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * amount).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * amount).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * amount).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
