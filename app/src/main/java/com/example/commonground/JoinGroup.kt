package com.example.commonground

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** An invite link opened from outside the app (commonground://join/CODE), waiting for sign-in. */
object PendingInvite {
    val code = MutableStateFlow<String?>(null)
}

private val INVITE_CODE = Regex("^[A-Za-z0-9_-]{4,128}$")

/**
 * The invite code in a link or in pasted text: the last part of the link's path
 * (https://…/join/CODE/ or commonground://join/CODE), or the text itself when it's just a code.
 */
fun inviteCodeFrom(text: String): String? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val candidate = if (trimmed.contains("://")) {
        Uri.parse(trimmed).pathSegments?.lastOrNull { it.isNotBlank() }
    } else {
        trimmed
    }
    return candidate?.takeIf { INVITE_CODE.matches(it) }
}

/** Joins a group with an invite code. Returns the chat id, or null when the server refused it. */
suspend fun joinWithInvite(code: String): Int? = try {
    val response = ApiClient.service.joinGroupByLink(code)
    val id = response.body()?.conversationId
    if (response.isSuccessful && id != null && id > 0) id else null
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/** "Join with invite link" from the Chats menu: paste a link or code. */
@Composable
fun JoinGroupDialog(onJoined: (Int) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    val code = inviteCodeFrom(text)

    // Joins with [invite]; the same path whether the code was typed, pasted or scanned.
    fun join(invite: String) {
        scope.launch {
            busy = true
            error = ""
            val joined = joinWithInvite(invite)
            busy = false
            if (joined != null) onJoined(joined) else error = t(R.string.join_group_failed)
        }
    }

    if (scanning) {
        QrScannerDialog(
            onCode = { scanned ->
                scanning = false
                val invite = inviteCodeFrom(scanned)
                if (invite == null) {
                    text = scanned
                    error = t(R.string.join_group_failed)
                } else {
                    text = scanned
                    join(invite)
                }
            },
            onDismiss = { scanning = false }
        )
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(t(R.string.join_group_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t(R.string.join_group_body))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = "" },
                    label = { Text(t(R.string.join_group_field)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(enabled = !busy, onClick = { scanning = true }) { Text(t(R.string.join_scan)) }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && code != null,
                onClick = { code?.let { join(it) } }
            ) { Text(if (busy) t(R.string.joining) else t(R.string.join_button)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}
