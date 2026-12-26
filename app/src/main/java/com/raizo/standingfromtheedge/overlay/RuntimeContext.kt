package com.raizo.standingfromtheedge.overlay

import com.raizo.standingfromtheedge.settings.SettingsStore

/**
 * Shared view of the current foreground app, keyboard state and orientation.
 * The AccessibilityService updates it, and OverlayController uses it to pick
 * the correct side/context pie menu without stacking menus in one place.
 */
object RuntimeContext {
    @Volatile
    var foregroundPackage: String = ""
    @Volatile
    var keyboardOpen: Boolean = false
    @Volatile
    var orientation: Int = android.content.res.Configuration.ORIENTATION_PORTRAIT
    private val listeners = mutableListOf<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun notifyChanged() {
        listeners.toList().forEach { runCatching { it() } }
    }

    fun resolveContextKey(settings: SettingsStore.AppSettings): SettingsStore.ContextKey = when {
        foregroundPackage.isNotEmpty() && foregroundPackage in settings.appContextPackages ->
            SettingsStore.ContextKey.APPS
        keyboardOpen -> SettingsStore.ContextKey.KEYBOARD
        orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ->
            SettingsStore.ContextKey.LANDSCAPE
        else -> SettingsStore.ContextKey.DEFAULT
    }
}
