package com.raizo.standingfromtheedge.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/** Always-visible close button attached to the floating cursor. */
class CloseButtonView(
    context: Context,
    private val onClose: () -> Unit
) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val density = resources.displayMetrics.density
    private var pressed = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.42f
        fill.color = if (pressed) 0xFF5D4033.toInt() else 0xEE221F1C.toInt()
        canvas.drawCircle(cx, cy, r, fill)
        cross.color = Color.WHITE
        cross.strokeWidth = 2f * density
        val arm = r * 0.42f
        canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, cross)
        canvas.drawLine(cx + arm, cy - arm, cx - arm, cy + arm, cross)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { pressed = true; invalidate(); return true }
            MotionEvent.ACTION_UP -> {
                pressed = false
                invalidate()
                onClose()
                return true
            }
            MotionEvent.ACTION_CANCEL -> { pressed = false; invalidate(); return true }
        }
        return super.onTouchEvent(event)
    }
}
