package com.raizo.standingfromtheedge.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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
    private var baseColor = 0xFF5D4033.toInt()
    private var accentColor = 0xFF5D4033.toInt()
    private var style = "pill"
    private var pressed = false
    private var downX = 0f
    private var downY = 0f
    private var pieOpenedByThisTouch = false

    // Opens the pie after a short hold so a quick tap never flashes the menu.
    private val openRunnable = Runnable {
        pieOpenedByThisTouch = OverlayController.openPie(side, downY)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Flush against the screen edge on the owning side so the glow never
        // pushes the shape inward; the inner side keeps its glow headroom.
        val vInset = 8f * density
        val rect = if (side == SettingsStore.Side.LEFT) {
            RectF(0f, vInset, width - vInset, height - vInset)
        } else {
            RectF(vInset, vInset, width.toFloat(), height - vInset)
        }
        HandleArt.draw(canvas, style, rect, baseColor, accentColor)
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
        val (base, accent) = resolveColors(config, palette)
        this.baseColor = base
        this.accentColor = accent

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
        // Flush at x = 0 on both sides: the window hugs its own screen edge.
        val left = if (side == SettingsStore.Side.LEFT) 0 else screenW - stripW

        // Exclude only the handle strip from the system back gesture so
        // swipe-back keeps working along the rest of the edge.
        systemGestureExclusionRects = listOf(android.graphics.Rect(0, 0, stripW, stripH))

        alpha = (config.visibilityPct / 100f).coerceIn(0.15f, 1f)
        invalidate()

        val lp = LayoutParams(
            stripW, stripH, LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or
                LayoutParams.FLAG_NOT_TOUCH_MODAL or
                LayoutParams.FLAG_LAYOUT_NO_LIMITS,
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
        val controller = OverlayController
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                pressed = true
                downX = event.rawX
                downY = event.rawY
                pieOpenedByThisTouch = false
                alpha = 1f
                invalidate()
                // Menu opens on a short hold at the finger height, or right away
                // when the finger swipes inward before the hold delay ends.
                postDelayed(openRunnable, HOLD_OPEN_MS)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!pieOpenedByThisTouch) {
                    // Track the finger so a hold opens at the current height.
                    downY = event.rawY
                    val dx = event.rawX - downX
                    if (kotlin.math.abs(dx) > 8f * density) {
                        removeCallbacks(openRunnable)
                        pieOpenedByThisTouch = controller.openPie(side, event.rawY)
                    }
                }
                if (pieOpenedByThisTouch) {
                    controller.onPiePointerMove(event.rawX, event.rawY)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(openRunnable)
                pressed = false
                configureAlphaFromSettings()
                invalidate()
                if (pieOpenedByThisTouch) {
                    controller.onPiePointerUp(event.rawX, event.rawY)
                }
                pieOpenedByThisTouch = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                // A system cancel must never count as a selection: close only.
                removeCallbacks(openRunnable)
                pressed = false
                configureAlphaFromSettings()
                invalidate()
                if (pieOpenedByThisTouch) {
                    controller.onPiePointerCancel(event.rawX, event.rawY)
                }
                pieOpenedByThisTouch = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun configureAlphaFromSettings() {
        val cfg = OverlayController.currentSettings()?.handles?.get(side.name.lowercase())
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

    companion object {
        // Milliseconds the finger must rest on the handle before the pie opens.
        private const val HOLD_OPEN_MS = 150L

        /**
         * Resolves the (base, accent) color pair for the selected color mode:
         * Theme follows the palette, Accent is the flat accent color, Contrast
         * uses the palette text color, and Custom uses the picked color. The
         * accent partner is always chosen for readable contrast against base.
         */
        fun resolveColors(config: SettingsStore.HandleConfig, palette: ThemePalette): Pair<Int, Int> =
            when (config.colorMode) {
                "accent" -> palette.accent to palette.accent
                "contrast" -> palette.text to contrastAgainst(palette.text)
                "custom" -> config.customColor to contrastAgainst(config.customColor)
                else -> palette.accent to palette.border
            }

        private fun contrastAgainst(color: Int): Int {
            val luminance = 0.299f * Color.red(color) + 0.587f * Color.green(color) +
                0.114f * Color.blue(color)
            return if (luminance > 127.5f) 0xFF101010.toInt() else 0xFFFFFFFF.toInt()
        }
    }
}
