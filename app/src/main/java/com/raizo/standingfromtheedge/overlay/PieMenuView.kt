package com.raizo.standingfromtheedge.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.raizo.standingfromtheedge.settings.Actions
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.settings.ThemePalette
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Radial half-circle menu for one side and one context. The arc opens toward
 * the screen center; the inner disk uses that specific menu's saved color.
 */
class PieMenuView(
    context: Context,
    val side: SettingsStore.Side,
    private val windowLeft: Int,
    private val windowTop: Int,
    val centerX: Float,
    val centerY: Float,
    val radiusPx: Float,
    val innerColor: Int,
    val slices: List<String>,
    val palette: ThemePalette,
    private val haptics: Boolean,
    private val onSelect: (String) -> Unit,
    private val onRelease: () -> Unit
) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerRadius = radiusPx * 0.3f
    private var selectedIndex = -1
    private var pointerDown = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (slices.isEmpty()) return
        val step = 180f / slices.size
        val baseAngle = if (side == SettingsStore.Side.RIGHT) 90f else -90f
        val bounds = RectF(centerX - radiusPx, centerY - radiusPx, centerX + radiusPx, centerY + radiusPx)

        for (i in slices.indices) {
            val start = baseAngle + i * step + 1.5f
            val sweep = step - 3f
            val highlighted = i == selectedIndex

            fill.color = if (highlighted) lighten(palette.pieFill, 0.16f) else palette.pieFill
            fill.alpha = if (palette.id == ThemePalette.GLASS) 185 else 245
            canvas.drawArc(bounds, start, sweep, true, fill)

            if (palette.dotted) {
                val mid = Math.toRadians((start + sweep / 2f).toDouble())
                for (r in 0.45f..0.9f step 0.15f) {
                    val rr = radiusPx * r
                    val dx = cos(mid).toFloat() * rr
                    val dy = sin(mid).toFloat() * rr
                    dot.color = withAlpha(palette.pieStroke, 80)
                    canvas.drawCircle(centerX + dx, centerY + dy, 1.4f * density, dot)
                }
            }

            stroke.color = if (highlighted) palette.accent else palette.pieStroke
            stroke.strokeWidth = (if (highlighted) 2.6f else if (palette.sharp) 2f else 1.3f) * density
            canvas.drawArc(bounds, start, sweep, true, stroke)

            val midAngle = Math.toRadians((start + sweep / 2f).toDouble())
            val labelR = (innerRadius + radiusPx) / 2f
            val lx = centerX + cos(midAngle).toFloat() * labelR
            val ly = centerY + sin(midAngle).toFloat() * labelR
            label.color = if (highlighted) palette.accent else palette.text
            label.textSize = (if (highlighted) 12.5f else 11.5f) * density
            label.text = Actions.shortLabel(slices[i])
            canvas.drawText(label.text.toString(), lx, ly + 4f * density, label)
        }

        fill.alpha = 255
        fill.color = innerColor
        canvas.drawCircle(centerX, centerY, innerRadius, fill)
        stroke.color = palette.pieStroke
        stroke.strokeWidth = 1.6f * density
        canvas.drawCircle(centerX, centerY, innerRadius, stroke)

        // Small center dot marks the anchor without consuming a slice.
        dot.color = palette.accent
        canvas.drawCircle(centerX, centerY, 3.5f * density, dot)
    }

    /** Returns the slice under a screen (raw) point, or -1 when outside the arc. */
    fun sliceAt(rawX: Float, rawY: Float): Int {
        val x = rawX - windowLeft
        val y = rawY - windowTop
        val dx = x - centerX
        val dy = y - centerY
        val dist = sqrt(dx * dx + dy * dy)
        if (dist < innerRadius * 0.75f || dist > radiusPx + 10f * density) return -1
        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (angle < 0) angle += 360f
        val step = 180f / slices.size
        val base = if (side == SettingsStore.Side.RIGHT) 90f else -90f
        val relative = if (side == SettingsStore.Side.RIGHT) {
            angle - 90f
        } else {
            (if (angle > 270f) angle - 360f else angle) + 90f
        }
        if (relative < 0f || relative >= 180f) return -1
        val idx = (relative / step).toInt().coerceIn(0, slices.size - 1)
        return if (base == 90f || base == -90f) idx else -1
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                pointerDown = true
                updateSelection(event.rawX, event.rawY)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                updateSelection(event.rawX, event.rawY)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val idx = sliceAt(event.rawX, event.rawY)
                pointerDown = false
                selectedIndex = -1
                invalidate()
                onRelease()
                if (idx >= 0 && idx < slices.size) onSelect(slices[idx])
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pointerDown = false
                selectedIndex = -1
                invalidate()
                onRelease()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateSelection(rawX: Float, rawY: Float) {
        val idx = sliceAt(rawX, rawY)
        if (idx != selectedIndex) {
            selectedIndex = idx
            invalidate()
            if (haptics && idx >= 0) {
                runCatching { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
            }
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    private fun lighten(color: Int, amount: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * amount).toInt().coerceIn(0, 255)
        val g = (Color.green(color) + (255 - Color.green(color)) * amount).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) + (255 - Color.blue(color)) * amount).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
