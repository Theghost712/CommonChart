package com.example.commonground.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Starred messages, kept on this phone only. The text is stored here because chat messages are
 * encrypted on the server, so the starred list can be read without opening each chat.
 */
object StarredStore {

    data class Starred(
        val conversationId: Int,
        val messageId: Int,
        val conversationName: String,
        val text: String
    )

    private const val PREFS = "starred_messages"
    private const val KEY = "items"
    private val gson = Gson()

    fun all(context: Context): List<Starred> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return runCatching {
            gson.fromJson<List<Starred>>(raw, object : TypeToken<List<Starred>>() {}.type)
        }.getOrDefault(emptyList())
    }

    fun ids(context: Context): Set<Int> = all(context).map { it.messageId }.toSet()

    fun star(context: Context, item: Starred) {
        val updated = all(context).filter { it.messageId != item.messageId } + item
        save(context, updated)
    }

    fun unstar(context: Context, messageId: Int) {
        save(context, all(context).filter { it.messageId != messageId })
    }

    private fun save(context: Context, items: List<Starred>) {
        prefs(context).edit().putString(KEY, gson.toJson(items)).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
