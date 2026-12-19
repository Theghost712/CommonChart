package com.example.commonground.calls

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.commonground.MainActivity
import com.example.commonground.alerts.ActiveChat
import com.example.commonground.alerts.MessageAlerts
import com.example.commonground.alerts.PendingOpen
import com.example.commonground.data.remote.model.GroupCallInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pop-up notifications for group voice calls. A notification shows when someone starts a call
 * in a group chat you're in, while the app is running. Tapping it opens the chat; Join starts
 * the call straight away. The notification is removed when the call ends or you join it.
 */
object GroupCallAlerts {
    private const val CHANNEL_ID = "group_calls"
    private const val NOTIFICATION_BASE_ID = 6_000

    /** A Join tap waiting for the signed-in screen to start the call. */
    private val _pendingJoin = MutableStateFlow<Int?>(null)
    val pendingJoin: StateFlow<Int?> = _pendingJoin.asStateFlow()

    const val EXTRA_JOIN_GROUP_CALL = "join_group_call"

    fun init(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.group_call_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = context.getString(R.string.group_call_channel_desc) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    /** Shows the "someone started a call" pop-up for [call]. */
    fun showIncoming(context: Context, call: GroupCallInfo) {
        if (!MessageAlerts.canNotify(context)) return
        val starter = call.startedBy?.let { it.displayName.ifBlank { it.username } } ?: t(R.string.group_call_someone)
        val chat = call.conversationTitle.ifBlank { t(R.string.group_chat_fallback) }

        val open = pendingIntent(context, call.conversationId, join = false)
        val join = pendingIntent(context, call.conversationId, join = true)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(t(R.string.group_call_incoming_title, starter))
            .setContentText(t(R.string.group_call_incoming_body, chat))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(R.mipmap.ic_launcher, t(R.string.group_call_join), join)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId(call.conversationId), notification)
        } catch (e: SecurityException) {
            // Notifications were switched off after the check above.
        }
    }

    /** Removes the pop-up for a chat's call (the call ended, or you joined it). */
    fun cancel(context: Context, conversationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId(conversationId))
    }

    /** A Join tap, to be acted on once the user is signed in. */
    fun requestJoin(conversationId: Int) {
        _pendingJoin.value = conversationId
    }

    fun takePendingJoin(): Int? {
        val id = _pendingJoin.value
        _pendingJoin.value = null
        return id
    }

    /** True when a call pop-up should be skipped because the user is looking at that chat. */
    fun isChatOpen(conversationId: Int): Boolean = ActiveChat.conversationId == conversationId

    private fun notificationId(conversationId: Int) = NOTIFICATION_BASE_ID + conversationId

    private fun pendingIntent(context: Context, conversationId: Int, join: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(PendingOpen.EXTRA_CONVERSATION_ID, conversationId)
            putExtra(EXTRA_JOIN_GROUP_CALL, join)
        }
        // Separate request codes keep "open" and "join" from sharing one PendingIntent.
        val requestCode = conversationId * 2 + if (join) 1 else 0
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
