package com.example.commonground

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.commonground.calls.CallManager
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.local.MessageLocalStore
import com.example.commonground.data.local.RoomStyleStore
import com.example.commonground.e2ee.E2ee
import com.example.commonground.data.local.StarredStore
import com.example.commonground.alerts.ActiveChat
import com.example.commonground.e2ee.EncryptedFileBubble
import com.example.commonground.e2ee.EncryptedPhotoBubble
import com.example.commonground.e2ee.EncryptedVoiceBubble
import com.example.commonground.e2ee.SealedPayload
import com.example.commonground.e2ee.preparePhotoForChat
import com.example.commonground.e2ee.uploadEncryptedMedia
import com.example.commonground.e2ee.withPollState
import com.example.commonground.data.remote.model.ChatEventSummary
import java.util.UUID
import com.example.commonground.data.remote.model.ChatPoll
import com.example.commonground.data.remote.model.ChatSocketEvent
import com.example.commonground.data.remote.model.CreatePollRequest
import com.example.commonground.data.remote.model.BulkDeleteRequest
import com.example.commonground.data.remote.model.BulkDeleteResponse
import com.example.commonground.data.remote.model.Conversation
import com.example.commonground.data.remote.model.DeleteChatRequest
import com.example.commonground.data.remote.model.DisappearingRequest
import com.example.commonground.data.remote.model.DisappearingResponse
import com.example.commonground.data.remote.model.LocationRequest
import com.example.commonground.data.remote.model.MessageItem
import com.example.commonground.data.remote.model.PollVoteRequest
import com.example.commonground.data.remote.model.SendMessageRequest
import com.example.commonground.data.remote.model.ShareEventRequest
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

private const val TAG = "ChatScreen"
private const val RECONNECT_DELAY_MS = 3_000L

// Outcomes after which retrying cannot help, so the live connection stops:
// - 4401 / 4403: the consumer closed the socket (not signed in / not a member).
// - 401 / 403: the handshake was refused (Channels refuses before accepting, so the
//   server's close codes never arrive; a reused ticket or non-member shows up as 403).
private val TERMINAL_CODES = setOf(4401, 4403, 401, 403)

private val gson = Gson()

/** A hold shorter than this is dropped rather than sent. */
private const val MIN_VOICE_MS = 1_000L

/** How far left the finger must slide to cancel a voice note. */
private const val CANCEL_SLIDE_PX = 150f

/** How far up the finger must slide to lock recording on (hands-free). */
private const val LOCK_SLIDE_PX = 80f

private fun hasMicPermission(context: android.content.Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

@Composable
private fun RecordingIndicator(elapsedMs: Long, willCancel: Boolean, locked: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.height(48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("●", color = MaterialTheme.colorScheme.error)
        Spacer(modifier = Modifier.width(6.dp))
        Text(formatDuration(elapsedMs.toInt()))
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = when {
                locked -> t(R.string.recording_locked)
                willCancel -> t(R.string.release_to_cancel)
                else -> "◀ Slide to cancel · ▲ Lock"
            },
            color = if (willCancel) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    conversationId: Int,
    contactName: String,
    currentUsername: String,
    onBack: () -> Unit
) {
    var messages by remember { mutableStateOf<List<MessageItem>>(emptyList()) }
    var messageText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var isSending by remember { mutableStateOf(false) }
    // False in a community announcement chat for members who are not owners or admins: they read, not post.
    var canPost by remember { mutableStateOf(true) }
    // Set when no device on this phone has the chat key; shows the button that starts a new key.
    var needsNewKey by remember { mutableStateOf(false) }
    // Increment to reload the history (used by the Retry button).
    var loadAttempt by remember { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // Per-room look (colour and photo), kept on this phone only.
    val context = LocalContext.current
    var starredIds by remember { mutableStateOf(StarredStore.ids(context)) }
    DisposableEffect(conversationId) {
        ActiveChat.conversationId = conversationId
        onDispose { if (ActiveChat.conversationId == conversationId) ActiveChat.conversationId = null }
    }
    var roomStyle by remember(conversationId) {
        mutableStateOf(RoomStyleStore.load(context, conversationId))
    }
    var showStyleSheet by remember { mutableStateOf(false) }
    val roomImage = rememberRoomImage(roomStyle.imageUri)
    val roomContent = roomContentColor(roomStyle, hasImage = roomImage != null)

    // Attachments: photos, files, voice notes, locations, events and polls.
    var showAttachMenu by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var recordStartedAt by remember { mutableLongStateOf(0L) }
    var recordElapsedMs by remember { mutableLongStateOf(0L) }
    var recordWillCancel by remember { mutableStateOf(false) }
    var recordLocked by remember { mutableStateOf(false) }
    var isLocating by remember { mutableStateOf(false) }
    var showEventPicker by remember { mutableStateOf(false) }
    var showPollDialog by remember { mutableStateOf(false) }
    val voiceRecorder = remember { VoiceRecorder(context) }

    var typingUser by remember { mutableStateOf<String?>(null) }
    var replyingToMessage by remember { mutableStateOf<MessageItem?>(null) }
    val clipboardManager = LocalClipboardManager.current

    // Chat details (type, members, disappearing setting) and the management menu.
    var conversationInfo by remember { mutableStateOf<Conversation?>(null) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showDisappearing by remember { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<ChatConfirm?>(null) }
    var actionBusy by remember { mutableStateOf(false) }
    // Multi-select: long-press a message, or pick "Select messages", then choose messages to delete.
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    // The message ids waiting for a "delete for me / everyone" choice.
    var pendingDelete by remember { mutableStateOf<Set<Int>?>(null) }

    DisposableEffect(Unit) {
        onDispose { voiceRecorder.cancel() }
    }

    fun addMessage(newMessage: MessageItem) {
        if (messages.none { it.id == newMessage.id }) {
            val revealed = revealMessage(conversationId, newMessage)
            messages = messages + revealed
            MessageLocalStore.appendMessage(context, conversationId, revealed)
        }
    }

    /** Runs one send: shows the busy state, adds the message the server returns, reports failures. */
    fun runSend(failure: String, onSuccess: () -> Unit = {}, send: suspend () -> retrofit2.Response<MessageItem>) {
        scope.launch {
            isSending = true
            errorMessage = ""
            try {
                val response = send()
                if (response.isSuccessful) {
                    response.body()?.let { addMessage(it) }
                    onSuccess()
                } else {
                    errorMessage = "$failure ${t(R.string.http_error, response.code())}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = e.message ?: t(R.string.connection_error)
            } finally {
                isSending = false
            }
        }
    }

    /** The key epoch to encrypt with. If this phone doesn't have the chat key yet, it asks the server again first. */
    suspend fun chatEpoch(): Int? = E2ee.readyEpoch(conversationId) ?: E2ee.prepareChat(conversationId)

    /** Sends an encrypted photo, voice note or file. The file gets its own key, carried in the sealed payload. */
    fun sendMedia(kind: String, bytes: ByteArray, payload: SealedPayload) {
        scope.launch {
            val epoch = chatEpoch()
            if (epoch == null) {
                errorMessage = notReadyMessage(); needsNewKey = true
                return@launch
            }
            runSend(t(R.string.failed_send)) {
                val (blob, key) = E2ee.encryptBlob(bytes)
                val sealed = E2ee.sealPayload(conversationId, epoch, payload.copy(key = key))
                uploadEncryptedMedia(conversationId, kind, sealed, epoch, blob)
            }
        }
    }

    /** Sends a structured message (location, event, poll or poll vote) as an encrypted payload. */
    fun sendPayload(kind: String, payload: SealedPayload, failure: String) {
        scope.launch {
            val epoch = chatEpoch()
            if (epoch == null) {
                errorMessage = notReadyMessage(); needsNewKey = true
                return@launch
            }
            runSend(failure) {
                val sealed = E2ee.sealPayload(conversationId, epoch, payload)
                ApiClient.service.sendMessage(
                    conversationId,
                    SendMessageRequest(body = "", kind = kind, encrypted = true, ciphertext = sealed, keyEpoch = epoch)
                )
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { readUriBytes(context, uri) }
                if (bytes == null) {
                    errorMessage = t(R.string.could_not_read_photo)
                } else {
                    val prepared = withContext(Dispatchers.IO) { preparePhotoForChat(bytes) }
                    sendMedia("photo", prepared, SealedPayload(type = "photo", mime = "image/jpeg"))
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val size = withContext(Dispatchers.IO) { queryFileSize(context, uri) }
                if (size != null && size > MAX_CHAT_FILE_BYTES) {
                    errorMessage = t(R.string.file_too_big)
                    return@launch
                }
                val bytes = withContext(Dispatchers.IO) { readUriBytes(context, uri) }
                if (bytes == null) {
                    errorMessage = t(R.string.could_not_read_file)
                } else {
                    val name = withContext(Dispatchers.IO) { queryFileName(context, uri) } ?: "file"
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    sendMedia("file", bytes, SealedPayload(type = "file", name = name, mime = mime))
                }
            }
        }
    }

    fun startRecording(): Boolean = try {
        voiceRecorder.start()
        recordStartedAt = System.currentTimeMillis()
        recordElapsedMs = 0L
        isRecording = true
        errorMessage = ""
        true
    } catch (e: Exception) {
        Log.w(TAG, "Could not start recording", e)
        errorMessage = t(R.string.could_not_start_recording)
        false
    }

    fun stopAndSendRecording() {
        isRecording = false
        recordLocked = false
        val heldMs = System.currentTimeMillis() - recordStartedAt
        val file = voiceRecorder.stop()
        if (file == null || heldMs < MIN_VOICE_MS) {
            file?.delete()
            errorMessage = t(R.string.hold_mic_hint)
            return
        }
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    file.readBytes()
                } finally {
                    file.delete()
                }
            }
            sendMedia("voice", bytes, SealedPayload(type = "voice", mime = "audio/mp4", durationMs = heldMs.toInt()))
        }
    }

    fun cancelRecording() {
        voiceRecorder.cancel()
        isRecording = false
        recordLocked = false
    }

    // Permission is asked on the first press; the user then holds the mic again to record.
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        errorMessage = if (granted) {
            t(R.string.hold_mic_voice)
        } else {
            t(R.string.mic_permission)
        }
    }

    fun shareCurrentLocation() {
        isLocating = true
        errorMessage = ""
        requestCurrentLocation(context) { location ->
            isLocating = false
            if (location == null) {
                errorMessage = t(R.string.location_not_found)
            } else {
                sendPayload(
                    "location",
                    SealedPayload(type = "location", latitude = location.latitude, longitude = location.longitude),
                    t(R.string.share_location_failed)
                )
            }
        }
    }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { it }) {
            shareCurrentLocation()
        } else {
            errorMessage = t(R.string.location_permission)
        }
    }

    fun onLocationClicked() {
        val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (granted) {
            shareCurrentLocation()
        } else {
            locationPermission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    /** Votes on one poll option. Tapping a chosen option takes that vote back. */
    fun votePoll(message: MessageItem, optionId: Int) {
        val pollPayload = message.decrypted
        if (message.encrypted && pollPayload != null && pollPayload.type == "poll") {
            val current = message.poll?.options?.filter { it.mine }?.map { it.id }?.toSet().orEmpty()
            val next = when {
                optionId in current -> current - optionId
                pollPayload.allowsMultiple -> current + optionId
                else -> setOf(optionId)
            }
            sendPayload(
                "poll",
                SealedPayload(type = "poll_vote", pollId = pollPayload.pollId, choices = next.sorted()),
                t(R.string.vote_failed)
            )
            return
        }
        val poll = messages.firstOrNull { it.id == message.id }?.poll ?: return
        val mine = poll.options.filter { it.mine }.map { it.id }.toSet()
        val next = when {
            optionId in mine -> mine - optionId
            poll.allowsMultiple -> mine + optionId
            else -> setOf(optionId)
        }
        scope.launch {
            try {
                val response = ApiClient.service.votePoll(conversationId, message.id, PollVoteRequest(next.toList()))
                if (response.isSuccessful) {
                    response.body()?.let { updated ->
                        messages = messages.map { if (it.id == message.id) it.copy(poll = updated) else it }
                    }
                } else {
                    errorMessage = "${t(R.string.vote_failed)} ${t(R.string.http_error, response.code())}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = e.message ?: t(R.string.connection_error)
            }
        }
    }

    val isGroup = conversationInfo?.conversationType == "group"
    val managedByCommunity = conversationInfo?.let { it.community != null || it.isAnnouncement } ?: false
    val isOwner = conversationInfo?.members?.firstOrNull { it.user?.username == currentUsername }?.role == "owner"
    val otherUser = if (isGroup) null else conversationInfo?.otherUser
    val otherName = otherUser?.let { it.displayName.ifBlank { it.username } }

    /** Empties this phone's copy of the chat. The server copy is untouched. */
    fun wipeLocalHistory() {
        messages = emptyList()
        MessageLocalStore.saveMessages(context, conversationId, emptyList())
    }

    /** Runs one chat-management request. On success [onDone] gets the response body; failures show in the error line. */
    fun <T> manage(request: suspend () -> retrofit2.Response<T>, onDone: (T?) -> Unit) {
        scope.launch {
            actionBusy = true
            errorMessage = ""
            try {
                val response = request()
                if (response.isSuccessful) {
                    onDone(response.body())
                } else {
                    errorMessage = t(R.string.chat_action_failed, response.code().toString())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = e.message ?: t(R.string.connection_error)
            } finally {
                actionBusy = false
            }
        }
    }

    fun runConfirmed(action: ChatConfirm) {
        when (action) {
            ChatConfirm.CLEAR -> manage({ ApiClient.service.clearConversation(conversationId) }) {
                wipeLocalHistory()
            }
            ChatConfirm.BLOCK -> otherUser?.username?.let { username ->
                manage({ ApiClient.service.blockUser(username) }) { onBack() }
            }
            ChatConfirm.DELETE_CHAT -> manage({
                ApiClient.service.deleteConversation(conversationId, DeleteChatRequest(exit = false))
            }) {
                wipeLocalHistory()
                onBack()
            }
            ChatConfirm.EXIT_GROUP -> manage({
                ApiClient.service.deleteConversation(conversationId, DeleteChatRequest(exit = true))
            }) { onBack() }
            ChatConfirm.DELETE_GROUP -> manage({
                ApiClient.service.deleteConversation(conversationId, DeleteChatRequest(exit = false))
            }) {
                wipeLocalHistory()
                onBack()
            }
            ChatConfirm.DELETE_AND_EXIT -> manage({
                ApiClient.service.deleteConversation(conversationId, DeleteChatRequest(exit = true))
            }) {
                wipeLocalHistory()
                onBack()
            }
        }
    }

    /** Deletes the chosen messages: unsent ones show as deleted, hidden ones leave this phone's list. */
    fun deleteMessages(ids: Set<Int>, forEveryone: Boolean) {
        manage({
            ApiClient.service.bulkDeleteMessages(conversationId, BulkDeleteRequest(ids.toList(), forEveryone))
        }) { result: BulkDeleteResponse? ->
            val hidden = result?.hidden.orEmpty().toSet()
            val unsent = result?.unsent.orEmpty().toSet()
            messages = messages.mapNotNull { message ->
                when (message.id) {
                    in hidden -> null
                    in unsent -> message.copy(isDeleted = true, body = "", mediaUrl = null)
                    else -> message
                }
            }
            MessageLocalStore.saveMessages(context, conversationId, messages)
            selectionMode = false
            selectedIds = emptySet()
        }
    }

    fun setDisappearing(seconds: Int) {
        manage({ ApiClient.service.setDisappearing(conversationId, DisappearingRequest(seconds)) }) { result: DisappearingResponse? ->
            conversationInfo = conversationInfo?.copy(disappearSeconds = result?.disappearSeconds ?: seconds)
            showDisappearing = false
        }
    }

    // Shows the elapsed time, and stops by itself at the server's length limit.
    LaunchedEffect(isRecording) {
        while (isRecording) {
            recordElapsedMs = System.currentTimeMillis() - recordStartedAt
            if (recordElapsedMs >= MAX_VOICE_MS) {
                stopAndSendRecording()
                break
            }
            delay(100)
        }
    }

    BackHandler(onBack = onBack)
    // While selecting, Back cancels the selection instead of leaving the chat.
    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    // Load the history, and mark it read once it is on screen.
    LaunchedEffect(conversationId, loadAttempt) {
        val cached = MessageLocalStore.loadMessages(context, conversationId)
        if (cached.isNotEmpty()) {
            messages = cached.map { revealMessage(conversationId, it) }
            isLoading = false
        } else {
            isLoading = true
        }
        errorMessage = ""
        try {
            // Get this chat's key first, so encrypted history can be opened.
            E2ee.prepareChat(conversationId)
            ApiClient.service.getConversation(conversationId).body()?.let {
                canPost = it.canPost
                conversationInfo = it
            }
            val response = ApiClient.service.getMessages(conversationId)
            if (response.isSuccessful) {
                val fetched = (response.body() ?: emptyList()).map { revealMessage(conversationId, it) }
                messages = fetched
                MessageLocalStore.saveMessages(context, conversationId, fetched)
                markAsRead(conversationId)
            } else {
                if (messages.isEmpty()) {
                    errorMessage = t(R.string.load_failed, response.code())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (messages.isEmpty()) {
                errorMessage = e.message ?: t(R.string.connection_error)
            }
        } finally {
            isLoading = false
        }
    }

    // Keep a live connection open for as long as the screen is shown.
    LaunchedEffect(conversationId) {
        while (true) {
            val closeCode = openLiveConnection(conversationId) { event ->
                val incoming = event.message
                if (event.type == "message.created" && incoming != null) {
                    launch {
                        // Our own sends are added straight away; the echo is skipped here.
                        addMessage(incoming)
                        if (incoming.senderUsername != currentUsername) {
                            markAsRead(conversationId)
                        }
                    }
                } else if (event.type == "user_typing") {
                    if (event.username != null && event.username != currentUsername) {
                        typingUser = event.username
                        launch {
                            delay(3000)
                            typingUser = null
                        }
                    }
                } else if (event.type == "message.read" || event.type == "message.delivered") {
                    // The other person's device received or read one of our messages: update our ticks.
                    val affected = event.messageIds.toSet()
                    val newStatus = if (event.type == "message.read") "read" else "delivered"
                    launch {
                        messages = messages.map { m ->
                            val ours = m.senderUsername == currentUsername
                            if (ours && m.id in affected && (newStatus == "read" || m.status == "sent")) m.copy(status = newStatus) else m
                        }
                    }
                } else if (event.type == "poll.updated") {
                    val messageId = event.messageId
                    val poll = event.poll
                    if (messageId != null && poll != null) {
                        launch {
                            messages = messages.map {
                                if (it.id == messageId) it.copy(poll = keepMyVotes(it.poll, poll)) else it
                            }
                        }
                    }
                }
            }
            if (closeCode in TERMINAL_CODES) {
                Log.w(TAG, "Live updates stopped for conversation $conversationId (close $closeCode)")
                break
            }
            delay(RECONNECT_DELAY_MS)
        }
    }

    Scaffold(
        topBar = {
            if (selectionMode) {
                val visibleIds = messages.filter { it.decrypted?.type != "poll_vote" }.map { it.id }.toSet()
                TopAppBar(
                    title = { Text(t(R.string.chat_selected_count, selectedIds.size)) },
                    navigationIcon = {
                        TextButton(onClick = {
                            selectionMode = false
                            selectedIds = emptySet()
                        }) {
                            Text(t(R.string.cancel))
                        }
                    },
                    actions = {
                        TextButton(onClick = { selectedIds = visibleIds }) {
                            Text(t(R.string.chat_select_all))
                        }
                        TextButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { pendingDelete = selectedIds }
                        ) {
                            Text(t(R.string.delete))
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = { Text(contactName) },
                    navigationIcon = {
                        TextButton(onClick = onBack) {
                            Text(t(R.string.back))
                        }
                    },
                    actions = {
                        TextButton(onClick = { CallManager.requestStart(conversationId, video = false) }) {
                            Text(t(R.string.call))
                        }
                        TextButton(onClick = { CallManager.requestStart(conversationId, video = true) }) {
                            Text(t(R.string.video))
                        }
                        TextButton(onClick = { showStyleSheet = true }) {
                            Text(t(R.string.style))
                        }
                        Box {
                            TextButton(onClick = { showMoreMenu = true }) {
                                Text("⋮")
                            }
                            ChatMoreMenu(
                                expanded = showMoreMenu,
                                onDismiss = { showMoreMenu = false },
                                isGroup = isGroup,
                                isOwner = isOwner,
                                otherName = otherName,
                                showLeaveActions = !managedByCommunity,
                                onSelect = {
                                    selectionMode = true
                                    selectedIds = emptySet()
                                },
                                onDisappearing = { showDisappearing = true },
                                onConfirm = { pendingConfirm = it }
                            )
                        }
                    }
                )
            }
        }
    ) { padding ->

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            RoomBackground(color = roomStyle.backgroundColor, image = roomImage)

            // Android 15+ draws edge to edge, so the window doesn't shrink for the keyboard.
            // imePadding lifts the message box above it, and the message list shrinks to fit.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            ) {
                EncryptionNotice()

                when {
                    isLoading -> Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }

                    errorMessage.isNotBlank() && messages.isEmpty() -> Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = errorMessage,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(onClick = { loadAttempt++ }) {
                                Text(t(R.string.retry))
                            }
                        }
                    }

                    messages.isEmpty() -> Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = t(R.string.no_messages),
                            color = roomContent ?: MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        // Encrypted poll votes are tallied into their poll, so they aren't shown on their own.
                        val visible = messages
                            .filter { it.decrypted?.type != "poll_vote" }
                            .map { withPollState(messages, it, currentUsername) }
                        items(visible, key = { it.id }) { message ->
                            MessageBubble(
                                message = message,
                                isMine = message.senderUsername == currentUsername,
                                onPollOption = { optionId -> votePoll(message, optionId) },
                                onCopy = { text ->
                                    clipboardManager.setText(AnnotatedString(text))
                                },
                                onReply = { msg ->
                                    replyingToMessage = msg
                                },
                                onDelete = { msg ->
                                    pendingDelete = setOf(msg.id)
                                },
                                selectionMode = selectionMode,
                                starred = message.id in starredIds,
                                onToggleStar = {
                                    if (message.id in starredIds) {
                                        StarredStore.unstar(context, message.id)
                                    } else {
                                        StarredStore.star(
                                            context,
                                            StarredStore.Starred(
                                                conversationId = conversationId,
                                                messageId = message.id,
                                                conversationName = contactName,
                                                text = message.body.ifBlank { message.preview ?: message.kind }
                                            )
                                        )
                                    }
                                    starredIds = StarredStore.ids(context)
                                },
                                selected = message.id in selectedIds,
                                onToggleSelect = {
                                    selectedIds = if (message.id in selectedIds) selectedIds - message.id else selectedIds + message.id
                                },
                                onStartSelect = {
                                    selectionMode = true
                                    selectedIds = setOf(message.id)
                                }
                            )
                        }
                    }
                }

                if (typingUser != null) {
                    Text(
                        text = t(R.string.typing, typingUser.toString()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }

                if (replyingToMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = t(R.string.replying_to, replyingToMessage?.senderUsername ?: t(R.string.message_word)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = replyingToMessage?.body ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1
                                )
                            }
                            IconButton(onClick = { replyingToMessage = null }) {
                                Icon(imageVector = Icons.Default.Close, contentDescription = t(R.string.cancel_reply))
                            }
                        }
                    }
                }

                // Send errors are shown here; load errors are shown in place of the list above.
                if (isLocating) {
                    Text(
                        text = t(R.string.finding_location),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
                if (errorMessage.isNotBlank() && messages.isNotEmpty()) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }

                if (needsNewKey) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        Text(
                            text = t(R.string.new_key_explain),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            enabled = !isSending,
                            onClick = {
                                scope.launch {
                                    val epoch = E2ee.startNewChatKey(conversationId)
                                    if (epoch != null) {
                                        needsNewKey = false
                                        errorMessage = ""
                                    } else {
                                        errorMessage = t(R.string.new_key_failed)
                                    }
                                }
                            }
                        ) { Text(t(R.string.start_new_key)) }
                    }
                }

                if (canPost) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        IconButton(
                            onClick = { showAttachMenu = true },
                            enabled = !isSending && !isLoading && !isRecording
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = "Attach")
                        }
                        DropdownMenu(
                            expanded = showAttachMenu,
                            onDismissRequest = { showAttachMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(t(R.string.photo)) },
                                onClick = {
                                    showAttachMenu = false
                                    photoPicker.launch("image/*")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(t(R.string.file)) },
                                onClick = {
                                    showAttachMenu = false
                                    filePicker.launch("*/*")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(t(R.string.location)) },
                                onClick = {
                                    showAttachMenu = false
                                    onLocationClicked()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(t(R.string.community_event)) },
                                onClick = {
                                    showAttachMenu = false
                                    showEventPicker = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(t(R.string.poll)) },
                                onClick = {
                                    showAttachMenu = false
                                    showPollDialog = true
                                }
                            )
                        }
                    }

                    if (isRecording) {
                        RecordingIndicator(
                            elapsedMs = recordElapsedMs,
                            willCancel = recordWillCancel,
                            locked = recordLocked,
                            modifier = Modifier.weight(1f)
                        )
                        if (recordLocked) {
                            TextButton(onClick = { cancelRecording() }) { Text(t(R.string.cancel)) }
                        }
                    } else {
                        OutlinedTextField(
                            value = messageText,
                            onValueChange = { messageText = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text(t(R.string.message_placeholder)) },
                            minLines = 1,
                            maxLines = 8
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    if (messageText.isBlank() && recordLocked) {
                        Button(onClick = { stopAndSendRecording() }) { Text(t(R.string.send)) }
                    } else if (messageText.isBlank()) {
                        // WhatsApp-style: hold to record, let go to send, slide left to cancel, slide up to lock.
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isRecording) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.primary
                                )
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown()
                                        if (!hasMicPermission(context)) {
                                            micPermission.launch(Manifest.permission.RECORD_AUDIO)
                                            return@awaitEachGesture
                                        }
                                        if (!startRecording()) return@awaitEachGesture
                                        recordWillCancel = false
                                        recordLocked = false
                                        var locked = false
                                        var dragX = 0f
                                        var dragY = 0f
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (change.changedToUp()) break
                                            val delta = change.positionChange()
                                            dragX += delta.x
                                            dragY += delta.y
                                            recordWillCancel = dragX < -CANCEL_SLIDE_PX
                                            change.consume()
                                            // Slid up: keep recording after the finger lifts (WhatsApp's lock).
                                            if (dragY < -LOCK_SLIDE_PX && !recordWillCancel) {
                                                locked = true
                                                break
                                            }
                                        }
                                        if (locked) {
                                            recordLocked = true
                                            return@awaitEachGesture
                                        }
                                        if (recordWillCancel) cancelRecording() else stopAndSendRecording()
                                        recordWillCancel = false
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            MicIcon(
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        Button(
                            enabled = !isSending && !isLoading,
                            onClick = {
                                val textToSend = messageText.trim()
                                scope.launch {
                                    val epoch = chatEpoch()
                                    if (epoch == null) {
                                        errorMessage = notReadyMessage(); needsNewKey = true
                                    } else {
                                        runSend(t(R.string.send_failed), onSuccess = { messageText = "" }) {
                                            val ciphertext = E2ee.encryptText(conversationId, epoch, textToSend)
                                            ApiClient.service.sendMessage(
                                                conversationId,
                                                SendMessageRequest(body = "", encrypted = true, ciphertext = ciphertext, keyEpoch = epoch)
                                            )
                                        }
                                    }
                                }
                            }
                        ) {
                            Text(t(R.string.send))
                        }
                    }
                }
                } else {
                    Text(
                        text = t(R.string.chat_readonly),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }
        }
    }

    if (showDisappearing) {
        DisappearingDialog(
            current = conversationInfo?.disappearSeconds ?: 0,
            onPick = { seconds -> setDisappearing(seconds) },
            onDismiss = { showDisappearing = false }
        )
    }

    pendingConfirm?.let { action ->
        ChatConfirmDialog(
            action = action,
            name = otherName ?: "",
            onConfirm = {
                pendingConfirm = null
                runConfirmed(action)
            },
            onDismiss = { pendingConfirm = null }
        )
    }

    pendingDelete?.let { ids ->
        val chosen = messages.filter { it.id in ids }
        // "For everyone" only works on messages you sent that aren't already unsent.
        val canDeleteForEveryone = chosen.isNotEmpty() &&
            chosen.all { it.senderUsername == currentUsername && !it.isDeleted }
        DeleteMessagesDialog(
            count = ids.size,
            canDeleteForEveryone = canDeleteForEveryone,
            onForMe = {
                pendingDelete = null
                deleteMessages(ids, forEveryone = false)
            },
            onForEveryone = {
                pendingDelete = null
                deleteMessages(ids, forEveryone = true)
            },
            onDismiss = { pendingDelete = null }
        )
    }

    if (showStyleSheet) {
        RoomStyleSheet(
            style = roomStyle,
            onChange = { updated ->
                roomStyle = updated
                RoomStyleStore.save(context, conversationId, updated)
            },
            onDismiss = { showStyleSheet = false }
        )
    }

    if (showEventPicker) {
        EventPickerSheet(
            onPick = { event ->
                showEventPicker = false
                sendPayload(
                    "event",
                    SealedPayload(
                        type = "event",
                        event = ChatEventSummary(
                            id = event.id,
                            title = event.title,
                            startsAt = event.startsAt,
                            location = event.location,
                            community = event.communityName,
                            cancelled = event.status == "cancelled"
                        )
                    ),
                    t(R.string.share_event_failed)
                )
            },
            onDismiss = { showEventPicker = false }
        )
    }

    if (showPollDialog) {
        PollDialog(
            onSend = { question, options, allowsMultiple ->
                showPollDialog = false
                sendPayload(
                    "poll",
                    SealedPayload(
                        type = "poll",
                        pollId = UUID.randomUUID().toString(),
                        question = question,
                        options = options,
                        allowsMultiple = allowsMultiple
                    ),
                    t(R.string.poll_failed)
                )
            },
            onDismiss = { showPollDialog = false }
        )
    }
}

/** Keeps this viewer's own votes when a fresh poll arrives over the socket (which carries no "mine"). */
private fun keepMyVotes(previous: ChatPoll?, fresh: ChatPoll): ChatPoll =
    fresh.copy(
        options = fresh.options.map { option ->
            option.copy(mine = previous?.options?.firstOrNull { it.id == option.id }?.mine == true)
        }
    )

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageItem,
    isMine: Boolean,
    onPollOption: (Int) -> Unit,
    onCopy: (String) -> Unit = {},
    onReply: (MessageItem) -> Unit = {},
    onDelete: (MessageItem) -> Unit = {},
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onStartSelect: () -> Unit = {},
    starred: Boolean = false,
    onToggleStar: () -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }
    val sealed = message.decrypted
    Box {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
        ) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onToggleSelect() })
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isMine) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .widthIn(max = 280.dp)
                    .combinedClickable(
                        onClick = { if (selectionMode) onToggleSelect() },
                        onLongClick = { if (selectionMode) onToggleSelect() else showMenu = true }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    when {
                        message.isDeleted -> Text(
                            text = t(R.string.message_deleted),
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        sealed != null && sealed.type == "photo" -> Column {
                            EncryptedPhotoBubble(absoluteMediaUrl(message.mediaUrl), sealed.key)
                            if (sealed.text.isNotBlank()) Text(text = sealed.text)
                        }
                        sealed != null && sealed.type == "voice" -> EncryptedVoiceBubble(
                            url = absoluteMediaUrl(message.mediaUrl),
                            keyB64 = sealed.key,
                            durationMs = sealed.durationMs ?: message.durationMs
                        )
                        sealed != null && sealed.type == "file" -> EncryptedFileBubble(
                            name = sealed.name.ifBlank { message.fileName ?: "" },
                            url = absoluteMediaUrl(message.mediaUrl),
                            keyB64 = sealed.key,
                            mime = sealed.mime
                        )
                        sealed != null && sealed.type == "location" -> LocationBubble(sealed.latitude, sealed.longitude)
                        sealed != null && sealed.type == "event" && sealed.event != null -> EventBubble(sealed.event)
                        message.kind == "photo" -> Column {
                            PhotoBubble(absoluteMediaUrl(message.mediaUrl))
                            if (message.body.isNotBlank()) {
                                Text(text = message.body)
                            }
                        }
                        message.kind == "voice" -> VoiceBubble(
                            url = absoluteMediaUrl(message.mediaUrl),
                            durationMs = message.durationMs
                        )
                        message.kind == "file" -> Column {
                            FileBubble(
                                name = message.fileName ?: message.body,
                                url = absoluteMediaUrl(message.mediaUrl)
                            )
                        }
                        message.kind == "location" -> LocationBubble(message.latitude, message.longitude)
                        message.kind == "event" -> Column {
                            message.sharedEvent?.let { EventBubble(it) }
                            if (message.body.isNotBlank()) {
                                Text(text = message.body)
                            }
                        }
                        message.kind == "poll" && message.poll != null -> PollBubble(
                            poll = message.poll,
                            onOption = onPollOption
                        )
                        else -> Text(
                            text = message.body,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    if (isMine) {
                        Spacer(modifier = Modifier.width(6.dp))
                        // WhatsApp-style: one grey tick sent, two grey delivered, two blue read.
                        val read = message.status == "read"
                        val delivered = read || message.status == "delivered"
                        Text(
                            text = if (delivered) "✓✓" else "✓",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (read) ReadTickColor else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.align(Alignment.Bottom)
                        )
                    }
                }
            }
        }
        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false }
        ) {
            DropdownMenuItem(
                text = { Text(t(R.string.copy_text)) },
                onClick = {
                    showMenu = false
                    onCopy(message.body)
                }
            )
            DropdownMenuItem(
                text = { Text(t(R.string.reply)) },
                onClick = {
                    showMenu = false
                    onReply(message)
                }
            )
            DropdownMenuItem(
                text = { Text(if (starred) t(R.string.unstar_message) else t(R.string.star_message)) },
                onClick = {
                    showMenu = false
                    onToggleStar()
                }
            )
            DropdownMenuItem(
                text = { Text(t(R.string.chat_select_message)) },
                onClick = {
                    showMenu = false
                    onStartSelect()
                }
            )
            DropdownMenuItem(
                text = { Text(t(R.string.delete)) },
                onClick = {
                    showMenu = false
                    onDelete(message)
                }
            )
        }
    }
}

/** Marks the conversation read on the server. Best-effort: failures are logged, never shown. */
/** Turns an encrypted message into readable text on this phone. Other messages are returned as they are. */
private fun revealMessage(conversationId: Int, message: MessageItem): MessageItem {
    if (!message.encrypted) return message
    val unreadable = "🔒 Can't open this message on this phone"
    val epoch = message.keyEpoch ?: return message.copy(body = unreadable)
    // Plain text messages are sealed directly. Everything else carries a structured payload.
    if (message.kind == "text") {
        return message.copy(body = E2ee.decryptText(conversationId, epoch, message.ciphertext) ?: unreadable)
    }
    val payload = E2ee.openPayload(conversationId, epoch, message.ciphertext)
        ?: return message.copy(body = unreadable)
    return message.copy(body = payload.text, decrypted = payload)
}

/** Blue used for the "read" double tick, as in WhatsApp. */
private val ReadTickColor = Color(0xFF34B7F1)

/** Shown at the top of every chat, like WhatsApp's notice that messages are end-to-end encrypted. */
@Composable
private fun EncryptionNotice() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFFFF3C4)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text("🔒", fontSize = 14.sp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = t(R.string.e2ee_banner),
                fontSize = 12.sp,
                color = Color(0xFF5F5A3E)
            )
        }
    }
}

/** Read at use time, so it follows the language the user chose. */
private fun notReadyMessage(): String = t(R.string.not_ready)


private suspend fun markAsRead(conversationId: Int) {
    try {
        val response = ApiClient.service.markConversationRead(conversationId)
        if (!response.isSuccessful) {
            Log.w(TAG, "mark-read failed for conversation $conversationId: HTTP ${response.code()}")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "mark-read error for conversation $conversationId", e)
    }
}

/**
 * Opens one live connection to /ws/chat/{conversationId}/ using a fresh one-use ticket.
 * Calls [onEvent] for every pushed event and returns the close code once the connection ends
 * (or -1 if it could not be opened). Cancelling the caller closes the socket.
 */
private suspend fun openLiveConnection(
    conversationId: Int,
    onEvent: (ChatSocketEvent) -> Unit
): Int {
    val ticket = try {
        ApiClient.service.getWebSocketTicket().body()?.ticket
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not get WebSocket ticket", e)
        null
    }
    if (ticket.isNullOrBlank()) return -1

    val request = Request.Builder()
        .url("${ApiClient.WS_BASE_URL}chat/$conversationId/?ticket=$ticket")
        .header("Origin", ApiClient.ORIGIN)
        .build()

    return suspendCancellableCoroutine { continuation ->
        val finished = AtomicBoolean(false)
        fun finish(code: Int) {
            if (finished.compareAndSet(false, true)) continuation.resume(code)
        }

        val socket = ApiClient.httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val event = try {
                    gson.fromJson(text, ChatSocketEvent::class.java)
                } catch (e: Exception) {
                    Log.w(TAG, "Ignoring unreadable socket event", e)
                    null
                } ?: return
                onEvent(event)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
                finish(code)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "Live connection failed for conversation $conversationId (HTTP ${response?.code})", t)
                // A refused handshake has an HTTP response; a network drop does not.
                finish(response?.code ?: -1)
            }
        })

        continuation.invokeOnCancellation {
            socket.cancel()
            finished.set(true)
        }
    }
}
