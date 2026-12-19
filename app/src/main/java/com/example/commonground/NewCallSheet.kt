package com.example.commonground

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.focusRequester
import com.example.commonground.calls.CallManager
import com.example.commonground.i18n.Strings.t
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.PersonSearchItem
import com.example.commonground.data.remote.model.StartDirectRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Calls tab's "New call": search for someone, then call them with voice or video.
 * Starting a call opens the chat with them, as the chat's call buttons do.
 */
@Composable
fun NewCallDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PersonSearchItem>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    LaunchedEffect(query) {
        val term = query.trim()
        if (term.isEmpty()) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        results = try {
            ApiClient.service.searchPeople(term).body()?.results.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun call(person: PersonSearchItem, video: Boolean) {
        busy = true
        error = ""
        scope.launch {
            try {
                val response = ApiClient.service.startDirectConversation(StartDirectRequest(person.id))
                val conversation = response.body()
                if (response.isSuccessful && conversation != null) {
                    CallManager.requestStart(conversation.id, video)
                    onDismiss()
                } else {
                    error = t(R.string.call_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = t(R.string.call_failed)
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.new_call)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(60) },
                    singleLine = true,
                    placeholder = { Text(t(R.string.story_search_people)) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
                Spacer(Modifier.height(8.dp))
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    results.forEach { person ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(
                                initials = (person.displayName.ifBlank { person.username }).take(1).uppercase(),
                                photoPath = person.avatarUrl,
                                size = 40.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(person.displayName.ifBlank { person.username }, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text("@${person.username}", fontSize = 12.sp)
                            }
                            IconButton(onClick = { if (!busy) call(person, video = false) }) {
                                Icon(Icons.Filled.Call, contentDescription = t(R.string.call))
                            }
                            IconButton(onClick = { if (!busy) call(person, video = true) }) {
                                Icon(Icons.Filled.Videocam, contentDescription = t(R.string.video_call))
                            }
                        }
                    }
                }
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) } }
    )
}
