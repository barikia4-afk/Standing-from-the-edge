package com.raizo.standingfromtheedge.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.settings.ThemePalette
import com.raizo.standingfromtheedge.ui.HandleArt

/**
 * One small, transparent edge window hosting a single handle style.
 * The window is WRAP_CONTENT sized and confined to at most 200 dp along the
 * edge so it never blocks unrelated touches and respects the system back gesture.
 */
class HandleView(
    context: Context,
    val side: SettingsStore.Side
) : View(context) {
    private val density = resources.displayMetrics.density
    private var params: LayoutParams? = null
    private var palette: ThemePalette = ThemePalette.PRESETS.first()
    private var accentColor = 0xFF5D4033.toInt()
    private var style = "pill"
    private var pressed = false
    private var downX = 0f
    private var downY = 0f
    private var pieOpenedByThisTouch = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val inset = 8f * density
        val rect = RectF(inset, inset, width - inset, height - inset)
        HandleArt.draw(canvas, style, rect, accentColor, palette.accent)
    }

    /** Applies settings and builds the WindowManager layout params for this side. */
    fun configure(
        config: SettingsStore.HandleConfig,
        palette: ThemePalette,
        screenW: Int,
        screenH: Int,
        keyboardInsetPx: Int
    ): LayoutParams {
        this.palette = palette
        this.style = if (HandleArt.STYLES.contains(config.style)) config.style else "pill"
        this.accentColor = palette.accent

        // Android limits per-edge gesture exclusion to about 200 dp. Cap the
        // touch strip height so swipe-back along the edge remains available.
        val maxStripPx = (200f * density).toInt()
        val desiredPx = (config.lengthDp * density + 16f * density).toInt()
        val stripH = minOf(desiredPx, maxStripPx).coerceAtLeast((48f * density).toInt())
        val stripW = maxOf(config.thicknessDp * 2.4f * density, 46f * density).toInt()

        // When the keyboard is open and the user asked to stay above it, shift
        // the handle center up by half the reported keyboard inset.
        val availableH = (screenH - keyboardInsetPx).coerceAtLeast(stripH)
        val centerY = availableH * config.verticalPosPct / 100f
        val top = (centerY - stripH / 2f).toInt().coerceIn(0, (availableH - stripH).coerceAtLeast(0))
        val insetPx = (config.edgeInsetDp * density).toInt()
        val left = if (side == SettingsStore.Side.LEFT) insetPx else screenW - insetPx - stripW

        alpha = (config.visibilityPct / 100f).coerceIn(0.15f, 1f)
        invalidate()

        val lp = LayoutParams(
            stripW, stripH, LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or
                LayoutParams.FLAG_NOT_TOUCH_MODAL or
                LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            x = left.coerceAtLeast(0)
            y = top.coerceAtLeast(0)
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        params = lp
        return lp
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val controller = OverlayController.get()
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                pressed = true
                downX = event.rawX
                downY = event.rawY
                pieOpenedByThisTouch = false
                alpha = 1f
                invalidate()
                // A touch on the handle opens the pie on this side immediately.
                pieOpenedByThisTouch = controller.openPie(side, event.rawY)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                // A swipe that starts on the handle also keeps its own side open
                // and updates the highlight under the finger.
                val dx = event.rawX - downX
                if (kotlin.math.abs(dx) > 8f * density && !pieOpenedByThisTouch) {
                    pieOpenedByThisTouch = controller.openPie(side, event.rawY)
                }
                controller.onPiePointerMove(event.rawX, event.rawY)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressed = false
                params?.let { configureAlphaFromSettings() }
                invalidate()
                controller.onPiePointerUp(event.rawX, event.rawY)
                return true
            }
            MotionEvent.ACTION_OUTSIDE -> {
                // Touches just outside the small handle strip still open the pie
                // for that side when they land in the same edge zone.
                val nearEdge = if (side == SettingsStore.Side.LEFT) {
                    event.rawX < 70f * density
                } else {
                    event.rawX > resources.displayMetrics.widthPixels - 70f * density
                }
                if (nearEdge) {
                    controller.openPie(side, event.rawY)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun configureAlphaFromSettings() {
        val cfg = OverlayController.get().currentSettings()?.handles?.get(side.name.lowercase())
        alpha = ((cfg?.visibilityPct ?: 100) / 100f).coerceIn(0.15f, 1f)
    }

    fun highlight(pressedState: Boolean) {
        pressed = pressedState
        if (pressedState) {
            alpha = 1f
        } else {
            configureAlphaFromSettings()
        }
        invalidate()
    }
}
