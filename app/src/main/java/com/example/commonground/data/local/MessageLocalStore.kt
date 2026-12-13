package com.example.commonground.data.local

import android.content.Context
import android.util.Log
import com.example.commonground.data.remote.model.MessageItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Caches conversation messages locally on the device for fast loading and offline access.
 */
object MessageLocalStore {

    private const val PREFS_NAME = "cached_messages"
    private const val TAG = "MessageLocalStore"
    private val gson = Gson()

    fun loadMessages(context: Context, conversationId: Int): List<MessageItem> {
        val json = prefs(context).getString(key(conversationId), null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<MessageItem>>() {}.type
            gson.fromJson<List<MessageItem>>(json, type) ?: emptyList()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse cached messages for conversation $conversationId", e)
            emptyList()
        }
    }

    fun saveMessages(context: Context, conversationId: Int, messages: List<MessageItem>) {
        try {
            val json = gson.toJson(messages)
            prefs(context).edit().putString(key(conversationId), json).apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cache messages for conversation $conversationId", e)
        }
    }

    fun appendMessage(context: Context, conversationId: Int, newMessage: MessageItem) {
        val current = loadMessages(context, conversationId).toMutableList()
        current.removeAll { it.id == newMessage.id }
        current.add(newMessage)
        saveMessages(context, conversationId, current)
    }

    private fun key(conversationId: Int) = "messages_conv_$conversationId"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
