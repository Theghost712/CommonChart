package com.example.commonground.data.local

import android.content.Context
import android.util.Log
import com.example.commonground.data.auth.SecureBox
import com.example.commonground.data.remote.model.MessageItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.File

/**
 * Keeps each chat's messages on the phone, so a chat opens instantly and works offline.
 *
 * - Messages are stored the way the server sent them: encrypted messages stay encrypted
 *   (their opened text is never written to disk) and are opened again when shown.
 * - Each chat is one file in the app's no-backup folder, sealed with a Keystore key.
 * - The server only returns a chat's latest [SERVER_WINDOW] messages, so older ones are kept
 *   here (up to [MAX_STORED]) and merged in with [mergeWithServer].
 *
 * All reads and writes run one at a time, in the order they were asked for, off the main thread.
 */
object MessageLocalStore {

    private const val TAG = "MessageLocalStore"
    private const val DIR = "messages"
    private const val OLD_PREFS = "cached_messages"

    /** How many messages the server's history call returns (the newest ones). */
    const val SERVER_WINDOW = 100

    /** Most messages kept per chat on this phone. */
    const val MAX_STORED = 5_000

    private val box = SecureBox("cg_messages_v1")
    private val gson = Gson()
    private val listType = object : TypeToken<List<MessageItem>>() {}.type
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (job in queue) {
                try {
                    job()
                } catch (e: Exception) {
                    Log.e(TAG, "Message store task failed", e)
                }
            }
        }
    }

    @Volatile
    private var oldStoreRemoved = false

    private fun enqueue(job: suspend () -> Unit) {
        queue.trySend(job)
    }

    /** The stored messages of one chat, oldest first. Empty when there are none or the file can't be opened. */
    suspend fun loadMessages(context: Context, conversationId: Int): List<MessageItem> {
        val result = CompletableDeferred<List<MessageItem>>()
        val app = context.applicationContext
        enqueue { result.complete(runCatching { read(app, conversationId) }.getOrDefault(emptyList())) }
        return result.await()
    }

    /** Replaces one chat's stored messages. Runs in the background. */
    fun saveMessages(context: Context, conversationId: Int, messages: List<MessageItem>) {
        val app = context.applicationContext
        val copy = messages.map { it.forStorage() }
        enqueue { write(app, conversationId, copy) }
    }

    /** Adds or replaces one message in a chat. Runs in the background. */
    fun appendMessage(context: Context, conversationId: Int, newMessage: MessageItem) {
        val app = context.applicationContext
        val stored = newMessage.forStorage()
        enqueue {
            val current = read(app, conversationId).toMutableList()
            current.removeAll { it.id == stored.id }
            current.add(stored)
            write(app, conversationId, current)
        }
    }

    /** Deletes one chat's stored messages. */
    fun delete(context: Context, conversationId: Int) {
        val app = context.applicationContext
        enqueue { file(app, conversationId).delete() }
    }

    /** Deletes every stored message (sign-out, or a different account signing in). */
    fun clearAll(context: Context) {
        val app = context.applicationContext
        enqueue {
            File(app.noBackupFilesDir, DIR).deleteRecursively()
            app.deleteSharedPreferences(OLD_PREFS)
        }
    }

    /**
     * Combines what this phone has with the server's latest messages. When the server sent a full
     * window, anything older than its oldest message comes from the phone; otherwise the server's
     * list is the whole chat.
     */
    fun mergeWithServer(local: List<MessageItem>, server: List<MessageItem>): List<MessageItem> {
        if (server.size < SERVER_WINDOW) return server
        val oldestOnServer = server.minOf { it.id }
        val older = local.filter { it.id < oldestOnServer && !it.isDeleted }
        return (older + server).takeLast(MAX_STORED)
    }

    /** What is written to disk: the server's form. Opened text of encrypted messages is dropped. */
    private fun MessageItem.forStorage(): MessageItem =
        if (encrypted) copy(body = "", preview = null) else this

    private fun file(context: Context, conversationId: Int): File =
        File(File(context.noBackupFilesDir, DIR), "conv_$conversationId.bin")

    private fun read(context: Context, conversationId: Int): List<MessageItem> {
        // The old store kept opened messages in plain settings; it is removed on first use.
        if (!oldStoreRemoved) {
            context.deleteSharedPreferences(OLD_PREFS)
            oldStoreRemoved = true
        }
        val target = file(context, conversationId)
        if (!target.exists()) return emptyList()
        val plain = box.openBytes(target.readBytes())
        if (plain == null) {
            target.delete()
            return emptyList()
        }
        return try {
            gson.fromJson<List<MessageItem>>(plain.toString(Charsets.UTF_8), listType) ?: emptyList()
        } catch (e: Exception) {
            Log.w(TAG, "Stored messages for chat $conversationId could not be read", e)
            target.delete()
            emptyList()
        }
    }

    private fun write(context: Context, conversationId: Int, messages: List<MessageItem>) {
        val target = file(context, conversationId)
        target.parentFile?.mkdirs()
        val sealed = box.sealBytes(gson.toJson(messages.takeLast(MAX_STORED)).toByteArray(Charsets.UTF_8))
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeBytes(sealed)
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }
}
