package com.example.commonground.data.local

import android.content.Context

/**
 * Data saver: when on, photos don't download by themselves on mobile data — the user taps to
 * load each one. On Wi-Fi they always load. Kept on this phone only. Default: off.
 */
object DataSaverStore {
    private const val PREFS = "media_prefs"
    private const val KEY = "data_saver"

    fun enabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY, false)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY, on).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
