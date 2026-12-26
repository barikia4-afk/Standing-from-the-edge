package com.raizo.standingfromtheedge.settings

import android.graphics.Color

/**
 * Visual palette for the six pie themes. Every screen and overlay view reads
 * its colors from here so a preset applies consistently to both UI and menus.
 */
data class ThemePalette(
    val id: String,
    val name: String,
    val background: Int,
    val surface: Int,
    val border: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val pieFill: Int,
    val pieStroke: Int,
    val glassAlpha: Int,
    val dotted: Boolean,
    val sharp: Boolean,
    val cornerRadiusDp: Float
) {
    companion object {
        const val NAVBARPLUS = "navbarplus"
        const val EXPRESSIVE = "expressive"
        const val GLASS = "glass"
        const val NOIR = "noir"
        const val DOT = "dot"
        const val RETRO = "retro"

        val PRESETS: List<ThemePalette> = listOf(
            ThemePalette(
                NAVBARPLUS, "NavBarPlus",
                background = Color.parseColor("#EADBC8"),
                surface = Color.parseColor("#F4E9DA"),
                border = Color.parseColor("#6B5444"),
                text = Color.parseColor("#5D4033"),
                muted = Color.parseColor("#6B5444"),
                accent = Color.parseColor("#5D4033"),
                pieFill = Color.parseColor("#F2E4D2"),
                pieStroke = Color.parseColor("#5D4033"),
                glassAlpha = 22, dotted = false, sharp = false, cornerRadiusDp = 14f
            ),
            ThemePalette(
                EXPRESSIVE, "Expressive",
                background = Color.parseColor("#F6E3D3"),
                surface = Color.parseColor("#FFF3E7"),
                border = Color.parseColor("#C25E3A"),
                text = Color.parseColor("#4A281C"),
                muted = Color.parseColor("#8C4B33"),
                accent = Color.parseColor("#D26035"),
                pieFill = Color.parseColor("#FFDCC4"),
                pieStroke = Color.parseColor("#C25E3A"),
                glassAlpha = 30, dotted = false, sharp = false, cornerRadiusDp = 20f
            ),
            ThemePalette(
                GLASS, "Glass",
                background = Color.parseColor("#DCE4EA"),
                surface = Color.parseColor("#EFF4F8"),
                border = Color.parseColor("#7B94A6"),
                text = Color.parseColor("#2C3E4C"),
                muted = Color.parseColor("#536C7D"),
                accent = Color.parseColor("#3D7EA6"),
                pieFill = Color.parseColor("#CCDFEC"),
                pieStroke = Color.parseColor("#3D7EA6"),
                glassAlpha = 78, dotted = false, sharp = false, cornerRadiusDp = 18f
            ),
            ThemePalette(
                NOIR, "Noir",
                background = Color.parseColor("#17181B"),
                surface = Color.parseColor("#23252A"),
                border = Color.parseColor("#8D8D93"),
                text = Color.parseColor("#ECE7DF"),
                muted = Color.parseColor("#B0A9A0"),
                accent = Color.parseColor("#D6C7B2"),
                pieFill = Color.parseColor("#222429"),
                pieStroke = Color.parseColor("#B9AA97"),
                glassAlpha = 45, dotted = false, sharp = false, cornerRadiusDp = 12f
            ),
            ThemePalette(
                DOT, "Dot",
                background = Color.parseColor("#E7D9C6"),
                surface = Color.parseColor("#F3E8D8"),
                border = Color.parseColor("#5D4033"),
                text = Color.parseColor("#4B3227"),
                muted = Color.parseColor("#6B5444"),
                accent = Color.parseColor("#7B4F35"),
                pieFill = Color.parseColor("#EFE0CD"),
                pieStroke = Color.parseColor("#5D4033"),
                glassAlpha = 18, dotted = true, sharp = false, cornerRadiusDp = 10f
            ),
            ThemePalette(
                RETRO, "Retro",
                background = Color.parseColor("#DFC99F"),
                surface = Color.parseColor("#F1E2BF"),
                border = Color.parseColor("#3E3228"),
                text = Color.parseColor("#3E3228"),
                muted = Color.parseColor("#6B5444"),
                accent = Color.parseColor("#A6512E"),
                pieFill = Color.parseColor("#EAD6AE"),
                pieStroke = Color.parseColor("#3E3228"),
                glassAlpha = 10, dotted = false, sharp = true, cornerRadiusDp = 2f
            )
        )

        fun byId(id: String): ThemePalette = PRESETS.firstOrNull { it.id == id } ?: PRESETS.first()
    }
}
