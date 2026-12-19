package com.example.commonground.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The app's light/dark choice. "System" follows the phone's own setting. */
object ThemeStore {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"

    private const val PREFS = "app_theme"
    private const val KEY = "mode"

    /** Observed by the theme, so the whole app switches as soon as the choice changes. */
    var mode by mutableStateOf(SYSTEM)
        private set

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        mode = prefs(context).getString(KEY, SYSTEM)?.takeIf { it in listOf(SYSTEM, LIGHT, DARK) } ?: SYSTEM
        loaded = true
    }

    fun save(context: Context, value: String) {
        mode = value
        prefs(context).edit().putString(KEY, value).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
