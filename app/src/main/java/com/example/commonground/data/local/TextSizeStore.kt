package com.example.commonground.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The app's text size choice. It scales every font in the app, like WhatsApp's Accessibility text size. */
object TextSizeStore {
    const val SMALL = "small"
    const val DEFAULT = "default"
    const val LARGE = "large"
    const val LARGEST = "largest"

    private const val PREFS = "app_text_size"
    private const val KEY = "size"

    /** Observed by the app root, so the text rescales as soon as the choice changes. */
    var size by mutableStateOf(DEFAULT)
        private set

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        size = prefs(context).getString(KEY, DEFAULT)?.takeIf { it in options }?.let { it } ?: DEFAULT
        loaded = true
    }

    fun save(context: Context, value: String) {
        if (value !in options) return
        size = value
        prefs(context).edit().putString(KEY, value).apply()
    }

    /** Multiplier applied to the phone's own font scale. */
    fun scale(value: String = size): Float = when (value) {
        SMALL -> 0.9f
        LARGE -> 1.15f
        LARGEST -> 1.3f
        else -> 1.0f
    }

    private val options = listOf(SMALL, DEFAULT, LARGE, LARGEST)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
