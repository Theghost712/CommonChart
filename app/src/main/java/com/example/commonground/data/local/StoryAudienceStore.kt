package com.example.commonground.data.local

import android.content.Context

/**
 * The audience a status was last posted to, kept on this phone so the next one starts there.
 * Only the audiences that need no extra choice are kept: "only" and "except" need people picked.
 */
object StoryAudienceStore {
    private const val PREFS = "story_prefs"
    private const val KEY = "default_audience"
    private val allowed = setOf("followers", "close_friends")

    fun load(context: Context): String {
        val saved = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        return if (saved in allowed) saved!! else "followers"
    }

    fun save(context: Context, audience: String) {
        if (audience !in allowed) return
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, audience).apply()
    }
}
