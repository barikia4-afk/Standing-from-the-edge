package com.raizo.standingfromtheedge.overlay

import android.content.Context
import android.widget.Toast
import com.raizo.standingfromtheedge.settings.Actions
import com.raizo.standingfromtheedge.settings.SettingsStore

/**
 * Executes a slice action chosen from a side/context pie menu.
 * Feature-specific handlers are installed by the cursor, launcher and AI
 * components; system actions go through the AccessibilityService.
 */
object OverlayActions {
    fun execute(
        context: Context,
        side: SettingsStore.Side,
        ctx: SettingsStore.ContextKey,
        actionId: String
    ) {
        when (actionId) {
            Actions.CURSOR_TOGGLE -> FeatureHooks.toggleCursor()
            Actions.TRACKPAD_TOGGLE -> FeatureHooks.toggleTrackpad()
            Actions.APP_LAUNCHER -> FeatureHooks.appLauncher(context)
            Actions.AI_ASSISTANT, Actions.AI_ASK_PAGE, Actions.AI_TRANSLATE ->
                FeatureHooks.aiAction(context, actionId)
            else -> FeatureHooks.systemAction(context, actionId)
        }
    }
}

/** Late-bound hooks keep the overlay independent from feature implementation details. */
object FeatureHooks {
    var toggleCursor: () -> Unit = {}
    var toggleTrackpad: () -> Unit = {}
    var appLauncher: (Context) -> Unit = { showUnavailable(it, "App launcher") }
    var aiAction: (Context, String) -> Unit = { c, _ -> showUnavailable(c, "AI assistant") }
    var systemAction: (Context, String) -> Unit = { c, _ -> showUnavailable(c, "System action") }

    private fun showUnavailable(context: Context, name: String) {
        Toast.makeText(context, "$name is not available yet", Toast.LENGTH_SHORT).show()
    }
}
