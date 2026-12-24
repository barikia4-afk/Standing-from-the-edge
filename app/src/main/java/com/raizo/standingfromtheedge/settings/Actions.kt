package com.raizo.standingfromtheedge.settings

/**
 * Catalog of every action that can be placed in a pie slice.
 * Action ids are stable strings so saved layouts and backups stay readable.
 */
object Actions {
    const val BACK = "back"
    const val HOME = "home"
    const val RECENTS = "recents"
    const val NOTIFICATIONS = "notifications"
    const val QUICK_SETTINGS = "quick_settings"
    const val LOCK = "lock"
    const val SCREENSHOT = "screenshot"
    const val CURSOR_TOGGLE = "cursor_toggle"
    const val TRACKPAD_TOGGLE = "trackpad_toggle"
    const val APP_LAUNCHER = "app_launcher"
    const val AI_ASSISTANT = "ai_assistant"
    const val AI_ASK_PAGE = "ai_ask_page"
    const val AI_TRANSLATE = "ai_translate"

    data class Def(val id: String, val label: String, val group: String)

    val ALL: List<Def> = listOf(
        Def(APP_LAUNCHER, "App launcher", "Apps and AI"),
        Def(AI_ASSISTANT, "AI assistant", "Apps and AI"),
        Def(AI_ASK_PAGE, "Ask about this page", "Apps and AI"),
        Def(AI_TRANSLATE, "Translate page", "Apps and AI"),
        Def(CURSOR_TOGGLE, "Cursor on/off", "Cursor"),
        Def(TRACKPAD_TOGGLE, "Trackpad on/off", "Cursor"),
        Def(BACK, "Back", "System"),
        Def(HOME, "Home", "System"),
        Def(RECENTS, "Recents", "System"),
        Def(NOTIFICATIONS, "Notifications", "System"),
        Def(QUICK_SETTINGS, "Quick settings", "System"),
        Def(LOCK, "Lock screen", "System"),
        Def(SCREENSHOT, "Screenshot", "System")
    )

    private val byId: Map<String, Def> = ALL.associateBy { it.id }

    fun label(id: String): String = byId[id]?.label ?: id

    fun shortLabel(id: String): String = when (id) {
        APP_LAUNCHER -> "Apps"
        AI_ASSISTANT -> "AI"
        AI_ASK_PAGE -> "Page"
        AI_TRANSLATE -> "Trans"
        CURSOR_TOGGLE -> "Cursor"
        TRACKPAD_TOGGLE -> "Pad"
        BACK -> "Back"
        HOME -> "Home"
        RECENTS -> "Recents"
        NOTIFICATIONS -> "Notes"
        QUICK_SETTINGS -> "Quick"
        LOCK -> "Lock"
        SCREENSHOT -> "Shot"
        else -> id.take(5)
    }

    fun isValid(id: String): Boolean = byId.containsKey(id)

    /** The requested default layout: left holds apps and AI, right holds cursor and system. */
    fun defaultSlices(side: SettingsStore.Side): MutableList<String> = when (side) {
        SettingsStore.Side.LEFT -> mutableListOf(APP_LAUNCHER, AI_ASSISTANT, AI_ASK_PAGE, AI_TRANSLATE)
        SettingsStore.Side.RIGHT -> mutableListOf(
            CURSOR_TOGGLE, BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, LOCK, SCREENSHOT
        )
    }
}
