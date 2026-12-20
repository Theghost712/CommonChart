package com.example.commonground

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.example.commonground.core.network.ApiClient
import com.example.commonground.e2ee.rememberDecryptedFile
import java.io.File

/**
 * Video in chat. The bubble shows the server's still frame (or a dark square for encrypted video,
 * which has no preview) with a play button. Tapping it opens the video full screen.
 */
@Composable
fun VideoBubble(thumbUrl: String?, onOpen: () -> Unit) {
    Box(
        modifier = Modifier
            .size(200.dp)
            .background(Color(0xFF1B1B22))
            .clickable(onClick = onOpen),
        contentAlignment = Alignment.Center
    ) {
        rememberRemoteImage(thumbUrl)?.let {
            Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
    }
}

/** Full-screen player. Close it with the back gesture. */
@Composable
fun VideoPlayerDialog(url: String?, keyB64: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // Encrypted videos are decrypted to the cache first; plain ones stream from the server.
    val localPath = if (keyB64 != null) rememberDecryptedFile(context, url, keyB64, ".mp4") else null
    val source: Uri? = when {
        keyB64 != null -> localPath?.let { Uri.fromFile(File(it)) }
        url != null -> Uri.parse(url)
        else -> null
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            if (source == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                VideoPlayer(source)
            }
        }
    }
}

@Composable
@OptIn(markerClass = [UnstableApi::class])
private fun VideoPlayer(source: Uri) {
    val context = LocalContext.current
    val player = remember(source) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(context).setDataSourceFactory(
                    DefaultDataSource.Factory(context, OkHttpDataSource.Factory(ApiClient.httpClient))
                )
            )
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(source))
                prepare()
                playWhenReady = true
            }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
        modifier = Modifier.fillMaxSize()
    )
}
