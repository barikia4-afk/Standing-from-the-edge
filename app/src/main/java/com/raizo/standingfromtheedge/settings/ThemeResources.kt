package com.raizo.standingfromtheedge.settings

import com.raizo.standingfromtheedge.R

/** Maps a saved theme preset id to its XML style resource. */
object ThemeResources {
    fun forPreset(id: String): Int = when (id) {
        ThemePalette.EXPRESSIVE -> R.style.AppTheme_Expressive
        ThemePalette.GLASS -> R.style.AppTheme_Glass
        ThemePalette.NOIR -> R.style.AppTheme_Noir
        ThemePalette.DOT -> R.style.AppTheme_Dot
        ThemePalette.RETRO -> R.style.AppTheme_Retro
        else -> R.style.AppTheme
    }
}
