package com.raizo.standingfromtheedge.accessibility

import android.accessibilityservice.AccessibilityEvent
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.raizo.standingfromtheedge.R
import com.raizo.standingfromtheedge.overlay.EdgeOverlayService
import com.raizo.standingfromtheedge.overlay.RuntimeContext
import com.raizo.standingfromtheedge.settings.Actions
import com.raizo.standingfromtheedge.settings.SettingsStore

/**
 * Provides global system actions, keyboard/foreground context detection,
 * Accessibility-based taps and swipes (when Shizuku is absent), and on-demand
 * screen text reading for the AI slice. Password fields are always skipped.
 */
class EdgeAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        RuntimeContext.foregroundPackage = rootInActiveWindow?.packageName?.toString() ?: ""
        RuntimeContext.orientation = resources.configuration.orientation
        RuntimeContext.notifyChanged()
        startOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.let { RuntimeContext.foregroundPackage = it }
            RuntimeContext.keyboardOpen = isKeyboardPackage(event.packageName?.toString())
            RuntimeContext.orientation = resources.configuration.orientation
            RuntimeContext.notifyChanged()
        }
    }

    override fun onInterrupt() {
        RuntimeContext.keyboardOpen = false
        RuntimeContext.notifyChanged()
    }

    override fun onDestroy() {
        instance = null
        RuntimeContext.keyboardOpen = false
        RuntimeContext.notifyChanged()
        super.onDestroy()
    }

    private fun startOverlay() {
        if (!SettingsStore.get().settings.masterEnabled) return
        try {
            startForegroundService(Intent(this, EdgeOverlayService::class.java))
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_service_start_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun isKeyboardPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        val ime = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrDefault(null) ?: return false
        val imePkg = runCatching { ComponentName.unflattenFromString(ime)?.packageName }.getOrNull()
        return pkg == imePkg || pkg.contains("inputmethod", ignoreCase = true)
    }

    /** Performs a global Accessibility action, failing safely on secure screens. */
    fun performAction(actionId: String): Boolean {
        val globalAction = when (actionId) {
            Actions.BACK -> GLOBAL_ACTION_BACK
            Actions.HOME -> GLOBAL_ACTION_HOME
            Actions.RECENTS -> GLOBAL_ACTION_RECENTS
            Actions.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            Actions.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            Actions.LOCK -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                GLOBAL_ACTION_LOCK_SCREEN
            } else null
            Actions.SCREENSHOT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                GLOBAL_ACTION_TAKE_SCREENSHOT
            } else null
            else -> null
        } ?: return false
        return try {
            performGlobalAction(globalAction)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.toast_restricted_screen, Toast.LENGTH_SHORT).show()
            false
        }
    }

    /** Taps or long-presses at a screen coordinate when real mouse injection is unavailable. */
    fun tapAt(x: Float, y: Float, longPress: Boolean): Boolean {
        val duration = if (longPress) 550L else 60L
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return runCatching { dispatchGesture(gesture, null, null) }.getOrDefault(false)
    }

    /** Swipes between screen coordinates using Accessibility gestures. */
    fun swipeAt(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 220L): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return runCatching { dispatchGesture(gesture, null, null) }.getOrDefault(false)
    }

    /** Reads visible non-password text on demand, for preview before any network send. */
    fun readScreenText(): String {
        val root = rootInActiveWindow ?: return ""
        val visited = HashSet<AccessibilityNodeInfo>()
        val out = StringBuilder()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 36 || !visited.add(node)) return
            if (isPasswordNode(node)) return
            val text = node.text?.toString()
            if (!text.isNullOrBlank()) {
                out.append(text.trim())
                out.append('\n')
            }
            for (i in 0 until node.childCount) {
                walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
            }
        }
        runCatching { walk(root, 0) }
        return out.toString().take(8000)
    }

    private fun isPasswordNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val variation = node.inputType and InputType.TYPE_MASK_VARIATION
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        ) return true
        return node.className?.contains("password", ignoreCase = true) == true
    }

    companion object {
        @Volatile
        var instance: EdgeAccessibilityService? = null
            private set
    }
}
