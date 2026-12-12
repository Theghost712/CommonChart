package com.example.commonground

import androidx.compose.foundation.layout.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.MessageItem
import com.example.commonground.data.remote.model.SendMessageRequest
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    conversationId: Int,
    contactName: String,
    currentUsername: String,
    onBack: () -> Unit
) {
    var messages by remember {
        mutableStateOf<List<MessageItem>>(emptyList())
    }

    var messageText by remember {
        mutableStateOf("")
    }

    var errorMessage by remember {
        mutableStateOf("")
    }

    var isLoading by remember {
        mutableStateOf(true)
    }

    var isSending by remember {
        mutableStateOf(false)
    }

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    BackHandler(onBack = onBack)

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LaunchedEffect(conversationId) {
        try {
            val response = ApiClient.service.getMessages(conversationId)

            if (response.isSuccessful) {
                messages = response.body()?.results ?: emptyList()
            } else {
                errorMessage = "Imeshindikana kupata ujumbe."
            }
        } catch (e: Exception) {
            errorMessage = e.message ?: "Connection error"
        } finally {
            isLoading = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(contactName) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(12.dp),
                    reverseLayout = false
                ) {
                    items(messages, key = { it.id }) { message ->

                        val isMine =
                            message.senderUsername == currentUsername

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isMine) {
                                Arrangement.End
                            } else {
                                Arrangement.Start
                            }
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isMine) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .padding(vertical = 4.dp)
                                    .widthIn(max = 280.dp)
                            ) {
                                Text(
                                    text = message.body,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (errorMessage.isNotBlank()) {
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = messageText,
                    onValueChange = { messageText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Andika ujumbe...") },
                    maxLines = 4
                )

                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    enabled = messageText.isNotBlank() && !isSending,
                    onClick = {
                        val textToSend = messageText.trim()

                        scope.launch {
                            isSending = true
                            errorMessage = ""

                            try {
                                val response =
                                    ApiClient.service.sendMessage(
                                        conversationId,
                                        SendMessageRequest(textToSend)
                                    )

                                if (response.isSuccessful) {
                                    response.body()?.let { newMessage ->
                                        messages = messages + newMessage
                                    }
                                    messageText = ""
                                } else {
                                    errorMessage =
                                        "Ujumbe haukutumwa. Jaribu tena."
                                }
                            } catch (e: Exception) {
                                errorMessage =
                                    e.message ?: "Connection error"
                            } finally {
                                isSending = false
                            }
                        }
                    }
                ) {
                    Text("Send")
                }
            }
        }
    }
}