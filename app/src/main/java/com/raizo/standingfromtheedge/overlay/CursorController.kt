package com.raizo.standingfromtheedge.overlay

import android.app.Application
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.raizo.standingfromtheedge.R
import com.raizo.standingfromtheedge.accessibility.EdgeAccessibilityService
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.settings.ThemePalette
import com.raizo.standingfromtheedge.shizuku.ShizukuBridge
import java.util.ArrayDeque
import java.util.concurrent.Executors

/**
 * Floating pointer plus bottom trackpad zone. With Shizuku it injects real
 * SOURCE_MOUSE events so Termux:X11 and VNC viewers see the pointer move.
 * Without Shizuku it draws the overlay pointer and uses AccessibilityService
 * taps and swipes at its position; hover and real mouse movement require Shizuku.
 */
object CursorController {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val injectionExecutor = Executors.newSingleThreadExecutor()
    private var app: Application? = null
    private var wm: WindowManager? = null
    private var cursorView: CursorView? = null
    private var cursorParams: WindowManager.LayoutParams? = null
    private var closeView: CloseButtonView? = null
    private var closeParams: WindowManager.LayoutParams? = null
    private var trackpadView: TrackpadView? = null
    private var trackpadParams: WindowManager.LayoutParams? = null
    private val trail = ArrayDeque<Pair<Float, Float>>()
    private var cursorX = 0f
    private var cursorY = 0f
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var warnedNoShizuku = false

    private val hideRunnable = Runnable { hideCursorOnly() }

    /** Installs hooks into the overlay lifecycle and the cursor slice actions. */
    fun attach(application: Application) {
        app = application
        wm = application.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        CursorControllerHost.hideAll = { hideAll() }
        CursorControllerHost.onSettingsChanged = { onSettingsChanged() }
        FeatureHooks.toggleCursor = { toggleCursor(application) }
        FeatureHooks.toggleTrackpad = { toggleTrackpad(application) }
    }

    fun isCursorVisible(): Boolean = cursorView != null

    fun isTrackpadVisible(): Boolean = trackpadView != null

    fun toggleCursor(context: Context) {
        if (cursorView != null) {
            hideCursorOnly()
            return
        }
        if (!canShow(context)) {
            Toast.makeText(context, R.string.toast_no_overlay, Toast.LENGTH_SHORT).show()
            return
        }
        val shizukuReady = ShizukuBridge.isReady()
        if (!shizukuReady && !warnedNoShizuku) {
            warnedNoShizuku = true
            Toast.makeText(context, R.string.toast_shizuku_needed, Toast.LENGTH_LONG).show()
        }
        val (w, h) = screenBounds()
        cursorX = w / 2f
        cursorY = h / 2f
        trail.clear()
        showCursorWindows()
        if (SettingsStore.get().settings.cursor.trackpadEnabled) showTrackpad(context)
        scheduleAutoHide()
        if (SettingsStore.get().settings.cursor.realMouseInjection && shizukuReady) {
            injectAsync { ShizukuBridge.injectMouse(MotionEvent.ACTION_MOVE, cursorX, cursorY, 0) }
        }
    }

    fun toggleTrackpad(context: Context) {
        if (trackpadView != null) {
            hideTrackpad()
            return
        }
        if (!canShow(context)) {
            Toast.makeText(context, R.string.toast_no_overlay, Toast.LENGTH_SHORT).show()
            return
        }
        showTrackpad(context)
    }

    private fun canShow(context: Context): Boolean {
        val enabled = SettingsStore.get().settings.masterEnabled
        val permitted = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        return enabled && permitted && OverlayController.isRunning()
    }

    private fun showCursorWindows() {
        val application = app ?: return
        val manager = wm ?: return
        val density = application.resources.displayMetrics.density
        val settings = SettingsStore.get().settings.cursor
        val size = (120f * density).toInt()
        val closeSize = (38f * density).toInt()
        val palette = ThemePalette.byId(SettingsStore.get().settings.themePreset)

        val view = CursorView(application, settings.color, settings.trail)
        val lp = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (cursorX - size / 2f).toInt()
            y = (cursorY - size / 2f).toInt()
        }
        val close = CloseButtonView(application) { hideAll() }
        val closeLp = WindowManager.LayoutParams(
            closeSize, closeSize, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (cursorX + 24f * density).toInt()
            y = (cursorY - 50f * density).toInt()
        }
        runCatching {
            manager.addView(view, lp)
            manager.addView(close, closeLp)
            cursorView = view
            cursorParams = lp
            closeView = close
            closeParams = closeLp
            view.update(cursorX, cursorY, trail.toList())
        }.onFailure {
            runCatching { manager.removeViewImmediate(view) }
            runCatching { manager.removeViewImmediate(close) }
        }
    }

    private fun showTrackpad(context: Context) {
        val application = app ?: return
        val manager = wm ?: return
        val density = application.resources.displayMetrics.density
        val (w, h) = screenBounds()
        val kbd = keyboardInset()
        val padH = (132f * density).toInt()
        val left = (16f * density).toInt()
        val top = (h - kbd - padH - 12f * density).toInt().coerceAtLeast(0)
        val palette = ThemePalette.byId(SettingsStore.get().settings.themePreset)
        val view = TrackpadView(application, left, top, palette, this)
        val lp = WindowManager.LayoutParams(
            (w - left * 2).coerceAtLeast(200), padH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = left
            y = top
        }
        runCatching {
            manager.addView(view, lp)
            trackpadView = view
            trackpadParams = lp
        }.onFailure { runCatching { manager.removeViewImmediate(view) } }
    }

    /** Applies invert X/Y and speed, then updates both the visual and real pointer. */
    fun moveBy(dx: Float, dy: Float) {
        val settings = SettingsStore.get().settings.cursor
        val fx = (if (settings.invertX) -dx else dx) * settings.speed
        val fy = (if (settings.invertY) -dy else dy) * settings.speed
        val (w, h) = screenBounds()
        cursorX = (cursorX + fx).coerceIn(0f, w.toFloat())
        cursorY = (cursorY + fy).coerceIn(0f, h.toFloat())
        trail.addLast(cursorX to cursorY)
        while (trail.size > 8) trail.removeFirst()
        updateCursorPosition()
        scheduleAutoHide()
        if (settings.realMouseInjection && ShizukuBridge.isReady()) {
            injectAsync { ShizukuBridge.injectMouse(MotionEvent.ACTION_MOVE, cursorX, cursorY, 0) }
        }
    }

    fun scrollBy(deltaY: Float) {
        val settings = SettingsStore.get().settings.cursor
        if (settings.realMouseInjection && ShizukuBridge.isReady()) {
            injectAsync { ShizukuBridge.injectScroll(cursorX, cursorY, deltaY / 120f) }
        } else {
            val targetY = (cursorY + deltaY).coerceIn(40f, screenBounds().second - 40f)
            EdgeAccessibilityService.instance?.swipeAt(cursorX, cursorY, cursorX, targetY, 200L)
        }
        scheduleAutoHide()
    }

    fun tap() {
        val settings = SettingsStore.get().settings.cursor
        if (settings.realMouseInjection && ShizukuBridge.isReady()) {
            injectAsync { ShizukuBridge.clickAt(cursorX, cursorY) }
        } else {
            EdgeAccessibilityService.instance?.tapAt(cursorX, cursorY, false)
        }
        scheduleAutoHide()
    }

    fun startLongPress() {
        dragStartX = cursorX
        dragStartY = cursorY
        val settings = SettingsStore.get().settings.cursor
        if (settings.realMouseInjection && ShizukuBridge.isReady()) {
            injectAsync {
                ShizukuBridge.injectMouse(
                    MotionEvent.ACTION_BUTTON_PRESS, cursorX, cursorY, MotionEvent.BUTTON_PRIMARY
                )
            }
        } else {
            EdgeAccessibilityService.instance?.tapAt(cursorX, cursorY, true)
        }
        scheduleAutoHide()
    }

    fun dragBy(dx: Float, dy: Float) {
        moveBy(dx, dy)
        val settings = SettingsStore.get().settings.cursor
        if (settings.realMouseInjection && ShizukuBridge.isReady()) {
            injectAsync {
                ShizukuBridge.injectMouse(
                    MotionEvent.ACTION_MOVE, cursorX, cursorY, MotionEvent.BUTTON_PRIMARY
                )
            }
        }
    }

    fun finishLongPress(dragMoved: Boolean) {
        val settings = SettingsStore.get().settings.cursor
        if (settings.realMouseInjection && ShizukuBridge.isReady()) {
            injectAsync {
                ShizukuBridge.injectMouse(MotionEvent.ACTION_BUTTON_RELEASE, cursorX, cursorY, 0)
            }
        } else if (dragMoved) {
            // Accessibility gestures are atomic; emulate the drag as one swipe
            // from the press point to the final cursor position.
            EdgeAccessibilityService.instance?.swipeAt(dragStartX, dragStartY, cursorX, cursorY, 300L)
        }
        scheduleAutoHide()
    }

    private fun updateCursorPosition() {
        val manager = wm ?: return
        val view = cursorView ?: return
        val lp = cursorParams ?: return
        val close = closeView ?: return
        val closeLp = closeParams ?: return
        val density = app?.resources?.displayMetrics?.density ?: 1f
        lp.x = (cursorX - view.width / 2f).toInt()
        lp.y = (cursorY - view.height / 2f).toInt()
        val (w, h) = screenBounds()
        closeLp.x = (cursorX + 24f * density).toInt().coerceAtMost(w - close.width)
        closeLp.y = (cursorY - 50f * density).toInt().coerceIn(0, h - close.height)
        runCatching {
            manager.updateViewLayout(view, lp)
            manager.updateViewLayout(close, closeLp)
            view.update(cursorX, cursorY, trail.toList())
        }
    }

    private fun scheduleAutoHide() {
        mainHandler.removeCallbacks(hideRunnable)
        val seconds = SettingsStore.get().settings.cursor.autoHideSeconds.coerceIn(1, 30)
        mainHandler.postDelayed(hideRunnable, seconds * 1000L)
    }

    private fun hideCursorOnly() {
        mainHandler.removeCallbacks(hideRunnable)
        val manager = wm ?: return
        cursorView?.let { runCatching { manager.removeViewImmediate(it) } }
        closeView?.let { runCatching { manager.removeViewImmediate(it) } }
        cursorView = null
        cursorParams = null
        closeView = null
        closeParams = null
        trail.clear()
    }

    private fun hideTrackpad() {
        trackpadView?.let { runCatching { wm?.removeViewImmediate(it) } }
        trackpadView = null
        trackpadParams = null
    }

    fun hideAll() {
        hideCursorOnly()
        hideTrackpad()
    }

    fun onSettingsChanged() {
        val application = app ?: return
        if (!canShow(application) || !OverlayController.isRunning()) {
            hideAll()
            return
        }
        if (cursorView != null) {
            hideCursorOnly()
            showCursorWindows()
            scheduleAutoHide()
        }
        if (trackpadView != null) {
            hideTrackpad()
            showTrackpad(application)
        }
    }

    private fun injectAsync(block: () -> Boolean) {
        injectionExecutor.execute { runCatching { block() } }
    }

    private fun screenBounds(): Pair<Int, Int> = OverlayController.screenMetrics()

    private fun keyboardInset(): Int {
        val display: Display = wm?.defaultDisplay ?: return 0
        val real = DisplayMetrics()
        val usable = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(real)
        @Suppress("DEPRECATION")
        display.getMetrics(usable)
        return (real.heightPixels - usable.heightPixels).coerceAtLeast(0)
    }
}
