package com.example.commonground.alerts

import com.example.commonground.core.AppVisibility

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import com.example.commonground.data.local.NotificationPreviewStore
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.commonground.MainActivity
import com.example.commonground.R
import com.example.commonground.core.network.ApiClient
import com.google.gson.JsonParser
import com.example.commonground.data.remote.ApiService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.Request
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** Which chat is open on screen. A new message in that chat doesn't pop up, because it is read at once. */
object ActiveChat {
    @Volatile
    var conversationId: Int? = null
}

/** Bumped when a new message arrives, so the chat list reloads its unread counts and previews. */
object ChatUpdates {
    val version: StateFlow<Int> get() = _version
    private val _version = MutableStateFlow(0)

    internal fun bump() {
        _version.value = _version.value + 1
    }
}

/** A notification tap waiting for the sign-in screen to open that chat. */
object PendingOpen {
    const val EXTRA_CONVERSATION_ID = "open_conversation_id"

    /** The conversation to open, or null when nothing is waiting. */
    val conversationId: MutableStateFlow<Int?> = MutableStateFlow(null)
}

/**
 * Keeps a live connection to /ws/notifications/ while the user is signed in, and shows a phone
 * notification for each new chat message in a conversation that is not open on screen.
 *
 * This works while the app process is running (in the background or in front). It does not wake
 * a phone whose app has been fully closed: that needs a push service, which is not set up.
 */
object MessageAlerts {
    private const val TAG = "MessageAlerts"
    private const val CHANNEL_ID = "messages"
    private const val NOTIFICATION_BASE_ID = 4_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    private var socketJob: kotlinx.coroutines.Job? = null
    private var socket: WebSocket? = null
    private val api: ApiService get() = ApiClient.service

    fun init(context: Context) {
        appContext = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.message_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = context.getString(R.string.message_channel_desc) }
            manager.createNotificationChannel(channel)
        }
    }

    /** True when the app may show notifications (always true below Android 13). */
    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Opens the socket and keeps it open. Safe to call repeatedly. */
    fun connect() {
        if (socketJob != null) return
        socketJob = scope.launch {
            val backoff = com.example.commonground.core.network.Backoff()
            while (isActive) {
                val openedAt = System.currentTimeMillis()
                openSocket()
                if (!isActive) break
                delay(backoff.nextDelay(System.currentTimeMillis() - openedAt))
            }
        }
    }

    fun disconnect() {
        socketJob?.cancel()
        socketJob = null
        socket?.close(1000, null)
        socket = null
    }

    private suspend fun openSocket(): Int {
        val ticket = try {
            api.getWebSocketTicket().body()?.ticket
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not get socket ticket", e)
            null
        }
        if (ticket.isNullOrBlank()) return -1

        val request = Request.Builder()
            .url("${ApiClient.WS_BASE_URL}notifications/?ticket=$ticket")
            .header("Origin", ApiClient.ORIGIN)
            .build()

        return suspendCancellableCoroutine { continuation ->
            val finished = AtomicBoolean(false)
            fun finish(code: Int) {
                if (finished.compareAndSet(false, true)) continuation.resume(code)
            }
            val ws = ApiClient.httpClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    socket = webSocket
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    scope.launch { handle(text) }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, null)
                    finish(code)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "Notifications socket failed (HTTP ${response?.code})", t)
                    finish(response?.code ?: -1)
                }
            })
            continuation.invokeOnCancellation {
                ws.cancel()
                finished.set(true)
            }
        }.also { socket = null }
    }

    private fun handle(text: String) {
        val root = try {
            JsonParser.parseString(text).asJsonObject
        } catch (e: Exception) {
            return
        }
        if (root.get("type")?.asString != "notification.new") return
        val notification = root.get("notification")?.asJsonObject ?: return
        if (notification.get("notification_type")?.asString != "message") return

        val data = notification.get("data")?.takeIf { it.isJsonObject }?.asJsonObject
        val conversationId = data?.get("conversation_id")?.takeIf { !it.isJsonNull }?.asInt ?: return

        // The list shows the new message and its unread count, wherever the user is.
        ChatUpdates.bump()

        // A chat that is open on screen reads the message straight away, so it doesn't need a popup.
        // In the background (screen off, another app in front) it still notifies.
        if (ActiveChat.conversationId == conversationId && AppVisibility.isVisible) return

        val context = appContext ?: return
        if (!canNotify(context)) return
        // A muted chat still counts its unread messages, but doesn't pop up.
        if (com.example.commonground.data.local.MuteStore.isMuted(context, conversationId)) return
        val title = notification.get("title")?.asString ?: return
        val rawBody = notification.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        // When the preview is off, never hold the message text, not even in memory.
        val body = if (NotificationPreviewStore.showPreview(context)) rawBody else ""
        addLine(conversationId, Line(sender = title, text = body, fromMe = false))
        show(context, conversationId, title)
    }

    // A short history per chat, so the notification can stack recent messages like a conversation.
    private data class Line(val sender: String, val text: String, val fromMe: Boolean, val at: Long = System.currentTimeMillis())
    private val history = ConcurrentHashMap<Int, MutableList<Line>>()
    private val titles = ConcurrentHashMap<Int, String>()
    private const val MAX_LINES = 8

    private fun addLine(conversationId: Int, line: Line) {
        if (!line.fromMe) titles[conversationId] = line.sender
        val list = history.getOrPut(conversationId) { mutableListOf() }
        synchronized(list) {
            list.add(line)
            while (list.size > MAX_LINES) list.removeAt(0)
        }
    }

    /** The reply the user just sent from the notification, shown in its thread. */
    fun noteOwnReply(conversationId: Int, text: String) {
        val you = appContext?.getString(R.string.notif_you) ?: "You"
        addLine(conversationId, Line(sender = you, text = text, fromMe = true))
    }

    fun clearConversation(context: Context, conversationId: Int) {
        history.remove(conversationId)
    }

    /** Redraws the notification after a reply, so it shows the sent message. */
    fun refreshAfterReply(context: Context, conversationId: Int) {
        if (!canNotify(context)) return
        val title = titles[conversationId] ?: return
        show(context, conversationId, title)
    }

    fun notificationId(conversationId: Int): Int = NOTIFICATION_BASE_ID + conversationId

    private fun show(context: Context, conversationId: Int, title: String) {
        val lines = history[conversationId]?.let { synchronized(it) { it.toList() } }.orEmpty()
        if (lines.isEmpty()) return

        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(PendingOpen.EXTRA_CONVERSATION_ID, conversationId)
        }
        val pending = PendingIntent.getActivity(
            context,
            conversationId,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Preview off: no sender, no text — just that something arrived. Tap to open.
        if (!NotificationPreviewStore.showPreview(context)) {
            val hidden = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(context.getString(R.string.notif_hidden_body))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(notificationId(conversationId), hidden)
            } catch (e: SecurityException) {
                Log.w(TAG, "Notifications are not allowed on this phone", e)
            }
            return
        }

        val you = Person.Builder().setName(context.getString(R.string.notif_you)).build()
        val style = NotificationCompat.MessagingStyle(you).setConversationTitle(title)
        // A one-to-one chat shows just the messages; a group keeps each sender's name.
        val others = lines.filter { !it.fromMe }.map { it.sender }.distinct()
        style.isGroupConversation = others.size > 1
        for (line in lines) {
            val person = if (line.fromMe) null else Person.Builder().setName(line.sender).build()
            style.addMessage(line.text, line.at, person)
        }

        val replyIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_REPLY
            putExtra(NotificationReplyReceiver.EXTRA_CONVERSATION_ID, conversationId)
        }
        val replyPending = PendingIntent.getBroadcast(
            context,
            conversationId,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val remoteInput = RemoteInput.Builder(NotificationReplyReceiver.KEY_REPLY)
            .setLabel(context.getString(R.string.notif_reply_hint))
            .build()
        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_notify,
            context.getString(R.string.notif_reply_label),
            replyPending
        ).addRemoteInput(remoteInput).setAllowGeneratedReplies(true).build()

        val readIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
            action = NotificationReplyReceiver.ACTION_MARK_READ
            putExtra(NotificationReplyReceiver.EXTRA_CONVERSATION_ID, conversationId)
        }
        val readPending = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_BASE_ID + conversationId,
            readIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val readAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_notify,
            context.getString(R.string.notif_mark_read),
            readPending
        ).build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .addAction(replyAction)
            .addAction(readAction)
            // One notification per conversation: new messages stack into the same thread.
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId(conversationId), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications are not allowed on this phone", e)
        }
    }

    /** Called when a notification opens the app: stores the chat to open. */
    fun requestOpen(conversationId: Int) {
        PendingOpen.conversationId.value = conversationId
    }
}
