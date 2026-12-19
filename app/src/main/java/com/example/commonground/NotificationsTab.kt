package com.example.commonground

import com.example.commonground.ui.theme.*

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.NotificationItem
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow

private const val NOTIFICATIONS_TAG = "Notifications"
private val NotifPurple = Color(0xFF6554D9)
private val NotifMuted: Color @Composable get() = appMuted
private val NotifInk: Color @Composable get() = appInk
private val NotifUnreadTint: Color @Composable get() = if (appIsDark()) Color(0xFF2A2A44) else Color(0xFFF0EEFF)

/** The Updates tab: your status and recent updates. */
@Composable
fun UpdatesTab(
    statusAddRequest: Int = 0,
    statusTextRequest: Int = 0,
    statusPrivacyRequest: Int = 0,
    query: String = ""
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        StatusSection(
            addRequest = statusAddRequest,
            textRequest = statusTextRequest,
            privacyRequest = statusPrivacyRequest,
            query = query
        )
    }
}

/**
 * The Notifications screen (opened from the bell on Chats): your recent notifications, newest first.
 * Tapping a chat notification marks it read and opens that chat. Unread rows are marked with a dot.
 */
@Composable
fun NotificationsTab(
    onOpenConversation: (Int, String) -> Unit,
    query: String = ""
) {
    var items by remember { mutableStateOf<List<NotificationItem>>(emptyList()) }
    var page by remember { mutableStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    suspend fun load(target: Int, append: Boolean) {
        isLoading = true
        error = ""
        try {
            val response = ApiClient.service.getNotifications(target)
            if (response.isSuccessful) {
                val body = response.body()
                val fresh = body?.results ?: emptyList()
                items = if (append) items + fresh else fresh
                page = target
                hasMore = body?.next != null
            } else {
                error = t(R.string.notifications_load_failed, response.code())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(NOTIFICATIONS_TAG, "Could not load notifications", e)
            error = e.localizedMessage ?: t(R.string.server_unreachable)
        } finally {
            isLoading = false
        }
    }

    // Runs each time the tab is shown, so the list is fresh when you come back to it.
    LaunchedEffect(Unit) { load(1, append = false) }

    suspend fun markRead(item: NotificationItem) {
        if (item.isRead) return
        try {
            val response = ApiClient.service.markNotificationRead(item.id)
            if (response.isSuccessful) {
                items = items.map { if (it.id == item.id) it.copy(isRead = true) else it }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(NOTIFICATIONS_TAG, "Could not mark notification read", e)
        }
    }

    fun open(item: NotificationItem) {
        scope.launch {
            markRead(item)
            val conversationId = item.data?.get("conversation_id")
                ?.let { runCatching { it.asInt }.getOrNull() }
            if (conversationId != null) {
                onOpenConversation(conversationId, item.actorUsername ?: item.title)
            }
        }
    }

    fun delete(item: NotificationItem) {
        scope.launch {
            try {
                val response = ApiClient.service.deleteNotification(item.id)
                if (response.isSuccessful) {
                    items = items.filterNot { it.id == item.id }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(NOTIFICATIONS_TAG, "Could not delete notification", e)
            }
        }
    }

    fun markAll() {
        scope.launch {
            try {
                val response = ApiClient.service.markAllNotificationsRead()
                if (response.isSuccessful) {
                    items = items.map { it.copy(isRead = true) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(NOTIFICATIONS_TAG, "Could not mark all read", e)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            if (items.any { !it.isRead }) {
                TextButton(onClick = { markAll() }) { Text(t(R.string.notifications_mark_all), color = NotifPurple) }
            }
        }
        Spacer(Modifier.height(4.dp))

        val needle = query.trim()
        val shownItems = if (needle.isBlank()) items else items.filter {
            it.title.contains(needle, ignoreCase = true) || it.body.contains(needle, ignoreCase = true)
        }
        when {
            isLoading && items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error.isNotBlank() -> Text(text = error, color = MaterialTheme.colorScheme.error)
            shownItems.isEmpty() -> Text(text = t(R.string.notifications_empty), color = NotifMuted)
            else -> LazyColumn(modifier = Modifier.weight(1f)) {
                items(shownItems, key = { it.id }) { item ->
                    NotificationRow(
                        item = item,
                        onOpen = { open(item) },
                        onDelete = { delete(item) }
                    )
                }
                if (hasMore) {
                    item {
                        OutlinedButton(
                            onClick = { scope.launch { load(page + 1, append = true) } },
                            enabled = !isLoading,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(t(R.string.notifications_load_more)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(item: NotificationItem, onOpen: () -> Unit, onDelete: () -> Unit) {
    // Flat WhatsApp-style row: unread dot, title, preview and time, with a divider beneath.
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Box(modifier = Modifier.size(10.dp), contentAlignment = Alignment.Center) {
                if (!item.isRead) Box(Modifier.size(8.dp).clip(CircleShape).background(NotifPurple))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = NotifInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.body.isNotBlank()) {
                    Text(text = item.body, fontSize = 13.sp, color = NotifMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    text = listOfNotNull(item.actorUsername, item.createdAt.replace('T', ' ').take(16))
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    fontSize = 12.sp,
                    color = NotifMuted
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = t(R.string.notifications_delete), tint = NotifMuted)
            }
        }
        HorizontalDivider(color = appTint, modifier = Modifier.padding(start = 24.dp))
    }
}
