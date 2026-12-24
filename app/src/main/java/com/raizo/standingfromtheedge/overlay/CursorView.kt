package com.raizo.standingfromtheedge.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.raizo.standingfromtheedge.settings.SettingsStore

/**
 * Visual pointer and optional fading trail. Its overlay window is marked
 * NOT_TOUCHABLE so the pointer can hover over anything without stealing taps.
 */
class CursorView(
    context: Context,
    private val paletteColor: Int,
    private val trailEnabled: Boolean
) : android.view.View(context) {
    private val density = resources.displayMetrics.density
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val arrow = Path()
    private var trail: List<Pair<Float, Float>> = emptyList()
    private var centerX = 0f
    private var centerY = 0f

    fun update(centerX: Float, centerY: Float, trail: List<Pair<Float, Float>>) {
        this.centerX = centerX
        this.centerY = centerY
        this.trail = trail
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = 7f * density

        if (trailEnabled) {
            trail.forEachIndexed { index, point ->
                val age = (trail.size - index).coerceAtMost(8)
                val alpha = (210 - age * 24).coerceIn(25, 210)
                trailPaint.color = (paletteColor and 0x00FFFFFF) or (alpha shl 24)
                val dx = point.first - centerX
                val dy = point.second - centerY
                canvas.drawCircle(cx + dx, cy + dy, (r * (0.85f - age * 0.06f)).coerceAtLeast(1.5f), trailPaint)
            }
        }

        fill.color = paletteColor
        fill.setShadowLayer(6f * density, 0f, 2f * density, 0x66000000)
        canvas.drawCircle(cx, cy, r, fill)
        fill.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)

        stroke.color = Color.WHITE
        stroke.strokeWidth = 2f * density
        canvas.drawCircle(cx, cy, r, stroke)
        fill.color = Color.WHITE
        canvas.drawCircle(cx, cy, 2f * density, fill)

        // Small directional tick gives the pointer a visible orientation.
        arrow.reset()
        arrow.moveTo(cx, cy - r - 6f * density)
        arrow.lineTo(cx - 3.5f * density, cy - r - 12f * density)
        arrow.lineTo(cx + 3.5f * density, cy - r - 12f * density)
        arrow.close()
        canvas.drawPath(arrow, fill)
    }
}
