package com.example.commonground

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.StartDirectRequest
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Adding a contact by QR code. Your code is a link with your username; scanning someone's code
 * finds that person and opens a chat with them. The same scanner also reads group invites.
 */

private val contactLink = Regex("^commonground://user/([A-Za-z0-9_.\\-]{1,64})/?$")

/** The text in your QR code. */
fun contactQrText(username: String): String = "commonground://user/$username"

/** The username in a contact code, or null if [text] is not one. */
fun usernameFromContactQr(text: String): String? =
    contactLink.find(text.trim())?.groupValues?.get(1)

/**
 * Finds the user by exact username and opens (or starts) a direct chat with them. Returns the
 * conversation id and the title to show, or null when no one matches or the request fails.
 */
suspend fun openDirectChatWith(username: String): Pair<Int, String>? {
    return try {
        val match = ApiClient.service.searchChatUsers(username).body()?.results
            ?.firstOrNull { it.username.equals(username, ignoreCase = true) }
            ?: return null
        val response = ApiClient.service.startDirectConversation(StartDirectRequest(match.id))
        val conversation = response.body()?.takeIf { response.isSuccessful } ?: return null
        val title = conversation.displayTitle.ifBlank { match.displayName.ifBlank { match.username } }
        conversation.id to title
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/** Your own code, to show someone so they can add you. */
@Composable
fun MyContactQrDialog(username: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.my_qr_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                QrCodeImage(text = contactQrText(username), side = 220.dp)
                Spacer(Modifier.height(10.dp))
                Text("@$username", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(t(R.string.my_qr_hint), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.close)) } }
    )
}

/**
 * The scanner from the Chats menu. A contact code opens that chat; an invite code joins the
 * group. Anything else is reported, and the scanner stays closed.
 */
@Composable
fun ScanQrDialog(onOpenChat: (Int, String) -> Unit, onJoined: (Int) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    if (busy) return

    QrScannerDialog(
        onCode = { scanned ->
            val username = usernameFromContactQr(scanned)
            val invite = inviteCodeFrom(scanned)
            when {
                username != null -> {
                    busy = true
                    scope.launch {
                        val chat = openDirectChatWith(username)
                        busy = false
                        if (chat != null) onOpenChat(chat.first, chat.second) else message = t(R.string.scan_contact_not_found)
                    }
                }
                invite != null -> {
                    busy = true
                    scope.launch {
                        val joined = joinWithInvite(invite)
                        busy = false
                        if (joined != null) onJoined(joined) else message = t(R.string.join_group_failed)
                    }
                }
                else -> message = t(R.string.scan_not_recognized)
            }
        },
        onDismiss = onDismiss
    )
    if (message.isNotBlank()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            text = { Text(message) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.close)) } }
        )
    }
}
