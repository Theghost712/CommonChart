package com.example.commonground

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import com.example.commonground.i18n.Strings.t
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Sending a video: the user picks the part to send (at most [MAX_VIDEO_CLIP_MS]), the clip is
 * re-encoded at 720p to keep it small, and the result goes up like a photo.
 */
const val MAX_VIDEO_CLIP_MS = 120_000L
private const val VIDEO_TAG = "VideoSend"

/** The length of a video in milliseconds, or 0 when it cannot be read. */
fun chatVideoLengthMs(context: Context, uri: Uri): Long {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } catch (e: Exception) {
        Log.w(VIDEO_TAG, "Could not read video length", e)
        0L
    } finally {
        retriever.release()
    }
}

/**
 * Cuts [startMs]..[endMs] out of the video and re-encodes it at 720p. Returns the MP4 bytes, or
 * null if the clip failed or came out larger than [maxBytes]. Runs on the main thread, as
 * Media3's Transformer requires; progress (0..1) is reported as it goes.
 */
@OptIn(markerClass = [UnstableApi::class])
suspend fun clipVideoForChat(
    context: Context,
    uri: Uri,
    startMs: Long,
    endMs: Long,
    maxBytes: Long,
    onProgress: (Float) -> Unit
): ByteArray? {
    val out = File(context.cacheDir, "clip_${System.currentTimeMillis()}.mp4")
    var transformer: Transformer? = null
    return try {
        withContext(Dispatchers.Main) {
            val done = CompletableDeferred<Boolean>()
            val mediaItem = MediaItem.Builder()
                .setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs)
                        .setEndPositionMs(endMs)
                        .build()
                )
                .build()
            val edited = EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(720))))
                .build()
            val built = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) {
                        done.complete(true)
                    }

                    override fun onError(composition: Composition, result: ExportResult, exception: ExportException) {
                        Log.w(VIDEO_TAG, "Clip failed", exception)
                        done.complete(false)
                    }
                })
                .build()
            transformer = built
            built.start(edited, out.absolutePath)
            val holder = ProgressHolder()
            while (!done.isCompleted) {
                if (built.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(holder.progress / 100f)
                }
                delay(300)
            }
            done.await()
        }.let { ok ->
            if (!ok || !out.exists()) null
            else if (out.length() > maxBytes) null
            else out.readBytes()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(VIDEO_TAG, "Could not prepare video", e)
        null
    } finally {
        // Still running only if this coroutine was cancelled; stop the encoder then.
        transformer?.let { t -> runCatching { t.cancel() } }
        out.delete()
    }
}

/**
 * Asks which part of the video to send: a start and an end, with the clip kept to at most
 * [MAX_VIDEO_CLIP_MS]. [onSend] gets the chosen range in milliseconds.
 */
@Composable
fun VideoTrimDialog(durationMs: Long, onDismiss: () -> Unit, onSend: (startMs: Long, endMs: Long) -> Unit) {
    val total = durationMs.toFloat().coerceAtLeast(1000f)
    var start by remember { mutableFloatStateOf(0f) }
    var end by remember { mutableFloatStateOf(minOf(total, MAX_VIDEO_CLIP_MS.toFloat())) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.video_trim_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(t(R.string.video_trim_range, videoClock(start.toLong()), videoClock(end.toLong())))
                Text(t(R.string.video_trim_start), modifier = Modifier.padding(top = 12.dp))
                Slider(
                    value = start,
                    onValueChange = {
                        start = it
                        if (end - start < 1000f) end = minOf(total, start + 1000f)
                        if (end - start > MAX_VIDEO_CLIP_MS) end = start + MAX_VIDEO_CLIP_MS
                    },
                    valueRange = 0f..maxOf(0f, total - 1000f)
                )
                Text(t(R.string.video_trim_end), modifier = Modifier.padding(top = 8.dp))
                Slider(
                    value = end,
                    onValueChange = {
                        end = it
                        if (end - start < 1000f) start = maxOf(0f, end - 1000f)
                        if (end - start > MAX_VIDEO_CLIP_MS) start = end - MAX_VIDEO_CLIP_MS
                    },
                    valueRange = minOf(total, 1000f)..total
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSend(start.toLong(), end.toLong()) }) { Text(t(R.string.send)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) } }
    )
}

/** m:ss for a time in milliseconds. */
fun videoClock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
