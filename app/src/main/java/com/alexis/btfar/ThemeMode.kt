package com.alexis.btfar

import android.app.UiModeManager
import android.content.Context

enum class ThemeMode(val label: String, private val nightMode: Int) {
    AUTO("Auto", UiModeManager.MODE_NIGHT_AUTO),
    LIGHT("Clair", UiModeManager.MODE_NIGHT_NO),
    DARK("Sombre", UiModeManager.MODE_NIGHT_YES);

    /** Android remembers it for the app, starting window included; AUTO follows the phone. */
    fun apply(context: Context) = context.getSystemService(UiModeManager::class.java).setApplicationNightMode(nightMode)
}
