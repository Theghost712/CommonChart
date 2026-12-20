package com.example.commonground

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import com.example.commonground.data.auth.SessionManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.commonground.alerts.PendingOpen
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.AddMembersRequest
import com.example.commonground.data.remote.model.ChatUser
import com.example.commonground.data.remote.model.ConversationMember
import com.example.commonground.data.remote.model.MessageItem
import com.example.commonground.data.remote.model.MuteRequest
import com.example.commonground.data.remote.model.ReportRequest
import com.example.commonground.i18n.Strings.t
import com.google.gson.JsonParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Which group panel is open. Null when none is. */
enum class GroupPanel { INFO, ADD_MEMBERS, INVITE, MEDIA, SEARCH, MUTE, REPORT }

/** A mute time for the phone, e.g. "17:59" today or "18 Dec, 17:59" on another day. */
internal fun formatChatTime(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return try {
        val local = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
        val pattern = if (local.toLocalDate() == LocalDate.now()) "HH:mm" else "d MMM, HH:mm"
        local.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    } catch (e: Exception) {
        ""
    }
}

/** The reason the server gave for a failed request, or [fallback] when it gave none. */
internal fun serverReason(errorBody: okhttp3.ResponseBody?, fallback: String): String {
    val text = try { errorBody?.string() } catch (e: Exception) { null } ?: return fallback
    return try {
        val first = JsonParser.parseString(text).asJsonObject.entrySet().firstOrNull()?.value ?: return fallback
        when {
            first.isJsonPrimitive -> first.asString
            first.isJsonArray && first.asJsonArray.size() > 0 -> first.asJsonArray[0].asString
            else -> fallback
        }
    } catch (e: Exception) {
        fallback
    }
}

private fun memberName(member: ConversationMember): String =
    member.user?.let { it.displayName.ifBlank { it.username } } ?: ""

/** The group's ⋮ "Group info" sheet: the entry point for members, invites, media, search, mute, theme and report. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInfoSheet(
    title: String,
    members: List<ConversationMember>,
    canManage: Boolean,
    mutedUntil: String?,
    onOpen: (GroupPanel) -> Unit,
    onTheme: () -> Unit,
    onDismiss: () -> Unit,
    onRemove: ((ConversationMember) -> Unit)? = null
) {
    var confirmRemove by remember { mutableStateOf<ConversationMember?>(null) }
    confirmRemove?.let { member ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text(t(R.string.remove_member_title, memberName(member))) },
            text = { Text(t(R.string.remove_member_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    onRemove?.invoke(member)
                }) { Text(t(R.string.remove_member)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text(t(R.string.cancel)) } }
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            item {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(
                    t(R.string.members_count, members.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
            }
            if (canManage) {
                item { InfoRow(t(R.string.add_members)) { onOpen(GroupPanel.ADD_MEMBERS) } }
            }
            item { InfoRow(t(R.string.invite_link)) { onOpen(GroupPanel.INVITE) } }
            item { InfoRow(t(R.string.group_media)) { onOpen(GroupPanel.MEDIA) } }
            item { InfoRow(t(R.string.search_in_chat)) { onOpen(GroupPanel.SEARCH) } }
            item {
                val subtitle = if (mutedUntil != null) t(R.string.muted_until, formatChatTime(mutedUntil)) else null
                InfoRow(t(R.string.mute_notifications), subtitle) { onOpen(GroupPanel.MUTE) }
            }
            item { InfoRow(t(R.string.chat_theme)) { onTheme() } }
            item {
                Spacer(Modifier.height(12.dp))
                Text(t(R.string.group_members), style = MaterialTheme.typography.titleSmall)
            }
            items(members) { member ->
                val role = member.role?.takeIf { it != "member" }?.let { " (${it})" } ?: ""
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        memberName(member) + role,
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp)
                    )
                    // Owners and admins can remove members (never the owner, never themselves).
                    val removable = canManage && onRemove != null && member.role != "owner" &&
                        member.user?.id != null && member.user.id != SessionManager.currentUserId
                    if (removable) {
                        TextButton(onClick = { confirmRemove = member }) { Text(t(R.string.remove_member)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, subtitle: String? = null, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shows the invite link with copy, share and (for owners and admins) a new link that replaces the old one. */
@Composable
fun InviteLinkDialog(conversationId: Int, canManage: Boolean, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = LocalClipboardManager.current
    var url by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(conversationId) {
        val response = ApiClient.service.getInviteLink(conversationId)
        url = response.body()?.url
        failed = !response.isSuccessful
        loaded = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.invite_link)) },
        text = {
            Column {
                when {
                    failed -> Text(t(R.string.group_action_failed))
                    !loaded -> Text("…")
                    url == null -> Text(if (canManage) t(R.string.new_invite_link) else t(R.string.group_action_failed))
                    else -> {
                        // Scan with another phone's camera to open the same invite.
                        QrCodeImage(text = url!!, side = 200.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
                        Spacer(Modifier.height(8.dp))
                        Text(url!!, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            t(R.string.invite_link_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(t(R.string.close)) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val current = url
                if (current != null) {
                    TextButton(onClick = { clipboard.setText(AnnotatedString(current)) }) { Text(t(R.string.copy_text)) }
                    TextButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, current) }
                        context.startActivity(Intent.createChooser(send, t(R.string.share_invite)))
                    }) { Text(t(R.string.share_invite)) }
                }
                if (canManage) {
                    TextButton(onClick = {
                        scope.launch {
                            val response = ApiClient.service.createInviteLink(conversationId)
                            url = response.body()?.url
                            failed = !response.isSuccessful
                            loaded = true
                        }
                    }) { Text(t(R.string.new_invite_link)) }
                }
            }
        }
    )
}

/** Search people and add the chosen ones to the group. */
@Composable
fun AddMembersDialog(conversationId: Int, existingUserIds: Set<Int>, onAdded: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ChatUser>>(emptyList()) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var failure by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        if (query.trim().length < 2) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        val response = ApiClient.service.searchChatUsers(query.trim())
        results = response.body()?.results?.filter { it.id !in existingUserIds } ?: emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.add_members)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(t(R.string.search_conversations)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(t(R.string.choose_people), style = MaterialTheme.typography.bodySmall)
                LazyColumn(modifier = Modifier.height(260.dp)) {
                    items(results) { user ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                selected = if (user.id in selected) selected - user.id else selected + user.id
                            }
                        ) {
                            Checkbox(checked = user.id in selected, onCheckedChange = null)
                            Text(user.displayName.ifBlank { user.username })
                        }
                    }
                }
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = {
                    scope.launch {
                        val response = ApiClient.service.addGroupMembers(conversationId, AddMembersRequest(selected.toList()))
                        if (response.isSuccessful) {
                            onAdded()
                        } else {
                            failure = serverReason(response.errorBody(), t(R.string.group_action_failed))
                        }
                    }
                }
            ) { Text(t(R.string.add_count, selected.size)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) } }
    )
}

/** Mute this chat's notifications for a chosen time. [onChanged] gets the new mute time (null = on). */
@Composable
fun MuteDialog(conversationId: Int, onChanged: (String?) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var failure by remember { mutableStateOf<String?>(null) }
    val options = listOf(
        "1h" to R.string.mute_1h,
        "8h" to R.string.mute_8h,
        "1w" to R.string.mute_1w,
        "forever" to R.string.mute_forever,
        "off" to R.string.mute_off,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.mute_notifications)) },
        text = {
            Column {
                options.forEach { (duration, label) ->
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                val response = ApiClient.service.setChatMute(conversationId, MuteRequest(duration))
                                if (response.isSuccessful) {
                                    onChanged(response.body()?.mutedUntil)
                                    onDismiss()
                                } else {
                                    failure = serverReason(response.errorBody(), t(R.string.group_action_failed))
                                }
                            }
                        }
                    ) { Text(t(label)) }
                }
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.close)) } }
    )
}

/** Report the group to the platform. The owner is the person it is reported against; the report is anonymous. */
@Composable
fun ReportGroupDialog(conversationId: Int, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var failure by remember { mutableStateOf<String?>(null) }
    val reasons = listOf(
        "spam" to R.string.reason_spam,
        "harassment" to R.string.reason_harassment,
        "scam" to R.string.reason_scam,
        "other" to R.string.reason_other,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.report_title)) },
        text = {
            Column {
                reasons.forEach { (reason, label) ->
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                val response = ApiClient.service.reportTarget(
                                    ReportRequest(targetType = "conversation", targetId = conversationId, reason = reason)
                                )
                                if (response.isSuccessful) {
                                    Toast.makeText(context, t(R.string.report_sent), Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                } else {
                                    failure = serverReason(response.errorBody(), t(R.string.group_action_failed))
                                }
                            }
                        }
                    ) { Text(t(label)) }
                }
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) } }
    )
}

/** Search the messages loaded on this phone. The server can't search end-to-end encrypted text. */
@Composable
fun ChatSearchDialog(messages: List<MessageItem>, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val matches = remember(query, messages) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else messages.filter { it.kind == "text" && !it.isDeleted && it.body.contains(q, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.search_in_chat)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(t(R.string.chat_search_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (query.isNotBlank() && matches.isEmpty()) Text(t(R.string.search_no_results))
                LazyColumn(modifier = Modifier.height(280.dp)) {
                    items(matches) { message ->
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(
                                message.senderDisplayName ?: message.senderUsername ?: "",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(message.body, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.close)) } }
    )
}

/** Photos, videos, voice messages and files that are loaded in this chat. */
@Composable
fun GroupMediaDialog(messages: List<MessageItem>, onDismiss: () -> Unit) {
    val mediaKinds = setOf("photo", "video", "voice", "file")
    val media = remember(messages) { messages.filter { it.kind in mediaKinds && !it.isDeleted } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.group_media)) },
        text = {
            if (media.isEmpty()) {
                Text(t(R.string.media_empty))
            } else {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(media) { message ->
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(mediaLabel(message), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                listOfNotNull(message.senderDisplayName ?: message.senderUsername, message.fileName)
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.close)) } }
    )
}

private fun mediaLabel(message: MessageItem): String = when (message.kind) {
    "photo" -> t(R.string.media_photo)
    "video" -> t(R.string.media_video)
    "voice" -> t(R.string.media_voice)
    else -> t(R.string.media_file)
}

/** Shares the messages loaded on this phone as plain text. Encrypted text is included once it has been opened. */
fun exportChat(context: Context, title: String, messages: List<MessageItem>) {
    val text = messages.filter { !it.isDeleted }.joinToString("\n") { message ->
        val who = message.senderDisplayName ?: message.senderUsername ?: ""
        val content = if (message.kind == "text") message.body else "[${mediaLabel(message)}]"
        "$who: $content"
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, t(R.string.export_chat)))
}

/** Asks the home screen to add an icon that opens this chat. */
fun addChatShortcut(context: Context, conversationId: Int, title: String) {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return
    val open = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_VIEW)
        .putExtra(PendingOpen.EXTRA_CONVERSATION_ID, conversationId)
    val shortcut = ShortcutInfoCompat.Builder(context, "chat_$conversationId")
        .setShortLabel(title)
        .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
        .setIntent(open)
        .build()
    ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    Toast.makeText(context, t(R.string.shortcut_requested), Toast.LENGTH_SHORT).show()
}
