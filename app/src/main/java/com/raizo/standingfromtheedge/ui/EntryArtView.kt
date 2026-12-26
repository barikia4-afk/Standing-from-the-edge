package com.raizo.standingfromtheedge.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the launch artwork on Canvas: a dark field, a brushed charcoal/titanium
 * ring arc, a diagonal glass sheet sheen and a small dot-matrix patch.
 * Everything is vector-based so it stays sharp at every screen density.
 */
class EntryArtView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val finePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassPath = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val cx = w / 2f
        val cy = h / 2f
        val span = maxOf(w, h).toFloat()

        // Plain radial (center + radius) with int colors: the same look, but the
        // constructor exists on every Android version, so this can never crash.
        bgPaint.shader = RadialGradient(
            cx, cy * 0.85f, span * 0.75f,
            intArrayOf(0xFF25272BL.toInt(), 0xFF141517L.toInt(), 0xFF0C0C0EL.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        val radius = minOf(w, h) * 0.36f
        // Sweep gradient across the arc gives the brushed titanium highlight.
        ringPaint.shader = SweepGradient(
            cx, cy,
            intArrayOf(
                0xFF2A2B2FL.toInt(), 0xFF7C8086L.toInt(), 0xFFC8CCD0L.toInt(), 0xFF5A5D63L.toInt(),
                0xFF232428L.toInt(), 0xFF8C9197L.toInt(), 0xFF2A2B2FL.toInt()
            ),
            floatArrayOf(0f, 0.16f, 0.32f, 0.48f, 0.66f, 0.82f, 1f)
        )
        ringPaint.strokeWidth = minOf(w, h) * 0.035f
        ringPaint.strokeCap = Paint.Cap.ROUND

        finePaint.shader = ringPaint.shader
        finePaint.strokeWidth = 1.5f * resources.displayMetrics.density

        val sheetW = w * 0.52f
        val sheetH = h * 0.62f
        val left = cx - sheetW / 2f
        val top = cy - sheetH / 2f
        glassPath.reset()
        // A tilted glass sheet catching light across the ring.
        val corner = 24f * resources.displayMetrics.density
        val tilt = w * 0.08f
        glassPath.moveTo(left + corner + tilt, top)
        glassPath.lineTo(left + sheetW - corner + tilt, top)
        glassPath.quadTo(left + sheetW + tilt, top, left + sheetW - corner * 0.3f + tilt, top + corner)
        glassPath.lineTo(left + sheetW - tilt, top + sheetH - corner)
        glassPath.quadTo(left + sheetW - tilt, top + sheetH, left + sheetW - corner - tilt, top + sheetH)
        glassPath.lineTo(left + corner - tilt, top + sheetH)
        glassPath.quadTo(left - tilt, top + sheetH, left + corner * 0.3f - tilt, top + sheetH - corner)
        glassPath.lineTo(left + tilt, top + corner)
        glassPath.quadTo(left + tilt, top, left + corner + tilt, top)
        glassPath.close()

        glassPaint.shader = LinearGradient(
            left, top, left + sheetW, top + sheetH,
            intArrayOf(0x14FFFFFF, 0x05E6EBF0, 0x22FFFFFF, 0x03FFFFFF),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        glassEdgePaint.color = 0x28FFFFFF
        glassEdgePaint.strokeWidth = 1f * resources.displayMetrics.density
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width
        val h = height
        val cx = w / 2f
        val cy = h / 2f
        val radius = minOf(w, h) * 0.36f
        val density = resources.displayMetrics.density

        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Faint concentric machining lines create the brushed metal texture.
        for (i in -3..3) {
            val r = radius + i * 3.2f * density
            finePaint.alpha = if (i == 0) 80 else 28
            canvas.drawArc(
                RectF(cx - r, cy - r, cx + r, cy + r),
                118f, 304f, false, finePaint
            )
        }
        canvas.drawArc(
            RectF(cx - radius, cy - radius, cx + radius, cy + radius),
            118f, 304f, false, ringPaint
        )

        canvas.drawPath(glassPath, glassPaint)
        canvas.drawPath(glassPath, glassEdgePaint)

        // Small dot-matrix patch at the upper right, like the reference artwork.
        val patchX = w * 0.76f
        val patchY = h * 0.16f
        val step = 7.5f * density
        for (row in 0..7) {
            for (col in 0..7) {
                val fade = 1f - (row + col) / 16f
                dotPaint.color = Color.argb((115 * fade).toInt(), 218, 222, 226)
                val x = patchX + col * step
                val y = patchY + row * step
                canvas.drawCircle(x, y, 1.35f * density, dotPaint)
            }
        }

        // Two small accent ticks near the lower left of the arc.
        val tickAngle = Math.toRadians(205.0)
        for (i in 0..2) {
            val r = radius + (16 + i * 7) * density
            val x = cx + cos(tickAngle).toFloat() * r
            val y = cy + sin(tickAngle).toFloat() * r
            dotPaint.color = Color.argb(90 - i * 22, 200, 204, 208)
            canvas.drawCircle(x, y, 1.6f * density, dotPaint)
        }
    }
}
