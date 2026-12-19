package com.example.commonground.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.local.ChatOutbox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles the Reply and Mark-as-read buttons on a message notification, so the user can answer
 * or clear a chat without opening the app. Reply goes through the same outbox (and the same
 * end-to-end encryption) as the chat screen.
 */
class NotificationReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val conversationId = intent.getIntExtra(EXTRA_CONVERSATION_ID, -1)
        if (conversationId <= 0) return
        val app = context.applicationContext

        when (intent.action) {
            ACTION_REPLY -> {
                val reply = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(KEY_REPLY)?.toString()?.trim().orEmpty()
                if (reply.isNotEmpty()) {
                    ChatOutbox.send(app, conversationId, reply, null)
                    MessageAlerts.noteOwnReply(conversationId, reply)
                    scope.launch { markRead(conversationId) }
                }
                // Keep the notification, now showing the sent reply, until the chat is opened.
                MessageAlerts.refreshAfterReply(app, conversationId)
            }
            ACTION_MARK_READ -> {
                scope.launch { markRead(conversationId) }
                MessageAlerts.clearConversation(app, conversationId)
                NotificationManagerCompat.from(app)
                    .cancel(MessageAlerts.notificationId(conversationId))
            }
        }
    }

    private suspend fun markRead(conversationId: Int) {
        try {
            ApiClient.service.markConversationRead(conversationId)
            ChatUpdates.bump()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The chat still reads itself when it is next opened.
        }
    }

    companion object {
        const val ACTION_REPLY = "com.example.commonground.action.NOTIF_REPLY"
        const val ACTION_MARK_READ = "com.example.commonground.action.NOTIF_MARK_READ"
        const val EXTRA_CONVERSATION_ID = "conversation_id"
        const val KEY_REPLY = "key_notif_reply"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
