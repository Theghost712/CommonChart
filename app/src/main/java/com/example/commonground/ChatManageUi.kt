package com.example.commonground

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.example.commonground.i18n.Strings.t

/** The destructive or account-level actions in a chat's menu that need a confirmation first. */
enum class ChatConfirm { CLEAR, BLOCK, DELETE_CHAT, EXIT_GROUP, DELETE_GROUP, DELETE_AND_EXIT }

/** The chat's ⋮ menu. Which items show depends on whether it's a direct chat or a group, and on the user's role. */
@Composable
fun ChatMoreMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    isGroup: Boolean,
    isOwner: Boolean,
    otherName: String?,
    /** False in community chats: members can clear and set timers there, but not leave or delete them. */
    showLeaveActions: Boolean,
    onSelect: () -> Unit,
    muted: Boolean = false,
    onSearch: () -> Unit = {},
    onMedia: () -> Unit = {},
    onMute: () -> Unit = {},
    onViewContact: () -> Unit = {},
    onDisappearing: () -> Unit,
    onExport: () -> Unit,
    onShortcut: () -> Unit,
    onVoiceChat: () -> Unit,
    onReport: () -> Unit,
    onConfirm: (ChatConfirm) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(t(R.string.chat_search)) },
            onClick = { onDismiss(); onSearch() }
        )
        DropdownMenuItem(
            text = { Text(t(R.string.chat_media)) },
            onClick = { onDismiss(); onMedia() }
        )
        DropdownMenuItem(
            text = { Text(if (muted) t(R.string.chat_unmute) else t(R.string.chat_mute)) },
            onClick = { onDismiss(); onMute() }
        )
        if (!isGroup) {
            DropdownMenuItem(
                text = { Text(t(R.string.view_contact)) },
                onClick = { onDismiss(); onViewContact() }
            )
        }
        DropdownMenuItem(
            text = { Text(t(R.string.chat_select_messages)) },
            onClick = { onDismiss(); onSelect() }
        )
        DropdownMenuItem(
            text = { Text(t(R.string.chat_clear)) },
            onClick = { onDismiss(); onConfirm(ChatConfirm.CLEAR) }
        )
        DropdownMenuItem(
            text = { Text(t(R.string.chat_disappearing)) },
            onClick = { onDismiss(); onDisappearing() }
        )
        DropdownMenuItem(
            text = { Text(t(R.string.export_chat)) },
            onClick = { onDismiss(); onExport() }
        )
        DropdownMenuItem(
            text = { Text(t(R.string.add_shortcut)) },
            onClick = { onDismiss(); onShortcut() }
        )
        if (isGroup) {
            DropdownMenuItem(
                text = { Text(t(R.string.voice_chat)) },
                onClick = { onDismiss(); onVoiceChat() }
            )
            DropdownMenuItem(
                text = { Text(t(R.string.report_group)) },
                onClick = { onDismiss(); onReport() }
            )
        }
        if (!showLeaveActions) return@DropdownMenu
        if (isGroup) {
            DropdownMenuItem(
                text = { Text(t(R.string.chat_exit_group)) },
                onClick = { onDismiss(); onConfirm(ChatConfirm.EXIT_GROUP) }
            )
            DropdownMenuItem(
                text = { Text(t(R.string.chat_delete_and_exit)) },
                onClick = { onDismiss(); onConfirm(ChatConfirm.DELETE_AND_EXIT) }
            )
            if (isOwner) {
                DropdownMenuItem(
                    text = { Text(t(R.string.chat_delete_group)) },
                    onClick = { onDismiss(); onConfirm(ChatConfirm.DELETE_GROUP) }
                )
            }
        } else {
            if (otherName != null) {
                DropdownMenuItem(
                    text = { Text(t(R.string.chat_block_user, otherName)) },
                    onClick = { onDismiss(); onConfirm(ChatConfirm.BLOCK) }
                )
            }
            DropdownMenuItem(
                text = { Text(t(R.string.chat_delete_chat)) },
                onClick = { onDismiss(); onConfirm(ChatConfirm.DELETE_CHAT) }
            )
        }
    }
}

/** Asks before a chat action runs. [name] is the other person, used by block. */
@Composable
fun ChatConfirmDialog(
    action: ChatConfirm,
    name: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val (title, body, button) = when (action) {
        ChatConfirm.CLEAR -> Triple(t(R.string.chat_clear_title), t(R.string.chat_clear_body), t(R.string.chat_clear_action))
        ChatConfirm.BLOCK -> Triple(t(R.string.chat_block_title, name), t(R.string.chat_block_body), t(R.string.chat_block))
        ChatConfirm.DELETE_CHAT -> Triple(t(R.string.chat_delete_chat_title), t(R.string.chat_delete_chat_body), t(R.string.delete))
        ChatConfirm.EXIT_GROUP -> Triple(t(R.string.chat_exit_title), t(R.string.chat_exit_body), t(R.string.chat_exit))
        ChatConfirm.DELETE_GROUP -> Triple(t(R.string.chat_delete_group_title), t(R.string.chat_delete_group_body), t(R.string.delete))
        ChatConfirm.DELETE_AND_EXIT -> Triple(t(R.string.chat_delete_exit_title), t(R.string.chat_delete_exit_body), t(R.string.chat_delete_and_exit))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(button) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}

/**
 * Delete the selected messages. "For everyone" is offered only when every selected message is yours
 * and still unsent; others' messages can only be deleted for you.
 */
@Composable
fun DeleteMessagesDialog(
    count: Int,
    canDeleteForEveryone: Boolean,
    onForMe: () -> Unit,
    onForEveryone: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.chat_delete_messages_title, count)) },
        text = {
            Column {
                if (canDeleteForEveryone) {
                    TextButton(onClick = onForEveryone) { Text(t(R.string.chat_delete_for_everyone)) }
                }
                TextButton(onClick = onForMe) { Text(t(R.string.chat_delete_for_me)) }
                TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) }
            }
        },
        confirmButton = {},
        dismissButton = {}
    )
}

/** Picks how long new messages last before they disappear. [current] is the setting now (0 = off). */
@Composable
fun DisappearingDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val options = listOf(
        0 to R.string.chat_disappear_off,
        3600 to R.string.chat_disappear_1h,
        86400 to R.string.chat_disappear_24h,
        604800 to R.string.chat_disappear_7d
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.chat_disappearing)) },
        text = {
            Column {
                options.forEach { (seconds, label) ->
                    TextButton(onClick = { onPick(seconds) }) {
                        Text(if (seconds == current) "✓  ${t(label)}" else t(label))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}
