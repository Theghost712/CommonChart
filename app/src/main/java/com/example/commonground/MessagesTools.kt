package com.example.commonground

import com.example.commonground.ui.theme.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.local.StarredStore
import com.example.commonground.data.remote.model.ChatUser
import com.example.commonground.data.remote.model.CreateGroupRequest
import com.example.commonground.data.remote.model.EventItem
import com.example.commonground.data.remote.model.LinkedDevice
import com.example.commonground.data.remote.model.SendMessageRequest
import com.example.commonground.data.remote.model.StartDirectRequest
import com.example.commonground.e2ee.E2ee
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ToolPurple = Color(0xFF6554D9)
private val ToolDark: Color @Composable get() = appInk
private val ToolMuted: Color @Composable get() = appMuted
private val ToolCard: Color @Composable get() = appTint

/** Items in the ⋮ menu at the top right of Messages, in display order. */
enum class MessagesMenuAction { NEW_GROUP, JOIN_GROUP, SCAN_QR, BROADCAST, LINKED_DEVICES, STARRED, READ_ALL, EVENTS, SETTINGS }

/** Full-screen tools opened from the ⋮ menu. */
enum class MessagesTool { NEW_GROUP, BROADCAST, LINKED_DEVICES, STARRED, EVENTS }

private fun menuLabel(action: MessagesMenuAction): String = when (action) {
    MessagesMenuAction.NEW_GROUP -> t(R.string.menu_new_group)
    MessagesMenuAction.JOIN_GROUP -> t(R.string.menu_join_group)
    MessagesMenuAction.SCAN_QR -> t(R.string.menu_scan_qr)
    MessagesMenuAction.BROADCAST -> t(R.string.menu_broadcast)
    MessagesMenuAction.LINKED_DEVICES -> t(R.string.menu_linked_devices)
    MessagesMenuAction.STARRED -> t(R.string.menu_starred)
    MessagesMenuAction.READ_ALL -> t(R.string.menu_read_all)
    MessagesMenuAction.EVENTS -> t(R.string.menu_events)
    MessagesMenuAction.SETTINGS -> t(R.string.menu_settings)
}

/** The ⋮ button and its dropdown, shown at the top right of the Messages header. */
@Composable
fun MessagesOverflowMenu(onSelect: (MessagesMenuAction) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text("⋮", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = ToolPurple)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MessagesMenuAction.values().forEach { action ->
                DropdownMenuItem(
                    text = { Text(menuLabel(action)) },
                    onClick = {
                        expanded = false
                        onSelect(action)
                    }
                )
            }
        }
    }
}

/** Shared frame for the tool screens: a back button, a title, then the content. */
@Composable
private fun ToolFrame(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = ToolCard) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(t(R.string.tool_back), color = ToolPurple) }
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ToolDark)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

/** Search people by name or username, then tick the ones to include. */
@Composable
private fun ColumnScope.MemberPicker(selected: Map<Int, ChatUser>, onToggle: (ChatUser) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ChatUser>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        searching = true
        try {
            results = ApiClient.service.searchChatUsers(q).body()?.results.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            results = emptyList()
        } finally {
            searching = false
        }
    }

    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(t(R.string.find_people_placeholder)) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp)
    )
    Spacer(Modifier.height(8.dp))
    Text(
        t(R.string.selected_count, selected.size),
        color = ToolMuted,
        fontSize = 12.sp
    )
    Spacer(Modifier.height(6.dp))
    if (searching) {
        CircularProgressIndicator(color = ToolPurple, modifier = Modifier.size(24.dp))
    }
    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(results, key = { it.id }) { user ->
            val name = user.displayName.ifBlank { user.username }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(appSurface, RoundedCornerShape(14.dp))
                    .clickable { onToggle(user) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = selected.containsKey(user.id), onCheckedChange = { onToggle(user) })
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.Bold, color = ToolDark)
                    Text("@${user.username}", color = ToolMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun NewGroupScreen(onBack: () -> Unit, onCreated: (Int, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    val selected = remember { mutableStateMapOf<Int, ChatUser>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    ToolFrame(t(R.string.tool_new_group), onBack) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; error = "" },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(t(R.string.group_name)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(10.dp))
        MemberPicker(selected = selected, onToggle = { user ->
            if (selected.containsKey(user.id)) selected.remove(user.id) else selected[user.id] = user
        })
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                scope.launch {
                    busy = true
                    error = ""
                    try {
                        val title = name.trim()
                        val response = ApiClient.service.createGroup(
                            CreateGroupRequest(title = title, memberIds = selected.keys.toList())
                        )
                        val group = response.body()
                        if (response.isSuccessful && group != null) {
                            onCreated(group.id, title)
                        } else {
                            error = t(R.string.group_create_failed, response.code().toString())
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = t(R.string.group_create_failed, e.localizedMessage ?: t(R.string.try_again))
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && name.isNotBlank() && selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ToolPurple)
        ) {
            Text(t(R.string.create_group))
        }
    }
}

/** Sends one encrypted message to one person. Returns false if the chat could not be set up or sent. */
private suspend fun sendBroadcastTo(userId: Int, text: String): Boolean = try {
    val conversation = ApiClient.service.startDirectConversation(StartDirectRequest(userId)).body()
        ?: return false
    val epoch = E2ee.prepareChat(conversation.id) ?: return false
    val ciphertext = E2ee.sealText(conversation.id, epoch, text)
    ApiClient.service.sendMessage(
        conversation.id,
        SendMessageRequest(body = "", encrypted = true, ciphertext = ciphertext, keyEpoch = epoch)
    ).isSuccessful
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    false
}

@Composable
fun BroadcastScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    val selected = remember { mutableStateMapOf<Int, ChatUser>() }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }

    ToolFrame(t(R.string.tool_broadcast), onBack) {
        Text(t(R.string.broadcast_explain), color = ToolMuted, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; result = "" },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(t(R.string.broadcast_hint)) },
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(10.dp))
        MemberPicker(selected = selected, onToggle = { user ->
            if (selected.containsKey(user.id)) selected.remove(user.id) else selected[user.id] = user
        })
        if (result.isNotBlank()) {
            Text(result, color = ToolPurple, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                scope.launch {
                    busy = true
                    result = ""
                    val message = text.trim()
                    val recipients = selected.values.toList()
                    var sent = 0
                    for (user in recipients) {
                        if (sendBroadcastTo(user.id, message)) sent++
                    }
                    result = t(R.string.broadcast_result, sent, recipients.size)
                    busy = false
                }
            },
            enabled = !busy && text.isNotBlank() && selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ToolPurple)
        ) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
            } else {
                Text(t(R.string.broadcast_send))
            }
        }
    }
}

@Composable
fun LinkedDevicesScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<LinkedDevice>?>(null) }
    var error by remember { mutableStateOf("") }
    var toUnlink by remember { mutableStateOf<LinkedDevice?>(null) }
    val thisDevice = E2ee.deviceId()

    fun load() {
        scope.launch {
            error = ""
            try {
                val response = ApiClient.service.getMyDevices()
                if (response.isSuccessful) {
                    devices = response.body().orEmpty()
                } else {
                    error = t(R.string.linked_devices_failed, response.code().toString())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = t(R.string.linked_devices_failed, e.localizedMessage ?: t(R.string.try_again))
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    ToolFrame(t(R.string.tool_linked_devices), onBack) {
        Text(t(R.string.linked_devices_explain), color = ToolMuted, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
        val list = devices
        when {
            list == null && error.isBlank() -> CircularProgressIndicator(color = ToolPurple)
            list != null && list.isEmpty() -> Text(t(R.string.devices_empty), color = ToolMuted)
            list != null -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { device ->
                    val isThis = device.deviceId == thisDevice
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appSurface, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (isThis) t(R.string.this_device) else t(R.string.linked_device),
                                fontWeight = FontWeight.Bold,
                                color = ToolDark
                            )
                            Text(t(R.string.device_id_label, device.deviceId.take(8)), color = ToolMuted, fontSize = 12.sp)
                        }
                        if (!isThis) {
                            OutlinedButton(onClick = { toUnlink = device }) {
                                Text(t(R.string.unlink))
                            }
                        }
                    }
                }
            }
        }
    }

    toUnlink?.let { device ->
        AlertDialog(
            onDismissRequest = { toUnlink = null },
            text = { Text(t(R.string.unlink_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    toUnlink = null
                    scope.launch {
                        try {
                            val response = ApiClient.service.unlinkDevice(device.deviceId)
                            if (response.isSuccessful) load()
                            else error = t(R.string.unlink_failed, response.code().toString())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = t(R.string.unlink_failed, e.localizedMessage ?: t(R.string.try_again))
                        }
                    }
                }) { Text(t(R.string.unlink), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { toUnlink = null }) { Text(t(R.string.cancel)) }
            }
        )
    }
}

@Composable
fun StarredScreen(onBack: () -> Unit, onOpen: (Int, String) -> Unit) {
    val context = LocalContext.current
    val starred = remember { mutableStateListOf<StarredStore.Starred>().apply { addAll(StarredStore.all(context)) } }

    ToolFrame(t(R.string.tool_starred), onBack) {
        if (starred.isEmpty()) {
            Text(t(R.string.starred_empty), color = ToolMuted)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(starred.toList(), key = { it.messageId }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appSurface, RoundedCornerShape(14.dp))
                            .clickable { onOpen(item.conversationId, item.conversationName) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.conversationName, fontWeight = FontWeight.Bold, color = ToolDark)
                            Text(item.text, color = ToolMuted, fontSize = 13.sp, maxLines = 2)
                        }
                        TextButton(onClick = {
                            StarredStore.unstar(context, item.messageId)
                            starred.remove(item)
                        }) { Text(t(R.string.unstar), color = ToolPurple) }
                    }
                }
            }
        }
    }
}

@Composable
fun EventsScreen(onBack: () -> Unit) {
    var events by remember { mutableStateOf<List<EventItem>?>(null) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        try {
            val response = ApiClient.service.getEvents(status = "scheduled", ordering = "starts_at")
            if (response.isSuccessful) {
                events = response.body()?.results.orEmpty()
            } else {
                error = t(R.string.events_load_failed, response.code().toString())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = t(R.string.events_load_failed, e.localizedMessage ?: t(R.string.try_again))
        }
    }

    ToolFrame(t(R.string.tool_events), onBack) {
        val list = events
        when {
            error.isNotBlank() -> Text(error, color = MaterialTheme.colorScheme.error)
            list == null -> CircularProgressIndicator(color = ToolPurple)
            list.isEmpty() -> Text(t(R.string.events_empty), color = ToolMuted)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { event ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(appSurface, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text(event.title, fontWeight = FontWeight.Bold, color = ToolDark)
                        Text(
                            event.startsAt.replace('T', ' ').take(16),
                            color = ToolPurple,
                            fontSize = 13.sp
                        )
                        if (event.location.isNotBlank()) {
                            Text(event.location, color = ToolMuted, fontSize = 13.sp)
                        }
                        if (event.communityName.isNotBlank()) {
                            Text(event.communityName, color = ToolMuted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
