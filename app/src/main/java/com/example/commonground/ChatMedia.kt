package com.example.commonground

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.MediaRecorder
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.example.commonground.core.ImageCache
import com.example.commonground.data.local.DataSaverStore
import com.example.commonground.i18n.Strings.t
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.MessageItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Response
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

private const val MEDIA_TAG = "ChatMedia"

/** Longest voice note the backend accepts (it trims anything longer). */
const val MAX_VOICE_MS = 5 * 60 * 1000

/** Sends a photo or voice note to a conversation. Returns the server's response. */
suspend fun uploadChatMedia(
    conversationId: Int,
    kind: String,
    bytes: ByteArray,
    mimeType: String,
    fileName: String
): Response<MessageItem> {
    val file = MultipartBody.Part.createFormData(
        name = "file",
        filename = fileName,
        body = bytes.toRequestBody(mimeType.toMediaType())
    )
    return ApiClient.service.uploadChatMedia(
        conversationId = conversationId,
        kind = kind.toRequestBody("text/plain".toMediaType()),
        file = file
    )
}

/** Reads a picked file completely into memory. */
fun readUriBytes(context: Context, uri: Uri): ByteArray? =
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }

/** Makes a server path such as /api/v1/chat-media/3/?t=… into a full URL. */
fun absoluteMediaUrl(path: String?): String? =
    if (path.isNullOrBlank()) null else ApiClient.absoluteUrl(path)

/** Records a voice note to a temporary AAC/M4A file. */
class VoiceRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var output: File? = null

    val isRecording: Boolean get() = recorder != null

    fun start() {
        val target = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        // The no-argument constructor is deprecated on Android 12+, but still works on every supported version.
        val newRecorder = MediaRecorder()
        newRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
        newRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        newRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        newRecorder.setAudioEncodingBitRate(64_000)
        newRecorder.setAudioSamplingRate(44_100)
        newRecorder.setOutputFile(target.absolutePath)
        newRecorder.prepare()
        newRecorder.start()
        recorder = newRecorder
        output = target
    }

    /** Stops recording. Returns the file, or null if the recording was too short to keep. */
    fun stop(): File? {
        val active = recorder ?: return null
        recorder = null
        val file = output
        output = null
        return try {
            active.stop()
            file
        } catch (e: RuntimeException) {
            Log.w(MEDIA_TAG, "Recording too short to keep", e)
            file?.delete()
            null
        } finally {
            active.release()
        }
    }

    /** Stops recording and throws the audio away. */
    fun cancel() {
        stop()?.delete()
    }
}

/**
 * Gets a photo: from the image cache when it was downloaded before, otherwise from the server
 * (then cached). Large photos are scaled down while decoding. Null on any failure.
 */
internal fun downloadImage(url: String): ImageBitmap? = try {
    ImageCache.get(url)?.asImageBitmap()
        ?: ApiClient.httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) {
                null
            } else {
                response.body?.bytes()?.let { ImageCache.put(url, it) }?.asImageBitmap()
            }
        }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w(MEDIA_TAG, "Could not load photo $url", e)
    null
}

@Composable
fun rememberRemoteImage(url: String?): ImageBitmap? {
    val image by produceState<ImageBitmap?>(initialValue = null, url) {
        value = if (url == null) null else withContext(Dispatchers.IO) { downloadImage(url) }
    }
    return image
}

/** A photo in the chat. Loads by itself, unless data saver is on and we're on mobile data. */
@Composable
fun PhotoBubble(url: String?) {
    val context = LocalContext.current
    // Decide once per photo whether to auto-load: data saver only holds back on mobile data.
    val autoLoad = remember(url) { !(DataSaverStore.enabled(context) && isMeteredNetwork(context)) }
    var wantLoad by remember(url) { mutableStateOf(autoLoad) }
    val image = rememberRemoteImage(if (wantLoad) url else null)
    when {
        image != null -> Image(
            bitmap = image,
            contentDescription = "Photo",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .widthIn(max = 240.dp)
                .heightIn(max = 320.dp)
        )

        !wantLoad -> Box(
            modifier = Modifier
                .size(200.dp)
                .clickable { wantLoad = true },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = t(R.string.tap_to_load_photo),
                color = MaterialTheme.colorScheme.primary
            )
        }

        else -> Box(
            modifier = Modifier.size(200.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    }
}

/** True when the current network bills by the megabyte (mobile data, a metered hotspot). */
private fun isMeteredNetwork(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
    return cm?.isActiveNetworkMetered ?: false
}

private const val WAVE_BARS = 28

/** Fixed bar heights per voice note, so the same note always looks the same. */
private fun waveHeights(seed: Int): FloatArray = FloatArray(WAVE_BARS) { i ->
    (0.25 + 0.75 * abs(sin((seed + i * 7919) * 0.37))).toFloat()
}

/** A WhatsApp-style voice note: play/pause, a waveform that fills as it plays, and tap-to-seek. */
@Composable
fun VoiceBubble(url: String?, durationMs: Int?) {
    val player = remember(url) { MediaPlayer() }
    var prepared by remember(url) { mutableStateOf(false) }
    var preparing by remember(url) { mutableStateOf(false) }
    var playing by remember(url) { mutableStateOf(false) }
    var progress by remember(url) { mutableFloatStateOf(0f) }
    var speed by remember(url) { mutableFloatStateOf(1f) }
    val totalMs = (durationMs ?: 0).coerceAtLeast(1)
    val bars = remember(url) { waveHeights((url ?: "").hashCode()) }
    val playedColor = MaterialTheme.colorScheme.primary
    val unplayedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)

    DisposableEffect(url) {
        player.setOnCompletionListener {
            playing = false
            progress = 0f
        }
        onDispose { player.release() }
    }

    // Move the waveform along while the note plays.
    LaunchedEffect(playing) {
        while (playing) {
            progress = (player.currentPosition.toFloat() / totalMs).coerceIn(0f, 1f)
            delay(100)
        }
    }

    fun applySpeed(value: Float) {
        // Only valid once the note is prepared; before that the speed is applied on prepare.
        if (prepared) runCatching { player.playbackParams = PlaybackParams().setSpeed(value) }
    }

    fun togglePlay() {
        when {
            playing -> {
                player.pause()
                playing = false
            }
            prepared -> {
                player.start()
                applySpeed(speed)
                playing = true
            }
            preparing -> Unit
            url != null -> {
                preparing = true
                try {
                    player.setOnPreparedListener {
                        prepared = true
                        preparing = false
                        it.start()
                        applySpeed(speed)
                        playing = true
                    }
                    player.setDataSource(url)
                    player.prepareAsync()
                } catch (e: Exception) {
                    Log.w(MEDIA_TAG, "Could not play voice note", e)
                    preparing = false
                }
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(playedColor.copy(alpha = 0.15f))
                .clickable(enabled = url != null) { togglePlay() },
            contentAlignment = Alignment.Center
        ) {
            if (preparing && !prepared) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                PlayPauseIcon(playing = playing, tint = playedColor, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Canvas(
            modifier = Modifier
                .width(140.dp)
                .height(28.dp)
                .pointerInput(url) {
                    detectTapGestures { offset ->
                        val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                        if (prepared) {
                            player.seekTo((fraction * totalMs).toInt())
                            progress = fraction
                        } else {
                            togglePlay()
                        }
                    }
                }
        ) {
            val slot = size.width / WAVE_BARS
            val barWidth = slot * 0.6f
            for (i in 0 until WAVE_BARS) {
                val h = size.height * bars[i]
                val x = i * slot + (slot - barWidth) / 2
                val color = if ((i + 0.5f) / WAVE_BARS <= progress) playedColor else unplayedColor
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, (size.height - h) / 2),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2)
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = formatDuration(durationMs),
            style = MaterialTheme.typography.labelSmall
        )

        // WhatsApp-style playback speed: 1x → 1.5x → 2x → 1x.
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(playedColor.copy(alpha = 0.15f))
                .clickable {
                    speed = when (speed) {
                        1f -> 1.5f
                        1.5f -> 2f
                        else -> 1f
                    }
                    applySpeed(speed)
                }
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = if (speed == 1f) "1×" else "${speed}×".replace(".0×", "×"),
                style = MaterialTheme.typography.labelSmall,
                color = playedColor
            )
        }
    }
}

/** Play triangle, or two pause bars. Drawn so no extra icon library is needed. */
@Composable
fun PlayPauseIcon(playing: Boolean, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (playing) {
            val barW = size.width * 0.28f
            drawRect(tint, topLeft = Offset(size.width * 0.15f, 0f), size = Size(barW, size.height))
            drawRect(tint, topLeft = Offset(size.width * 0.57f, 0f), size = Size(barW, size.height))
        } else {
            val path = Path().apply {
                moveTo(size.width * 0.2f, 0f)
                lineTo(size.width, size.height / 2)
                lineTo(size.width * 0.2f, size.height)
                close()
            }
            drawPath(path, tint)
        }
    }
}

/** A microphone drawn with Canvas. */
@Composable
fun MicIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val capW = w * 0.36f
        val capH = h * 0.52f
        val stroke = w * 0.09f
        drawRoundRect(
            color = tint,
            topLeft = Offset((w - capW) / 2, h * 0.08f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(capW / 2)
        )
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.2f, h * 0.28f),
            size = Size(w * 0.6f, h * 0.5f),
            style = Stroke(width = stroke)
        )
        drawLine(tint, Offset(w / 2, h * 0.78f), Offset(w / 2, h * 0.92f), strokeWidth = stroke)
        drawLine(tint, Offset(w * 0.33f, h * 0.92f), Offset(w * 0.67f, h * 0.92f), strokeWidth = stroke)
    }
}

/** "m:ss" for a duration in milliseconds. */
fun formatDuration(ms: Int?): String {
    val totalSeconds = (ms ?: 0) / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
