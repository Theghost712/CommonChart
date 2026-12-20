package com.example.commonground.data.local

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.example.commonground.e2ee.E2ee
import java.io.File

/**
 * Everything one account leaves on the phone, and how to remove it.
 *
 * Device settings (language, theme, text size) are kept: they belong to the phone, not the account.
 */
object LocalData {

    /** Settings files that hold one account's data. They are emptied, not deleted, so open handles stay valid. */
    private val ACCOUNT_PREFS = listOf("chat_mute", "starred_messages", "room_styles")

    /**
     * Removes the signed-in account's data from this phone: cached messages, opened files,
     * encryption keys, starred messages, chat mutes and chat styles, and any shown notifications.
     */
    fun wipeAccountData(context: Context) {
        val app = context.applicationContext
        MessageLocalStore.clearAll(app)
        ChatOutbox.clear()
        E2ee.wipeLocal()
        ACCOUNT_PREFS.forEach { name ->
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().apply()
        }
        deleteChildren(app.cacheDir)
        try {
            NotificationManagerCompat.from(app).cancelAll()
        } catch (e: SecurityException) {
            // Nothing is shown when notifications aren't allowed.
        }
    }

    /**
     * Opened (decrypted) voice notes and files are cached so they play quickly. Copies older than a
     * day are deleted; call at launch, off the main thread.
     */
    fun trimDecryptedCache(context: Context, maxAgeMs: Long = 24L * 60 * 60 * 1000) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        listOf("chat-media", "shared").forEach { name ->
            File(context.cacheDir, name).listFiles()?.forEach { file ->
                if (file.lastModified() < cutoff) file.deleteRecursively()
            }
        }
    }

    private fun deleteChildren(dir: File?) {
        dir?.listFiles()?.forEach { it.deleteRecursively() }
    }
}
