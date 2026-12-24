package com.raizo.standingfromtheedge.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.raizo.standingfromtheedge.settings.Actions
import com.raizo.standingfromtheedge.settings.ThemePalette

/** Small Canvas preview of the active theme, pie size and cursor color. */
class PiePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)

    fun render(
        palette: ThemePalette,
        innerColor: Int,
        slices: List<String>,
        cursorColor: Int,
        trail: Boolean
    ) {
        this.palette = palette
        this.innerColor = innerColor
        this.slices = slices
        this.cursorColor = cursorColor
        this.trail = trail
        invalidate()
    }

    private var palette: ThemePalette = ThemePalette.PRESETS.first()
    private var innerColor: Int = 0xFF5D4033.toInt()
    private var slices: List<String> = listOf(
        Actions.CURSOR_TOGGLE, Actions.BACK, Actions.HOME, Actions.RECENTS
    )
    private var cursorColor: Int = 0xFF5D4033.toInt()
    private var trail: Boolean = true

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val density = resources.displayMetrics.density
        canvas.drawColor(palette.background)

        if (palette.dotted) {
            dot.color = withAlpha(palette.border, 40)
            var y = 10 * density
            while (y < h) {
                var x = 10 * density
                while (x < w) {
                    canvas.drawCircle(x, y, 1.2f * density, dot)
                    x += 12 * density
                }
                y += 12 * density
            }
        }

        // Scale the configured pie radius into the preview box.
        val radius = (h * 0.42f).coerceAtMost(w * 0.25f)
        val cx = w - 10 * density
        val cy = h / 2f
        val items = slices.ifEmpty { listOf(Actions.BACK, Actions.HOME, Actions.RECENTS) }
        val step = 180f / items.size

        for (i in items.indices) {
            val start = 90f + i * step + 2f
            val sweep = step - 4f
            fill.color = palette.pieFill
            fill.alpha = palette.glassAlpha.coerceIn(20, 235)
            canvas.drawArc(RectF(cx - radius, cy - radius, cx + radius, cy + radius),
                start, sweep, true, fill)
            stroke.color = palette.pieStroke
            stroke.strokeWidth = 1.5f * density
            canvas.drawArc(RectF(cx - radius, cy - radius, cx + radius, cy + radius),
                start, sweep, true, stroke)

            val mid = Math.toRadians((start + sweep / 2f).toDouble())
            val lr = radius * 0.68f
            val lx = cx + kotlin.math.cos(mid).toFloat() * lr
            val ly = cy + kotlin.math.sin(mid).toFloat() * lr
            text.color = palette.text
            text.textSize = 10 * density
            text.text = Actions.shortLabel(items[i])
            canvas.drawText(text.text.toString(), lx, ly + 3.5f * density, text)
        }

        fill.alpha = 255
        fill.color = innerColor
        canvas.drawCircle(cx, cy, radius * 0.3f, fill)
        stroke.color = palette.pieStroke
        canvas.drawCircle(cx, cy, radius * 0.3f, stroke)

        val px = w * 0.38f
        val py = h * 0.62f
        if (trail) {
            for (i in 1..5) {
                dot.color = withAlpha(cursorColor, 30 + i * 25)
                canvas.drawCircle(px - i * 9 * density, py + i * 4 * density,
                    (2 + i * 0.5f) * density, dot)
            }
        }
        dot.color = cursorColor
        canvas.drawCircle(px, py, 7 * density, dot)
        stroke.color = Color.WHITE
        stroke.strokeWidth = 1.5f * density
        canvas.drawCircle(px, py, 7 * density, stroke)
    }

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)
}
