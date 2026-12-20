package com.example.commonground

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import com.example.commonground.data.local.ForwardDraft
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.example.commonground.data.remote.model.ReactionRequest
import com.example.commonground.data.remote.model.MessageReactions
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import com.example.commonground.ui.theme.appIsDark
import com.example.commonground.ui.theme.DarkReadTick
import com.example.commonground.ui.theme.LightReadTick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.commonground.calls.CallManager
import com.example.commonground.calls.GroupCallBanner
import com.example.commonground.calls.GroupCallManager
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
import com.example.commonground.e2ee.ReplyRef
import com.example.commonground.data.local.ChatOutbox
import com.example.commonground.data.remote.model.RemoveMemberRequest
import com.example.commonground.core.AppVisibility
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
import com.example.commonground.presence.PresenceTracker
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
                else -> t(R.string.slide_to_cancel_lock)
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
    onBack: () -> Unit,
    onOpenConversation: (Int, String) -> Unit = { _, _ -> }
) {
    var messages by remember { mutableStateOf<List<MessageItem>>(emptyList()) }
    var messageText by remember { mutableStateOf("") }
    // A message forwarded here waits in the composer; the user still taps Send.
    LaunchedEffect(conversationId) {
        ForwardDraft.take(conversationId)?.let { messageText = it }
    }
    var forwarding by remember { mutableStateOf<MessageItem?>(null) }
    var infoMessage by remember { mutableStateOf<MessageItem?>(null) }
    val chatContext = androidx.compose.ui.platform.LocalContext.current
    var chatSearchOn by remember { mutableStateOf(false) }
    var chatSearch by remember { mutableStateOf("") }
    var showMedia by remember { mutableStateOf(false) }
    var showContact by remember { mutableStateOf(false) }
    // A direct chat's devices changed since last time (a new phone): offer to verify the security code.
    var securityChanged by remember { mutableStateOf(false) }
    var showSafetyCode by remember { mutableStateOf(false) }
    if (showSafetyCode) {
        com.example.commonground.e2ee.SafetyCodeDialog(
            conversationId = conversationId,
            name = contactName,
            onDismiss = {
                showSafetyCode = false
                securityChanged = E2ee.securityCodeChanged(conversationId)
            }
        )
    }
    var muted by remember { mutableStateOf(com.example.commonground.data.local.MuteStore.isMuted(chatContext, conversationId)) }
    if (showContact) {
        ContactCardDialog(conversationId = conversationId, fallbackName = contactName, onDismiss = { showContact = false })
    }
    if (showMedia) {
        MediaDialog(messages = messages, onDismiss = { showMedia = false })
    }
    infoMessage?.let { message ->
        MessageInfoDialog(message = message, onDismiss = { infoMessage = null })
    }
    val forwardScope = rememberCoroutineScope()
    forwarding?.let { message ->
        ForwardDialog(
            currentId = conversationId,
            onDismiss = { forwarding = null },
            onPick = { target ->
                forwarding = null
                if (MediaForward.canForward(message)) {
                    // Media is sent to the chosen chat straight away; the user stays here.
                    forwardScope.launch {
                        val sent = MediaForward.forward(message, target.id)
                        android.widget.Toast.makeText(
                            chatContext,
                            t(if (sent) R.string.forward_media_done else R.string.forward_media_failed),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    ForwardDraft.set(target.id, ForwardDraft.textOf(message))
                    onOpenConversation(target.id, target.displayTitle.ifBlank { target.title.orEmpty() })
                }
            }
        )
    }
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
    // Message box and send button, as the user styled them for this chat.
    val composerBox = roomStyle.boxColor?.let { Color(it) } ?: if (appIsDark()) com.example.commonground.ui.theme.DarkSurface else Color.White
    val composerShape = composerBoxShape(roomStyle.boxShape)
    val sendColor = roomStyle.sendColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    val sendShape = sendButtonShape(roomStyle.sendShape)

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
    // Fraction (0..1) of a photo, file or voice note going up; null when nothing is uploading.
    var uploadProgress by remember { mutableStateOf<Float?>(null) }
    // Messages arrived while the app was in the background: marked read once it is on screen again.
    var pendingRead by remember { mutableStateOf(false) }
    // Text messages still on their way to the server (shown with a clock, or "not sent").
    val outbox by ChatOutbox.items.collectAsState()
    val pendingHere = outbox.filter { it.conversationId == conversationId }
    val appVisible by AppVisibility.visible.collectAsState()
    LaunchedEffect(appVisible, pendingRead) {
        if (appVisible && pendingRead) {
            pendingRead = false
            markAsRead(conversationId)
        }
    }
    var liveSocket by remember { mutableStateOf<WebSocket?>(null) }
    var lastTypingSentAt by remember { mutableStateOf(0L) }
    val presenceMap by PresenceTracker.people.collectAsState()
    var replyingToMessage by remember { mutableStateOf<MessageItem?>(null) }
    val clipboardManager = LocalClipboardManager.current

    // Chat details (type, members, disappearing setting) and the management menu.
    var conversationInfo by remember { mutableStateOf<Conversation?>(null) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var groupPanel by remember { mutableStateOf<GroupPanel?>(null) }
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
            messages = withoutReplays(messages + revealed)
            // Stored as the server sent it: encrypted text is never written to disk opened.
            MessageLocalStore.appendMessage(context, conversationId, newMessage)
        }
    }

    // A message that finished sending from the outbox is shown straight away.
    LaunchedEffect(conversationId) {
        ChatOutbox.sent.collect { sent -> if (sent.conversation == conversationId) addMessage(sent) }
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
                uploadProgress = 0f
                try {
                    uploadEncryptedMedia(conversationId, kind, sealed, epoch, blob) { uploadProgress = it }
                } finally {
                    uploadProgress = null
                }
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

    // A video chosen to send: the trim dialog asks which part, then it is re-encoded and sent.
    var pendingVideo by remember { mutableStateOf<Pair<Uri, Long>?>(null) }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val length = withContext(Dispatchers.IO) { chatVideoLengthMs(context, uri) }
                if (length <= 0L) errorMessage = t(R.string.video_failed) else pendingVideo = uri to length
            }
        }
    }
    pendingVideo?.let { (uri, length) ->
        VideoTrimDialog(
            durationMs = length,
            onDismiss = { pendingVideo = null },
            onSend = { startMs, endMs ->
                pendingVideo = null
                scope.launch {
                    val bytes = clipVideoForChat(context, uri, startMs, endMs, MAX_CHAT_FILE_BYTES.toLong()) { uploadProgress = it }
                    uploadProgress = null
                    if (bytes == null) {
                        errorMessage = t(R.string.video_failed)
                    } else {
                        sendMedia("video", bytes, SealedPayload(type = "video", mime = "video/mp4", durationMs = (endMs - startMs).toInt()))
                    }
                }
            }
        )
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
    fun reactToMessage(message: MessageItem, emoji: String) {
        // Tapping the emoji you already chose takes it back.
        val next = if (message.reactions?.mine == emoji) "" else emoji
        scope.launch {
            try {
                val response = ApiClient.service.reactToMessage(conversationId, message.id, ReactionRequest(next))
                if (response.isSuccessful) {
                    response.body()?.let { updated ->
                        messages = messages.map { if (it.id == message.id) it.copy(reactions = updated) else it }
                    }
                } else {
                    errorMessage = "${t(R.string.reaction_failed)} ${t(R.string.http_error, response.code())}"
                }
            } catch (e: Exception) {
                errorMessage = t(R.string.reaction_failed)
            }
        }
    }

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
    val myRole = conversationInfo?.members?.firstOrNull { it.user?.username == currentUsername }?.role
    val isOwner = myRole == "owner"
    val canManageGroup = myRole == "owner" || myRole == "admin"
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
    LaunchedEffect(pendingHere.size) {
        if (pendingHere.isNotEmpty()) {
            // Wait for the list to lay out the new item, then show it.
            delay(50)
            val last = listState.layoutInfo.totalItemsCount - 1
            if (last >= 0) listState.animateScrollToItem(last)
        }
    }

    // Load the history, and mark it read once it is on screen.
    LaunchedEffect(conversationId, loadAttempt) {
        val cached = MessageLocalStore.loadMessages(context, conversationId)
        if (cached.isNotEmpty()) {
            messages = withoutReplays(withContext(Dispatchers.Default) { cached.map { revealMessage(conversationId, it) } })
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
                // Someone left the group: a new chat key keeps them out of what comes next.
                if (it.conversationType == "group") {
                    E2ee.rotateIfMembersLeft(conversationId, it.members.mapNotNull { member -> member.user?.id }.toSet())
                }
            }
            securityChanged = E2ee.securityCodeChanged(conversationId)
            val response = ApiClient.service.getMessages(conversationId)
            if (response.isSuccessful) {
                // The server sends the newest messages; older ones this phone kept are merged in.
                val merged = MessageLocalStore.mergeWithServer(cached, response.body() ?: emptyList())
                messages = withoutReplays(withContext(Dispatchers.Default) { merged.map { revealMessage(conversationId, it) } })
                MessageLocalStore.saveMessages(context, conversationId, merged)
                if (AppVisibility.isVisible) markAsRead(conversationId) else pendingRead = true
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
    // Tell the other person we are typing (throttled), and that we stopped after 3 seconds of no typing.
    LaunchedEffect(messageText) {
        val socket = liveSocket ?: return@LaunchedEffect
        if (messageText.isBlank()) {
            socket.send("""{"type":"typing","is_typing":false}""")
            lastTypingSentAt = 0L
            return@LaunchedEffect
        }
        val now = System.currentTimeMillis()
        if (now - lastTypingSentAt > 2_500L) {
            socket.send("""{"type":"typing","is_typing":true}""")
            lastTypingSentAt = now
        }
        delay(3_000L)
        socket.send("""{"type":"typing","is_typing":false}""")
        lastTypingSentAt = 0L
    }

    // Keep a live connection open for as long as the screen is shown.
    LaunchedEffect(conversationId) {
        var typingClear: kotlinx.coroutines.Job? = null
        // After a dropped connection, the history is fetched again so missed messages appear.
        val dropped = java.util.concurrent.atomic.AtomicBoolean(false)
        val backoff = com.example.commonground.core.network.Backoff()
        while (true) {
            val openedAt = System.currentTimeMillis()
            val closeCode = openLiveConnection(
                conversationId,
                onSocket = { socket ->
                    liveSocket = socket
                    if (socket != null && dropped.getAndSet(false)) {
                        loadAttempt++
                        ChatOutbox.retryFailed(context, conversationId)
                    }
                }
            ) { event ->
                val incoming = event.message
                if (event.type == "message.created" && incoming != null) {
                    launch {
                        // Our own sends are added straight away; the echo is skipped here.
                        addMessage(incoming)
                        if (incoming.senderUsername != currentUsername) {
                            // Only mark read while the user can see the chat.
                            if (AppVisibility.isVisible) markAsRead(conversationId) else pendingRead = true
                        }
                    }
                } else if (event.type == "typing") {
                    if (event.username != null && event.username != currentUsername) {
                        typingClear?.cancel()
                        if (event.isTyping == false) {
                            typingUser = null
                        } else {
                            typingUser = event.username
                            // Clear the label if no further "typing" event arrives.
                            typingClear = launch {
                                delay(4000)
                                typingUser = null
                            }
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
                } else if (event.type == "message.reactions") {
                    // Someone reacted to a message: refresh the counts, keeping this viewer's own emoji.
                    val messageId = event.messageId
                    val fresh = event.reactions
                    if (messageId != null && fresh != null) {
                        launch {
                            messages = messages.map {
                                if (it.id == messageId) it.copy(reactions = MessageReactions(mine = it.reactions?.mine, counts = fresh.counts)) else it
                            }
                        }
                    }
                } else if (event.type == "message.deleted") {
                    // Someone deleted a message for everyone: show it as deleted here too.
                    val messageId = event.messageId
                    if (messageId != null) {
                        launch {
                            messages = messages.map {
                                if (it.id == messageId) it.copy(isDeleted = true, body = "", mediaUrl = null) else it
                            }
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
            dropped.set(true)
            delay(backoff.nextDelay(System.currentTimeMillis() - openedAt))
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
                    title = {
                        if (chatSearchOn) {
                            ChatSearchField(
                                query = chatSearch,
                                onQuery = { chatSearch = it },
                                onClose = {
                                    chatSearchOn = false
                                    chatSearch = ""
                                }
                            )
                        } else Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable(enabled = isGroup) { groupPanel = GroupPanel.INFO }
                        ) {
                            UserAvatar(
                                initials = contactName.take(1).uppercase(),
                                photoPath = if (isGroup) null else conversationInfo?.members
                                    ?.firstOrNull { it.user?.username.equals(contactName, ignoreCase = true) }
                                    ?.user?.avatarUrl,
                                size = 36.dp
                            )
                            Spacer(Modifier.width(10.dp))
                        Column {
                            Text(contactName)
                            // Usernames are case-insensitive here: the title may be capitalised differently.
                            val presence = presenceMap.entries
                                .firstOrNull { it.key.equals(contactName, ignoreCase = true) }?.value
                            val subtitle = when {
                                presence?.status == "online" -> t(R.string.presence_online)
                                presence?.lastSeen != null -> t(R.string.presence_last_seen, formatChatTime(presence.lastSeen))
                                else -> null
                            }
                            if (subtitle != null) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = t(R.string.back),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    actions = {
                        if (!isGroup) {
                            IconButton(onClick = { CallManager.requestStart(conversationId, video = false) }) {
                                Icon(Icons.Filled.Call, contentDescription = t(R.string.call), tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        IconButton(onClick = { CallManager.requestStart(conversationId, video = true) }) {
                            Icon(Icons.Filled.Videocam, contentDescription = t(R.string.video), tint = MaterialTheme.colorScheme.onSurface)
                        }
                        if (!isGroup) {
                            IconButton(onClick = { showStyleSheet = true }) {
                                Icon(Icons.Filled.Palette, contentDescription = t(R.string.style), tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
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
                                muted = muted,
                                onSearch = { chatSearchOn = true },
                                onMedia = { showMedia = true },
                                onMute = { muted = com.example.commonground.data.local.MuteStore.toggle(chatContext, conversationId) },
                                onViewContact = { showContact = true },
                                onDisappearing = { showDisappearing = true },
                                onExport = { exportChat(context, contactName, messages) },
                                onShortcut = { addChatShortcut(context, conversationId, contactName) },
                                onVoiceChat = { GroupCallManager.requestJoin(conversationId) },
                                onReport = { groupPanel = GroupPanel.REPORT },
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
                if (isGroup) GroupCallBanner(conversationId)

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

                    messages.isEmpty() && pendingHere.isEmpty() -> Box(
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
                            .filter { chatSearch.isBlank() || messageSearchText(it).contains(chatSearch, ignoreCase = true) }
                            .map { withPollState(messages, it, currentUsername) }
                        items(visible, key = { it.id }) { message ->
                            MessageBubble(
                                message = message,
                                isMine = message.senderUsername == currentUsername,
                                onPollOption = { optionId -> votePoll(message, optionId) },
                                onReact = { emoji -> reactToMessage(message, emoji) },
                                onForward = { forwarding = it },
                                onInfo = { infoMessage = it },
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
                        items(pendingHere, key = { "pending-" + it.localId }) { pending ->
                            PendingBubble(
                                pending = pending,
                                onRetry = { ChatOutbox.retry(context, pending.localId) },
                                onDiscard = { ChatOutbox.discard(pending.localId) }
                            )
                        }
                    }
                }

                if (securityChanged && conversationInfo?.conversationType == "direct") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .clickable { showSafetyCode = true }
                    ) {
                        Text(
                            text = t(R.string.security_code_changed_notice, contactName),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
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
                                    text = replyingToMessage?.let { replyPreviewOf(it) } ?: "",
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

                uploadProgress?.let { progress ->
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }

                // @mentions: while typing "@name" in a group, offer the members to tag.
                if (canPost && isGroup) {
                    val mentionQuery = activeMentionQuery(messageText)
                    if (mentionQuery != null) {
                        MentionSuggestions(
                            candidates = mentionCandidates(
                                conversationInfo?.members?.mapNotNull { it.user }.orEmpty(),
                                currentUsername,
                                mentionQuery
                            ),
                            onPick = { user -> messageText = insertMention(messageText, user.username) }
                        )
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
                                text = { Text(t(R.string.video)) },
                                onClick = {
                                    showAttachMenu = false
                                    videoPicker.launch("video/*")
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
                        TextField(
                            value = messageText,
                            onValueChange = { messageText = it },
                            modifier = Modifier.weight(1f),
                            shape = composerShape,
                            placeholder = { Text(t(R.string.message_placeholder)) },
                            minLines = 1,
                            maxLines = 8,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = composerBox,
                                unfocusedContainerColor = composerBox,
                                disabledContainerColor = composerBox,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                                focusedTextColor = readableOn(composerBox),
                                unfocusedTextColor = readableOn(composerBox),
                                cursorColor = readableOn(composerBox)
                            )
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    if (messageText.isBlank() && recordLocked) {
                        SendFab(enabled = true, onClick = { stopAndSendRecording() }, color = sendColor, shape = sendShape)
                    } else if (messageText.isBlank()) {
                        // WhatsApp-style: hold to record, let go to send, slide left to cancel, slide up to lock.
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(sendShape)
                                .background(
                                    if (isRecording) MaterialTheme.colorScheme.error
                                    else sendColor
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
                                tint = readableOn(sendColor),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        SendFab(
                            enabled = !isSending && !isLoading,
                            color = sendColor,
                            shape = sendShape,
                            onClick = {
                                val textToSend = messageText.trim()
                                scope.launch {
                                    val epoch = chatEpoch()
                                    if (epoch == null) {
                                        errorMessage = notReadyMessage(); needsNewKey = true
                                    } else {
                                        // The message shows at once and keeps sending if the chat is left.
                                        val replyRef = replyingToMessage?.let { replyRefOf(it) }
                                        ChatOutbox.send(context, conversationId, textToSend, replyRef)
                                        messageText = ""
                                        replyingToMessage = null
                                        errorMessage = ""
                                    }
                                }
                            }
                        )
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

    when (groupPanel) {
        GroupPanel.INFO -> GroupInfoSheet(
            title = contactName,
            members = conversationInfo?.members ?: emptyList(),
            canManage = canManageGroup,
            mutedUntil = conversationInfo?.myMutedUntil,
            onOpen = { groupPanel = it },
            onTheme = {
                groupPanel = null
                showStyleSheet = true
            },
            onDismiss = { groupPanel = null },
            onRemove = { member ->
                val userId = member.user?.id
                if (userId != null) {
                    scope.launch {
                        try {
                            val response = ApiClient.account.removeGroupMember(conversationId, RemoveMemberRequest(userId))
                            if (response.isSuccessful) {
                                val updated = ApiClient.service.getConversation(conversationId).body()
                                if (updated != null) conversationInfo = updated
                                // The removed person must not read what comes next: start a new chat key.
                                E2ee.startNewChatKey(conversationId)
                                E2ee.rememberMembers(
                                    conversationId,
                                    (updated?.members ?: emptyList()).mapNotNull { it.user?.id }.toSet()
                                )
                            } else {
                                errorMessage = serverReason(response.errorBody(), t(R.string.remove_member_failed))
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errorMessage = t(R.string.remove_member_failed)
                        }
                    }
                }
            }
        )
        GroupPanel.ADD_MEMBERS -> AddMembersDialog(
            conversationId = conversationId,
            existingUserIds = conversationInfo?.members?.mapNotNull { it.user?.id }?.toSet() ?: emptySet(),
            onAdded = {
                groupPanel = null
                scope.launch { conversationInfo = ApiClient.service.getConversation(conversationId).body() ?: conversationInfo }
            },
            onDismiss = { groupPanel = null }
        )
        GroupPanel.INVITE -> InviteLinkDialog(conversationId, canManage = canManageGroup, onDismiss = { groupPanel = null })
        GroupPanel.MEDIA -> GroupMediaDialog(messages, onDismiss = { groupPanel = null })
        GroupPanel.SEARCH -> ChatSearchDialog(messages, onDismiss = { groupPanel = null })
        GroupPanel.MUTE -> MuteDialog(
            conversationId = conversationId,
            onChanged = { muted -> conversationInfo = conversationInfo?.copy(myMutedUntil = muted) },
            onDismiss = { groupPanel = null }
        )
        GroupPanel.REPORT -> ReportGroupDialog(conversationId, onDismiss = { groupPanel = null })
        null -> Unit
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

/** The text a chat search looks through: the opened text for encrypted messages, the body otherwise. */
private fun messageSearchText(message: MessageItem): String =
    message.body

/** The search box that replaces the chat title while searching. */
@Composable
private fun ChatSearchField(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = { onQuery(it.take(80)) },
        singleLine = true,
        placeholder = { Text(t(R.string.chat_search_hint)) },
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = t(R.string.close))
            }
        },
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
    )
}

/** Photos, videos, voice messages and files in this chat, newest first. */
@Composable
private fun MediaDialog(messages: List<MessageItem>, onDismiss: () -> Unit) {
    val media = messages.filter { !it.isDeleted && it.kind in listOf("photo", "video", "voice", "file") }.reversed()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.chat_media)) },
        text = {
            if (media.isEmpty()) {
                Text(t(R.string.media_empty))
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    media.forEach { item ->
                        val label = when (item.kind) {
                            "photo" -> t(R.string.photo)
                            "video" -> t(R.string.video)
                            "voice" -> t(R.string.media_voice)
                            else -> t(R.string.file)
                        }
                        Text(
                            text = "$label · ${sentLabel(item.createdAt)}",
                            fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.info_close)) } }
    )
}

/** Formats a message's send time, such as "19 Dec 2026, 01:20". */
private fun sentLabel(iso: String?): String = iso?.let {
    try {
        java.time.OffsetDateTime.parse(it).atZoneSameInstant(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))
    } catch (e: Exception) {
        ""
    }
}.orEmpty()

/** Message info: when the message was sent and how far it has got. */
@Composable
private fun MessageInfoDialog(message: MessageItem, onDismiss: () -> Unit) {
    val sent = message.createdAt?.let {
        try {
            java.time.OffsetDateTime.parse(it).atZoneSameInstant(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm"))
        } catch (e: Exception) {
            ""
        }
    }.orEmpty()
    val status = when (message.status) {
        "read" -> t(R.string.info_read, message.readCount)
        "delivered" -> t(R.string.info_delivered)
        else -> t(R.string.info_sent)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.message_info)) },
        text = {
            Column {
                if (sent.isNotBlank()) {
                    Text(t(R.string.info_sent_at), fontWeight = FontWeight.SemiBold)
                    Text(sent, modifier = Modifier.padding(bottom = 12.dp))
                }
                Text(t(R.string.info_status), fontWeight = FontWeight.SemiBold)
                Text(status)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.info_close)) } }
    )
}

/** Lists the other chats so the user can choose where a forwarded message goes. */
@Composable
private fun ForwardDialog(currentId: Int, onDismiss: () -> Unit, onPick: (Conversation) -> Unit) {
    var chats by remember { mutableStateOf<List<Conversation>?>(null) }
    LaunchedEffect(currentId) {
        chats = try {
            ApiClient.service.getConversations().body()?.results?.filter { it.id != currentId }.orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.forward_to)) },
        text = {
            val list = chats
            when {
                list == null -> CircularProgressIndicator()
                list.isEmpty() -> Text(t(R.string.forward_empty))
                else -> Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    list.forEach { chat ->
                        Text(
                            text = chat.displayTitle.ifBlank { chat.title.orEmpty() },
                            fontSize = 16.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(chat) }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageItem,
    isMine: Boolean,
    onPollOption: (Int) -> Unit,
    onReact: (String) -> Unit = {},
    onForward: (MessageItem) -> Unit = {},
    onInfo: (MessageItem) -> Unit = {},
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
    // A photo opened full screen (tap the bubble; long-press still opens the message menu).
    var viewingPhoto by remember { mutableStateOf(false) }
    var viewingVideo by remember { mutableStateOf(false) }
    val sealed = message.decrypted
    // Swipe right to reply (WhatsApp-style): the row follows the finger, and past the threshold it replies.
    var swipeX by remember(message.id) { mutableFloatStateOf(0f) }
    // Inline translation: shows the translation with a "Show original" toggle.
    val translateScope = rememberCoroutineScope()
    val context = LocalContext.current
    var translated by remember(message.id) { mutableStateOf<String?>(null) }
    var translating by remember(message.id) { mutableStateOf(false) }
    var showOriginal by remember(message.id) { mutableStateOf(false) }
    val shownBody = if (translated != null && !showOriginal) translated.orEmpty() else message.body
    val replyThreshold = with(LocalDensity.current) { 64.dp.toPx() }
    val swipeEnabled = !selectionMode && !message.isDeleted
    Box {
        if (swipeX > 2f) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Reply,
                contentDescription = t(R.string.reply),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
                    .alpha((swipeX / replyThreshold).coerceIn(0f, 1f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(swipeX.roundToInt(), 0) }
                .then(
                    if (swipeEnabled) {
                        Modifier.pointerInput(message.id) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (swipeX >= replyThreshold) onReply(message)
                                    swipeX = 0f
                                },
                                onDragCancel = { swipeX = 0f },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    swipeX = (swipeX + amount).coerceIn(0f, replyThreshold * 1.3f)
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                ),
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
              Column {
                if (!message.isDeleted) sealed?.replyTo?.let { ReplyQuote(it) }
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
                            Box(modifier = Modifier.clickable { if (selectionMode) onToggleSelect() else viewingPhoto = true }) {
                                EncryptedPhotoBubble(absoluteMediaUrl(message.mediaUrl), sealed.key)
                            }
                            if (viewingPhoto) FullPhotoDialog(absoluteMediaUrl(message.mediaUrl), sealed.key) { viewingPhoto = false }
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
                        // Encrypted video: no still frame (the server only holds ciphertext), so a dark square.
                        sealed != null && sealed.type == "video" -> Column {
                            VideoBubble(thumbUrl = null) { if (selectionMode) onToggleSelect() else viewingVideo = true }
                            if (viewingVideo) VideoPlayerDialog(absoluteMediaUrl(message.mediaUrl), sealed.key) { viewingVideo = false }
                            if (sealed.text.isNotBlank()) Text(text = sealed.text)
                        }
                        message.kind == "video" -> Column {
                            VideoBubble(thumbUrl = absoluteMediaUrl(message.thumbUrl)) { if (selectionMode) onToggleSelect() else viewingVideo = true }
                            if (viewingVideo) VideoPlayerDialog(absoluteMediaUrl(message.mediaUrl), null) { viewingVideo = false }
                            if (message.body.isNotBlank()) Text(text = message.body)
                        }
                        message.kind == "photo" -> Column {
                            // The server's smaller preview when it has one; the full picture opens on tap.
                            Box(modifier = Modifier.clickable { if (selectionMode) onToggleSelect() else viewingPhoto = true }) {
                                PhotoBubble(absoluteMediaUrl(message.thumbUrl ?: message.mediaUrl))
                            }
                            if (viewingPhoto) FullPhotoDialog(absoluteMediaUrl(message.mediaUrl), null) { viewingPhoto = false }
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
                            text = mentionAnnotated(
                                shownBody,
                                if (isMine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                            ),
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
                            color = if (read) readTickColor else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.align(Alignment.Bottom)
                        )
                    }
                }
                if (translating) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(t(R.string.translating), fontSize = 11.sp)
                    }
                }
                if (translated != null) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(t(R.string.translated_tag), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (showOriginal) t(R.string.translate_show_translation) else t(R.string.translate_show_original),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { showOriginal = !showOriginal }
                        )
                    }
                }
                // A web link in a text message gets a preview card (fetched on this phone).
                if (!message.isDeleted && message.kind == "text") {
                    firstLinkIn(message.body)?.let { link ->
                        Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                            LinkPreviewCard(
                                url = link,
                                contentColor = if (isMine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
              }
            }
        }
        // Reaction chips sit on the bottom edge of the bubble, as in WhatsApp.
        message.reactions?.takeIf { it.counts.isNotEmpty() }?.let { reactions ->
            Surface(
                modifier = Modifier
                    .align(if (isMine) Alignment.BottomEnd else Alignment.BottomStart)
                    .padding(horizontal = 8.dp),
                shape = RoundedCornerShape(12.dp),
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Text(
                    text = reactions.counts.joinToString(" ") { if (it.count > 1) "${it.emoji}${it.count}" else it.emoji },
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false }
        ) {
            // Quick reactions, like WhatsApp's bar at the top of the message menu.
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listOf("👍", "❤️", "😂", "😮", "😢", "🙏").forEach { emoji ->
                    Text(
                        text = emoji,
                        fontSize = 24.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (message.reactions?.mine == emoji) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                            )
                            .clickable {
                                showMenu = false
                                onReact(emoji)
                            }
                            .padding(6.dp)
                    )
                }
            }
            HorizontalDivider()
            if (isMine) {
                DropdownMenuItem(
                    text = { Text(t(R.string.message_info)) },
                    onClick = {
                        showMenu = false
                        onInfo(message)
                    }
                )
            }
            if (ForwardDraft.textOf(message).isNotBlank()) {
                DropdownMenuItem(
                    text = { Text(t(R.string.forward_message)) },
                    onClick = {
                        showMenu = false
                        onForward(message)
                    }
                )
            }
            if (message.kind == "text" && !message.isDeleted && message.body.isNotBlank()) {
                DropdownMenuItem(
                    text = { Text(if (translated != null) t(R.string.translate_again) else t(R.string.translate_action)) },
                    onClick = {
                        showMenu = false
                        if (!translating) {
                            translating = true
                            translateScope.launch {
                                when (val result = MessageTranslator.translate(message.body)) {
                                    is MessageTranslator.Result.Done -> {
                                        translated = result.text
                                        showOriginal = false
                                    }
                                    MessageTranslator.Result.Unsupported ->
                                        android.widget.Toast.makeText(context, t(R.string.translate_unsupported), android.widget.Toast.LENGTH_SHORT).show()
                                    MessageTranslator.Result.Failed ->
                                        android.widget.Toast.makeText(context, t(R.string.translate_failed), android.widget.Toast.LENGTH_LONG).show()
                                }
                                translating = false
                            }
                        }
                    }
                )
            }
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
/**
 * Turns an encrypted message into readable text on this phone. Other messages are returned as they are.
 * A message whose sealed sender isn't the sender the server reports is replaced by a warning.
 */
private fun revealMessage(conversationId: Int, message: MessageItem): MessageItem {
    if (!message.encrypted) return message
    val unreadable = t(R.string.message_unreadable_here)
    val epoch = message.keyEpoch ?: return message.copy(body = unreadable)
    if (message.kind == "text") {
        val (text, payload) = E2ee.openText(conversationId, epoch, message.ciphertext)
            ?: return message.copy(body = unreadable)
        if (payload != null && !senderMatches(payload, message)) {
            return message.copy(body = t(R.string.message_sender_mismatch))
        }
        return message.copy(body = text, decrypted = payload)
    }
    // Everything else carries a structured payload.
    val payload = E2ee.openPayload(conversationId, epoch, message.ciphertext)
        ?: return message.copy(body = unreadable)
    if (!senderMatches(payload, message)) return message.copy(body = t(R.string.message_sender_mismatch))
    return message.copy(body = payload.text, decrypted = payload)
}

/** Messages sealed before sender binding have no sender id; newer ones must match the server's sender. */
internal fun senderMatches(payload: SealedPayload, message: MessageItem): Boolean =
    payload.senderId == 0 || payload.senderId == message.sender

/**
 * Hides replayed messages: a sealed message id seen earlier in the chat means the server sent the
 * same encrypted message twice. The first copy stays.
 */
internal fun withoutReplays(list: List<MessageItem>): List<MessageItem> {
    val seen = HashSet<String>()
    return list.filter { message ->
        val mid = message.decrypted?.mid.orEmpty()
        mid.isEmpty() || seen.add(mid)
    }
}

/** A short text for what a message is, for reply previews. */
private fun replyPreviewOf(message: MessageItem): String {
    val sealed = message.decrypted
    val type = sealed?.type ?: message.kind
    return when (type) {
        "photo" -> sealed?.text?.takeIf { it.isNotBlank() } ?: t(R.string.media_photo)
        "voice" -> t(R.string.media_voice)
        "video" -> t(R.string.media_video)
        "file" -> sealed?.name?.takeIf { it.isNotBlank() } ?: message.fileName ?: t(R.string.media_file)
        else -> message.body
    }
}

private fun replyRefOf(message: MessageItem): ReplyRef = ReplyRef(
    id = message.id,
    sender = message.senderDisplayName?.takeIf { it.isNotBlank() } ?: message.senderUsername.orEmpty(),
    preview = replyPreviewOf(message).take(160)
)

/** A text message still on its way: a clock while sending, a retry hint when it failed. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PendingBubble(pending: ChatOutbox.PendingText, onRetry: () -> Unit, onDiscard: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            modifier = Modifier
                .padding(vertical = 4.dp)
                .widthIn(max = 280.dp)
                .combinedClickable(
                    onClick = { if (pending.failed) onRetry() },
                    onLongClick = { if (pending.failed) onDiscard() }
                )
        ) {
            Column {
                pending.replyTo?.let { ReplyQuote(it) }
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(text = pending.text)
                    Text(
                        text = if (pending.failed) t(R.string.message_failed_tap) else t(R.string.message_sending),
                        fontSize = 11.sp,
                        color = if (pending.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** The quoted message at the top of a reply. */
@Composable
private fun ReplyQuote(reply: ReplyRef) {
    Column(
        modifier = Modifier
            .padding(start = 8.dp, end = 8.dp, top = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(
            text = reply.sender,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1
        )
        Text(
            text = reply.preview,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

/** Blue used for the "read" double tick, as in WhatsApp. */
/** Two blue ticks were WhatsApp's; the brand uses a deep purple (light mode) that stays
 *  readable on the light "my" bubble, and a soft lilac on the dark one. */
private val readTickColor: Color @Composable get() = if (appIsDark()) DarkReadTick else LightReadTick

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
    onSocket: (WebSocket?) -> Unit = {},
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
            if (finished.compareAndSet(false, true)) {
                onSocket(null)
                continuation.resume(code)
            }
        }

        val socket = ApiClient.httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onSocket(webSocket)
            }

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
            onSocket(null)
        }
    }
}

