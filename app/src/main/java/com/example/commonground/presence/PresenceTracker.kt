package com.example.commonground.presence

import android.util.Log
import com.example.commonground.core.network.ApiClient
import com.google.gson.JsonParser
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
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** One person's presence: "online" or "offline", and when they were last seen (ISO time, null while online). */
data class PersonPresence(val status: String, val lastSeen: String?)

/**
 * Keeps a live connection to /ws/presence/ while the user is signed in and tracks who is online.
 * People are keyed by username, which is also the name shown for a direct chat.
 */
object PresenceTracker {
    private const val TAG = "PresenceTracker"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socketJob: kotlinx.coroutines.Job? = null
    private var socket: WebSocket? = null

    private val _people = MutableStateFlow<Map<String, PersonPresence>>(emptyMap())
    val people: StateFlow<Map<String, PersonPresence>> get() = _people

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
        _people.value = emptyMap()
    }

    private suspend fun openSocket(): Int {
        val ticket = try {
            ApiClient.service.getWebSocketTicket().body()?.ticket
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not get socket ticket", e)
            null
        }
        if (ticket.isNullOrBlank()) return -1

        val request = Request.Builder()
            .url("${ApiClient.WS_BASE_URL}presence/?ticket=$ticket")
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
                    handle(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, null)
                    finish(code)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "Presence connection failed (HTTP ${response?.code})", t)
                    finish(response?.code ?: -1)
                }
            })
            continuation.invokeOnCancellation {
                ws.cancel()
                finished.set(true)
            }
        }
    }

    private fun handle(text: String) {
        val root = try {
            JsonParser.parseString(text).asJsonObject
        } catch (e: Exception) {
            return
        }
        fun lastSeenOf(obj: com.google.gson.JsonObject): String? =
            obj.get("last_seen")?.takeIf { !it.isJsonNull }?.asString

        when (root.get("type")?.asString) {
            "presence.snapshot" -> {
                val map = HashMap<String, PersonPresence>()
                root.getAsJsonArray("presences")?.forEach { element ->
                    val obj = element.asJsonObject
                    val name = obj.get("username")?.asString ?: return@forEach
                    map[name] = PersonPresence(obj.get("status")?.asString ?: "offline", lastSeenOf(obj))
                }
                _people.value = map
            }
            "presence.update" -> {
                val name = root.get("username")?.asString ?: return
                val info = PersonPresence(root.get("status")?.asString ?: "offline", lastSeenOf(root))
                _people.value = _people.value + (name to info)
            }
        }
    }
}
