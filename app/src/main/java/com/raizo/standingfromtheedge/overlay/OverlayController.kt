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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.raizo.standingfromtheedge.settings.PermissionState
import com.raizo.standingfromtheedge.settings.SettingsStore
import com.raizo.standingfromtheedge.settings.ThemePalette

/**
 * Owns all overlay windows: two small edge handles, one active pie menu, and
 * (in later features) the cursor and trackpad windows. Every window is removed
 * on stop/pause/failure so no invisible touch-blocking overlay can survive.
 */
object OverlayController {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val handles = mutableMapOf<SettingsStore.Side, HandleView>()
    private var app: Application? = null
    private var wm: WindowManager? = null
    private var activePie: PieMenuView? = null
    private var activePieParams: WindowManager.LayoutParams? = null
    private var activePieSide: SettingsStore.Side? = null
    private var activePieContext: SettingsStore.ContextKey? = null
    private var started = false
    private var paused = false
    private var pendingRebuild = false

    private val settingsListener: () -> Unit = { onSettingsChanged() }
    private val contextListener: () -> Unit = { onContextChanged() }
    private val timeoutRunnable = Runnable { closePie() }

    fun attach(application: Application) {
        if (app == application) return
        app = application
        wm = application.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        SettingsStore.get().addListener(settingsListener)
        RuntimeContext.addListener(contextListener)
    }

    fun start() {
        started = true
        paused = false
        rebuildHandles()
    }

    fun pause() {
        paused = true
        removeAllViews()
    }

    fun resume() {
        paused = false
        rebuildHandles()
    }

    fun stop() {
        started = false
        paused = false
        removeAllViews()
    }

    fun currentSettings(): SettingsStore.AppSettings? = app?.let { SettingsStore.get().settings }

    fun isRunning(): Boolean = started && !paused

    private fun canShow(): Boolean {
        val application = app ?: return false
        if (!started || paused) return false
        val settings = SettingsStore.get().settings
        if (!settings.masterEnabled) return false
        return runCatching { Settings.canDrawOverlays(application) }.getOrDefault(false)
    }

    fun screenMetrics(): Pair<Int, Int> {
        val display: Display = wm?.defaultDisplay ?: return (1080 to 1920)
        val real = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(real)
        return real.widthPixels to real.heightPixels
    }

    private fun keyboardInsetPx(): Int {
        val display: Display = wm?.defaultDisplay ?: return 0
        val real = DisplayMetrics()
        val usable = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(real)
        @Suppress("DEPRECATION")
        display.getMetrics(usable)
        return (real.heightPixels - usable.heightPixels).coerceAtLeast(0)
    }

    /** Recreates handle windows with current style, size and position settings. */
    fun rebuildHandles() {
        handles.values.toList().forEach { safeRemove(it) }
        handles.clear()
        val application = app ?: return
        val manager = wm ?: return
        if (!canShow()) {
            closePie()
            return
        }
        val settings = SettingsStore.get().settings
        val palette = ThemePalette.byId(settings.themePreset)
        val (screenW, screenH) = screenMetrics()
        val inset = keyboardInsetPx()
        for (side in SettingsStore.Side.entries) {
            val cfg = SettingsStore.get().handleConfig(side)
            val view = HandleView(application, side)
            val lp = view.configure(cfg, palette, screenW, screenH, if (cfg.stayAboveKeyboard) inset else 0)
            try {
                manager.addView(view, lp)
                handles[side] = view
            } catch (_: Exception) {
                // Bad token or display change: clean up instead of leaving a ghost window.
                removeAllViews()
                return
            }
        }
    }

    /** Opens the half-circle pie for one side and the currently resolved context. */
    fun openPie(side: SettingsStore.Side, touchRawY: Float): Boolean {
        val application = app ?: return false
        val manager = wm ?: return false
        if (!canShow()) return false
        closePie()

        val store = SettingsStore.get()
        val settings = store.settings
        val ctx = RuntimeContext.resolveContextKey(settings)
        val pie = store.pieConfig(side, ctx)
        val palette = ThemePalette.byId(settings.themePreset)
        val density = application.resources.displayMetrics.density
        val (screenW, screenH) = screenMetrics()
        val kbd = keyboardInsetPx()
        val usableH = (screenH - kbd).coerceAtLeast(200)
        val radius = settings.pieSizeDp * density
        val margin = 14f * density
        val handleCfg = store.handleConfig(side)
        val edgeInsetPx = handleCfg.edgeInsetDp * density

        val centerY = touchRawY.coerceIn(radius + margin + 8f * density, usableH - radius - margin - 8f * density)
        val centerX = if (side == SettingsStore.Side.LEFT) edgeInsetPx else screenW - edgeInsetPx
        val windowLeft = if (side == SettingsStore.Side.LEFT) {
            (centerX - margin).toInt()
        } else {
            (centerX - radius - margin).toInt()
        }
        val windowTop = (centerY - radius - margin).toInt()
        val windowW = (radius + margin * 2f).toInt()
        val windowH = (radius * 2f + margin * 2f).toInt()
        val localCx = centerX - windowLeft
        val localCy = centerY - windowTop

        val menu = PieMenuView(
            context = application,
            side = side,
            windowLeft = windowLeft,
            windowTop = windowTop,
            centerX = localCx,
            centerY = localCy,
            radiusPx = radius,
            innerColor = pie.innerColor,
            slices = pie.slices,
            palette = palette,
            haptics = settings.haptics,
            onSelect = { actionId ->
                closePie()
                OverlayActions.execute(application, side, ctx, actionId)
            },
            onRelease = { closePie() }
        )
        val lp = WindowManager.LayoutParams(
            windowW, windowH, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = windowLeft
            y = windowTop
        }
        return try {
            manager.addView(menu, lp)
            activePie = menu
            activePieParams = lp
            activePieSide = side
            activePieContext = ctx
            handles[side]?.highlight(true)
            // One short vibration confirms the menu opened under the finger.
            if (settings.haptics) {
                runCatching { menu.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
            }
            mainHandler.removeCallbacks(timeoutRunnable)
            mainHandler.postDelayed(timeoutRunnable, settings.menuTimeoutSeconds * 1000L)
            true
        } catch (_: Exception) {
            safeRemove(menu)
            false
        }
    }

    /** Forwards handle-owned pointer moves to the active pie so highlight tracks the finger. */
    fun onPiePointerMove(rawX: Float, rawY: Float) {
        val pie = activePie ?: return
        // Keep a slow swipe alive: every move restarts the timeout so the menu
        // never closes early while the finger is still deciding.
        mainHandler.removeCallbacks(timeoutRunnable)
        mainHandler.postDelayed(timeoutRunnable, SettingsStore.get().settings.menuTimeoutSeconds * 1000L)
        val ev = MotionEvent.obtain(
            android.os.SystemClock.uptimeMillis(), android.os.SystemClock.uptimeMillis(),
            MotionEvent.ACTION_MOVE, rawX, rawY, 0
        )
        runCatching { pie.dispatchTouchEvent(ev) }
        ev.recycle()
    }

    /** Retracts the menu on release and forwards the final touch for slice selection. */
    fun onPiePointerUp(rawX: Float, rawY: Float) {
        activePie?.let { pie ->
            val ev = MotionEvent.obtain(
                android.os.SystemClock.uptimeMillis(), android.os.SystemClock.uptimeMillis(),
                MotionEvent.ACTION_UP, rawX, rawY, 0
            )
            runCatching { pie.dispatchTouchEvent(ev) }
            ev.recycle()
        }
        closePie()
        applyPendingRebuild()
    }

    /** Closes the menu on a system cancel without ever selecting a slice. */
    fun onPiePointerCancel(rawX: Float, rawY: Float) {
        activePie?.let { pie ->
            val ev = MotionEvent.obtain(
                android.os.SystemClock.uptimeMillis(), android.os.SystemClock.uptimeMillis(),
                MotionEvent.ACTION_CANCEL, rawX, rawY, 0
            )
            runCatching { pie.dispatchTouchEvent(ev) }
            ev.recycle()
        }
        closePie()
        applyPendingRebuild()
    }

    fun closePie() {
        mainHandler.removeCallbacks(timeoutRunnable)
        activePie?.let { safeRemove(it) }
        activePie = null
        activePieParams = null
        activePieSide?.let { side -> handles[side]?.highlight(false) }
        activePieSide = null
        activePieContext = null
    }

    private fun onSettingsChanged() {
        // Never rebuild or close while a finger owns the open menu: that would
        // cancel the touch and make the menu flicker or vanish mid-swipe.
        if (activePie != null) {
            pendingRebuild = true
            return
        }
        rebuildHandles()
        closePie()
        CursorControllerHost.onSettingsChanged()
    }

    private fun onContextChanged() {
        if (activePie != null) {
            pendingRebuild = true
            return
        }
        rebuildHandles()
    }

    /** Applies a settings or context rebuild that arrived during an active gesture. */
    private fun applyPendingRebuild() {
        if (!pendingRebuild) return
        pendingRebuild = false
        rebuildHandles()
        CursorControllerHost.onSettingsChanged()
    }

    private fun safeRemove(view: View) {
        runCatching { wm?.removeViewImmediate(view) }
    }

    private fun removeAllViews() {
        mainHandler.removeCallbacks(timeoutRunnable)
        activePie?.let { safeRemove(it) }
        activePie = null
        activePieParams = null
        activePieSide = null
        activePieContext = null
        handles.values.toList().forEach { safeRemove(it) }
        handles.clear()
        CursorControllerHost.hideAll()
    }
}

/** Small hook so cursor/trackpad windows are also cleaned up when overlay stops. */
object CursorControllerHost {
    var hideAll: () -> Unit = {}
    var onSettingsChanged: () -> Unit = {}
}

/** Convenience helper for permission checks from overlay code. */
fun overlayPermissionGranted(context: Context): Boolean =
    PermissionState(context).overlayGranted()
