package com.example.commonground

import android.Manifest
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.AiPictureRequest
import com.example.commonground.data.remote.model.PersonSearchItem
import com.example.commonground.data.remote.model.StoryPreferences
import com.example.commonground.data.remote.model.StoryPrivacySummary
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Longest status audio (voice or music). Matches the server's limit. */
internal const val MAX_STATUS_AUDIO_MS = 60_000
internal const val MIN_STATUS_AUDIO_MS = 1_000

/** The reactions the server accepts, in the order they are shown. */
internal val STATUS_REACTIONS = listOf("❤️", "😂", "😮", "😢", "👏", "🔥")

private val FeatureInk = Color(0xFF111B21)
private val FeatureMuted = Color(0xFF667781)
private val FeatureGreen = Color(0xFF25D366)

/** A status audio clip with play and pause. [onDark] draws it in white for the viewer. */
@Composable
internal fun AudioClip(source: Uri?, title: String, durationMs: Int, onDark: Boolean, onFinished: () -> Unit = {}) {
    val context = LocalContext.current
    val currentFinished by rememberUpdatedState(onFinished)
    var playing by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val player = remember(source) {
        source?.let { uri ->
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(context, uri)
                setOnPreparedListener { ready = true }
                setOnCompletionListener {
                    playing = false
                    it.seekTo(0)
                    currentFinished()
                }
                prepareAsync()
            }
        }
    }
    DisposableEffect(player) {
        onDispose {
            player?.release()
        }
    }
    val ink = if (onDark) Color.White else FeatureInk
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            enabled = ready,
            onClick = {
                val current = player ?: return@IconButton
                if (playing) current.pause() else current.start()
                playing = !playing
            }
        ) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = t(if (playing) R.string.status_audio_pause else R.string.status_audio_play),
                tint = ink,
                modifier = Modifier.size(36.dp)
            )
        }
        Column {
            Text(
                title.ifBlank { t(R.string.status_voice_title) },
                color = ink,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(formatDuration(durationMs), color = ink.copy(alpha = 0.75f), fontSize = 13.sp)
        }
        if (!ready && source != null) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        }
    }
}

/** The recorder constructor that takes a Context only exists from Android 12. */
@Suppress("DEPRECATION")
private fun newRecorder(context: Context): MediaRecorder =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()

/** Hold the big button to record; slide left to throw the recording away; let go to keep it. */
@Composable
internal fun VoiceRecorder(onRecorded: (Uri, Int) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var hasMic by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }
    var recording by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    val file = remember { File(context.cacheDir, "shared/voice_status.m4a").also { it.parentFile?.mkdirs() } }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMic = granted
        if (!granted) note = t(R.string.status_voice_needs_mic)
    }

    fun stopRecording(cancelled: Boolean) {
        val active = recorder ?: return
        recorder = null
        recording = false
        var failed = false
        try {
            active.stop()
        } catch (_: RuntimeException) {
            failed = true
        } finally {
            active.release()
        }
        val duration = elapsedMs
        if (cancelled) {
            file.delete()
            note = t(R.string.status_voice_cancelled)
        } else if (failed || duration < MIN_STATUS_AUDIO_MS) {
            file.delete()
            note = t(R.string.status_voice_too_short)
        } else {
            onRecorded(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file), duration)
        }
    }

    fun startRecording() {
        note = ""
        file.delete()
        val created = try {
            newRecorder(context).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
        } catch (_: Exception) {
            note = t(R.string.status_voice_failed)
            return
        }
        recorder = created
        elapsedMs = 0
        recording = true
    }

    // The clock runs while recording and stops the recording at the limit.
    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        val started = System.currentTimeMillis()
        while (recording) {
            elapsedMs = (System.currentTimeMillis() - started).toInt()
            if (elapsedMs >= MAX_STATUS_AUDIO_MS) {
                stopRecording(cancelled = false)
                break
            }
            delay(100)
        }
    }

    val currentStop by rememberUpdatedState(::stopRecording)
    val currentStart by rememberUpdatedState(::startRecording)

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            if (recording) formatDuration(elapsedMs) else t(R.string.status_voice_hint),
            color = FeatureInk,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (recording) t(R.string.status_voice_slide) else t(R.string.status_voice_limit),
            color = FeatureMuted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        Box(
            modifier = Modifier
                .size(if (recording) 104.dp else 88.dp)
                .clip(CircleShape)
                .background(if (recording) Color(0xFFDC2626) else FeatureGreen)
                .pointerInput(hasMic) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (!hasMic) {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            return@awaitEachGesture
                        }
                        val startX = down.position.x
                        currentStart()
                        var cancelled = false
                        while (true) {
                            val change = awaitPointerEvent().changes.first()
                            if (change.changedToUp()) break
                            if (change.position.x - startX < -120f) cancelled = true
                        }
                        currentStop(cancelled)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Mic, contentDescription = t(R.string.status_tool_voice), tint = Color.White, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(20.dp))
        if (note.isNotBlank()) {
            Text(note, color = FeatureMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            recorder?.let {
                try {
                    it.stop()
                } catch (_: RuntimeException) {
                    // Nothing usable was recorded.
                }
                it.release()
            }
            recorder = null
        }
    }
}

/** A track on the phone. */
internal data class PhoneTrack(val uri: Uri, val title: String, val artist: String, val durationMs: Int, val fileName: String)

internal fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

internal fun hasAudioAccess(context: Context): Boolean =
    context.checkSelfPermission(audioPermission()) == android.content.pm.PackageManager.PERMISSION_GRANTED

internal fun loadPhoneTracks(context: Context): List<PhoneTrack> {
    val tracks = mutableListOf<PhoneTrack>()
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.DISPLAY_NAME,
    )
    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        projection,
        selection,
        null,
        "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
    )?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        while (cursor.moveToNext() && tracks.size < 500) {
            val uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cursor.getLong(idColumn).toString())
            tracks += PhoneTrack(
                uri = uri,
                title = cursor.getString(titleColumn).orEmpty(),
                artist = cursor.getString(artistColumn).orEmpty(),
                durationMs = cursor.getInt(durationColumn),
                fileName = cursor.getString(nameColumn).orEmpty(),
            )
        }
    }
    return tracks
}

/** Pick a track from the phone's music. Tracks must be between 1 and 60 seconds. */
@Composable
internal fun MusicPicker(onPicked: (PhoneTrack) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasAudioAccess(context)) }
    var tracks by remember { mutableStateOf<List<PhoneTrack>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = hasAudioAccess(context)
    }
    LaunchedEffect(granted) {
        if (granted) tracks = withContext(Dispatchers.IO) { loadPhoneTracks(context) }
    }
    if (!granted) {
        Column(modifier = Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(t(R.string.status_music_needs_access), color = FeatureMuted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { permissionLauncher.launch(audioPermission()) }) { Text(t(R.string.status_music_allow)) }
        }
        return
    }
    val shown = tracks.filter { track ->
        val term = query.trim()
        term.isEmpty() || track.title.contains(term, ignoreCase = true) || track.artist.contains(term, ignoreCase = true)
    }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(80) },
            placeholder = { Text(t(R.string.status_music_search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (note.isNotBlank()) {
            Text(note, color = FeatureMuted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
        }
        if (tracks.isEmpty()) {
            Text(t(R.string.status_music_none), color = FeatureMuted, modifier = Modifier.padding(top = 16.dp))
        }
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(shown, key = { it.uri.toString() }) { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (track.durationMs < MIN_STATUS_AUDIO_MS || track.durationMs > MAX_STATUS_AUDIO_MS) {
                                note = t(R.string.status_music_long)
                            } else {
                                onPicked(track)
                            }
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title.ifBlank { track.fileName }, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(track.artist.ifBlank { "" }, color = FeatureMuted, fontSize = 13.sp, maxLines = 1)
                    }
                    Text(formatDuration(track.durationMs), color = FeatureMuted, fontSize = 13.sp)
                }
            }
        }
    }
}

/** Make a picture from a short description, then it goes to the normal photo preview. */
@Composable
internal fun AiPictureStep(onMade: (Uri) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(t(R.string.status_ai_title), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it.take(500) },
            placeholder = { Text(t(R.string.status_ai_hint)) },
            modifier = Modifier.fillMaxWidth().height(140.dp),
            enabled = !busy
        )
        Button(
            enabled = !busy && prompt.trim().length >= 3,
            onClick = {
                busy = true
                error = ""
                scope.launch {
                    try {
                        val response = ApiClient.service.makeAiPicture(AiPictureRequest(prompt.trim()))
                        val bytes = if (response.isSuccessful) response.body()?.bytes() else null
                        if (bytes == null || bytes.isEmpty()) {
                            error = t(if (response.code() == 503) R.string.status_ai_unavailable else R.string.status_ai_failed)
                        } else {
                            val file = withContext(Dispatchers.IO) {
                                File(context.cacheDir, "shared/status_ai.png").also {
                                    it.parentFile?.mkdirs()
                                    it.writeBytes(bytes)
                                }
                            }
                            onMade(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = t(R.string.status_ai_failed)
                    } finally {
                        busy = false
                    }
                }
            }
        ) {
            if (busy) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(t(R.string.status_ai_make))
        }
        if (error.isNotBlank()) {
            Text(error, color = Color(0xFFDC2626), fontSize = 14.sp)
        }
    }
}

/** The reaction row shown under someone else's status. Tapping the current reaction removes it. */
@Composable
internal fun ReactionBar(current: String?, onPick: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        STATUS_REACTIONS.forEach { emoji ->
            val selected = emoji == current
            Text(
                emoji,
                fontSize = 24.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) Color.White.copy(alpha = 0.35f) else Color.Transparent)
                    .clickable { onPick(emoji) }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

/** Status privacy: who can see your statuses, who is hidden or close, and whether others may share them. */
@Composable
internal fun StoryPrivacyDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var summary by remember { mutableStateOf(StoryPrivacySummary()) }
    var allowShare by remember { mutableStateOf(true) }
    var closeFriends by remember { mutableStateOf<List<PersonSearchItem>>(emptyList()) }
    var hiddenFrom by remember { mutableStateOf<List<PersonSearchItem>>(emptyList()) }
    var editing by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }

    suspend fun reload() {
        try {
            ApiClient.service.getStoryPrivacy().body()?.let { summary = it }
            ApiClient.service.getStoryPreferences().body()?.let { allowShare = it.allowReshare }
            ApiClient.service.getCloseFriends().body()?.let { closeFriends = it }
            ApiClient.service.getHiddenFrom().body()?.let { hiddenFrom = it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = t(R.string.privacy_load_failed)
        }
    }

    LaunchedEffect(Unit) { reload() }

    // Adds and removes people on the server for the list being edited, then refreshes the counts.
    fun changeList(kind: String, next: List<PersonSearchItem>) {
        val current = if (kind == "close") closeFriends else hiddenFrom
        val added = next.filter { person -> current.none { it.id == person.id } }
        val removed = current.filter { person -> next.none { it.id == person.id } }
        if (kind == "close") closeFriends = next else hiddenFrom = next
        scope.launch {
            try {
                added.forEach { person ->
                    val response = if (kind == "close") ApiClient.service.addCloseFriend(person.username) else ApiClient.service.addHiddenFrom(person.username)
                    if (!response.isSuccessful) error = t(R.string.privacy_save_failed)
                }
                removed.forEach { person ->
                    val response = if (kind == "close") ApiClient.service.removeCloseFriend(person.username) else ApiClient.service.removeHiddenFrom(person.username)
                    if (!response.isSuccessful) error = t(R.string.privacy_save_failed)
                }
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = t(R.string.privacy_save_failed)
                reload()
            }
        }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (editing != null) editing = null else onDismiss() }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = t(R.string.status_back),
                        tint = FeatureInk
                    )
                }
                Text(t(R.string.privacy_title), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = FeatureInk)
            }

            if (editing == null) {
                Text(t(R.string.privacy_who), color = FeatureMuted, fontSize = 13.sp)
                PrivacyRow(t(R.string.privacy_contacts), t(R.string.privacy_people, summary.myContacts), null)
                PrivacyRow(t(R.string.privacy_close), t(R.string.privacy_people, closeFriends.size), t(R.string.privacy_edit)) { editing = "close" }
                PrivacyRow(t(R.string.privacy_except), t(R.string.privacy_people, hiddenFrom.size), t(R.string.privacy_edit)) { editing = "except" }

                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t(R.string.privacy_share_toggle), fontWeight = FontWeight.SemiBold)
                        Text(t(R.string.privacy_share_note), color = FeatureMuted, fontSize = 13.sp)
                    }
                    Switch(
                        checked = allowShare,
                        onCheckedChange = { value ->
                            allowShare = value
                            scope.launch {
                                try {
                                    val response = ApiClient.service.setStoryPreferences(StoryPreferences(value))
                                    if (!response.isSuccessful) {
                                        allowShare = !value
                                        error = t(R.string.privacy_save_failed)
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    allowShare = !value
                                    error = t(R.string.privacy_save_failed)
                                }
                            }
                        }
                    )
                }
            } else {
                val kind = editing ?: "close"
                val list = if (kind == "close") closeFriends else hiddenFrom
                StoryPeoplePicker(
                    title = if (kind == "close") t(R.string.privacy_pick_close) else t(R.string.privacy_pick_except),
                    selected = list,
                    onChange = { changeList(kind, it) }
                )
                Button(onClick = { editing = null }) { Text(t(R.string.privacy_done)) }
            }

            if (error.isNotBlank()) {
                Text(error, color = Color(0xFFDC2626), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun PrivacyRow(label: String, count: String, action: String?, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.SemiBold)
            Text(count, color = FeatureMuted, fontSize = 13.sp)
        }
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) { Text(action, color = FeatureGreen, fontWeight = FontWeight.SemiBold) }
        }
    }
}
