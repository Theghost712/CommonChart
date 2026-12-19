package com.example.commonground.data.local

import android.content.Context

/**
 * Whether message notifications show the sender and text, or hide them behind a plain
 * "New message". Kept on this phone only. Default: show.
 */
object NotificationPreviewStore {
    private const val PREFS = "notif_prefs"
    private const val KEY = "show_preview"

    fun showPreview(context: Context): Boolean =
        prefs(context).getBoolean(KEY, true)

    fun setShowPreview(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY, show).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
