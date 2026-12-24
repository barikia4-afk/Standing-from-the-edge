package com.raizo.standingfromtheedge.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import com.raizo.standingfromtheedge.settings.ThemePalette

/**
 * Bottom trackpad zone: the finger stays low on the screen while the pointer
 * moves at the target. Supports relative movement, tap, long press, drag and
 * scroll (via the Scroll mode chip or a two-finger vertical swipe).
 */
class TrackpadView(
    context: Context,
    private val windowLeft: Int,
    private val windowTop: Int,
    private val palette: ThemePalette,
    private val controller: CursorController
) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val handler = Handler(Looper.getMainLooper())
    private var scrollMode = false
    private var modeChip = RectF()
    private var lastX = 0f
    private var lastY = 0f
    private var totalMove = 0f
    private var longPressActive = false
    private var dragMoved = false
    private var downTime = 0L
    private var multiTouch = false

    private val longPressRunnable = Runnable {
        longPressActive = true
        dragMoved = false
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        controller.startLongPress()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val chipW = 92f * density
        val chipH = 28f * density
        modeChip.set(w - chipW - 14f * density, 10f * density, w - 14f * density, 10f * density + chipH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 6f * density
        val rect = RectF(pad, pad, width - pad, height - pad)
        fill.color = palette.pieFill
        fill.alpha = if (palette.id == ThemePalette.GLASS) 195 else 235
        canvas.drawRoundRect(rect, 16f * density, 16f * density, fill)
        stroke.color = palette.pieStroke
        stroke.strokeWidth = 1.5f * density
        canvas.drawRoundRect(rect, 16f * density, 16f * density, stroke)

        dot.color = palette.muted
        dot.alpha = 70
        var y = 46f * density
        while (y < height - 12f * density) {
            var x = 18f * density
            while (x < width - 18f * density) {
                canvas.drawCircle(x, y, 1.1f * density, dot)
                x += 14f * density
            }
            y += 14f * density
        }

        label.color = palette.text
        label.textSize = 11f * density
        label.text = "TRACKPAD - MOVE"
        if (scrollMode) label.text = "TRACKPAD - SCROLL"
        canvas.drawText(label.text.toString(), 18f * density, 29f * density, label)

        fill.alpha = 255
        fill.color = if (scrollMode) palette.accent else palette.pieFill
        canvas.drawRoundRect(modeChip, 8f * density, 8f * density, fill)
        stroke.color = palette.accent
        stroke.strokeWidth = 1.2f * density
        canvas.drawRoundRect(modeChip, 8f * density, 8f * density, stroke)
        label.color = if (scrollMode) Color.WHITE else palette.text
        label.textSize = 10f * density
        label.text = if (scrollMode) "SCROLL" else "SCROLL OFF"
        canvas.drawText(label.text.toString(), modeChip.centerX(), modeChip.centerY() + 3.5f * density, label)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.rawX
                lastY = event.rawY
                totalMove = 0f
                multiTouch = false
                downTime = System.currentTimeMillis()
                longPressActive = false
                dragMoved = false
                if (event.rawX - windowLeft in modeChip.left..modeChip.right &&
                    event.rawY - windowTop in modeChip.top..modeChip.bottom
                ) {
                    scrollMode = !scrollMode
                    invalidate()
                    return true
                }
                handler.postDelayed(longPressRunnable, 520L)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = event.pointerCount >= 2
                handler.removeCallbacks(longPressRunnable)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val x = event.rawX
                val y = event.rawY
                val dx = x - lastX
                val dy = y - lastY
                totalMove += kotlin.math.abs(dx) + kotlin.math.abs(dy)
                if (totalMove > 8f * density) handler.removeCallbacks(longPressRunnable)

                if (scrollMode || multiTouch) {
                    controller.scrollBy(dy * 2.2f)
                } else if (longPressActive) {
                    dragMoved = true
                    controller.dragBy(dx, dy)
                } else {
                    controller.moveBy(dx, dy)
                }
                lastX = x
                lastY = y
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    if (longPressActive) {
                        controller.finishLongPress(dragMoved)
                    } else if (totalMove < 8f * density && System.currentTimeMillis() - downTime < 520L) {
                        controller.tap()
                    }
                }
                multiTouch = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
