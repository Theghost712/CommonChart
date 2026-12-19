package com.example.commonground

import com.example.commonground.ui.theme.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.ChatUser
import com.example.commonground.data.remote.model.StartDirectRequest
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SectionPurple = Color(0xFF6554D9)
private val SectionDarkText: Color @Composable get() = appInk
private val SectionMutedText: Color @Composable get() = appMuted

/**
 * Lets the user start a one-to-one chat with someone by name or username.
 * Searches GET messaging/users/, then POST conversations/start-direct/ and opens the chat.
 */
/**
 * People matching the search text, so one search box finds both chats and people to start one with.
 * Shown only while the text is at least two characters long.
 */
@Composable
fun NewChatSection(query: String, onOpenConversation: (Int, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var results by remember { mutableStateOf<List<ChatUser>>(emptyList()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            message = ""
            return@LaunchedEffect
        }
        delay(300) // debounce typing
        try {
            val response = ApiClient.service.searchChatUsers(q)
            if (response.isSuccessful) {
                results = response.body()?.results ?: emptyList()
                message = ""
            } else {
                results = emptyList()
                message = t(R.string.people_search_failed, response.code().toString())
            }
        } catch (e: Exception) {
            results = emptyList()
            message = t(R.string.people_search_failed, "network")
        }
    }

    fun start(user: ChatUser) {
        scope.launch {
            busy = true
            message = ""
            try {
                val response = ApiClient.service.startDirectConversation(StartDirectRequest(user.id))
                val conversation = response.body()
                if (response.isSuccessful && conversation != null) {
                    val title = conversation.displayTitle.ifBlank {
                        user.displayName.ifBlank { user.username }
                    }
                    onOpenConversation(conversation.id, title)
                } else {
                    message = t(R.string.start_chat_failed, response.code().toString())
                }
            } catch (e: Exception) {
                message = t(R.string.start_chat_failed, "network")
            } finally {
                busy = false
            }
        }
    }

    if (query.trim().length < 2) return

    Column(modifier = Modifier.fillMaxWidth()) {
        if (message.isNotBlank()) {
            Text(message, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        }

        results.forEach { user ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !busy) { start(user) }
                    .padding(vertical = 10.dp)
            ) {
                Text(
                    user.displayName.ifBlank { user.username },
                    fontWeight = FontWeight.Bold,
                    color = SectionDarkText
                )
                Text("@${user.username}", color = SectionMutedText, fontSize = 12.sp)
            }
        }
    }
}
