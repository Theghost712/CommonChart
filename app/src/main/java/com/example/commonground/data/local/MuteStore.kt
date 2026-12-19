package com.example.commonground.data.local

import android.content.Context

/** Chats whose notifications are muted on this phone. Muted chats still count their unread messages. */
object MuteStore {
    private const val PREFS = "chat_mute"
    private const val KEY = "conversation_ids"

    fun isMuted(context: Context, conversationId: Int): Boolean =
        ids(context).contains(conversationId.toString())

    /** Flips the mute for one chat and returns the new state (true = muted). */
    fun toggle(context: Context, conversationId: Int): Boolean {
        val set = ids(context).toMutableSet()
        val key = conversationId.toString()
        val muted = if (set.contains(key)) {
            set.remove(key)
            false
        } else {
            set.add(key)
            true
        }
        prefs(context).edit().putStringSet(KEY, set).apply()
        return muted
    }

    private fun ids(context: Context): Set<String> =
        prefs(context).getStringSet(KEY, emptySet()).orEmpty()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
