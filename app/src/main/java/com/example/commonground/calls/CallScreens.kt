package com.example.commonground.calls

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.commonground.formatDuration
import kotlinx.coroutines.delay
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * Put once near the top of the signed-in screen. It shows the full-screen call UI whenever a
 * call is ringing or in progress, from any screen, and asks for permissions when needed.
 */
@Composable
fun CallHost() {
    val context = LocalContext.current
    val state by CallManager.state.collectAsState()
    val request by CallManager.permissionRequest.collectAsState()

    val permissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val pending = CallManager.takePermissionRequest()
        if (results.values.all { it }) {
            pending?.onGranted?.invoke()
        } else {
            Toast.makeText(context, t(R.string.allow_mic_camera), Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(request) {
        val pending = request ?: return@LaunchedEffect
        if (CallManager.hasPermissions(pending.video)) {
            CallManager.takePermissionRequest()
            pending.onGranted()
        } else {
            permissions.launch(
                if (pending.video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                else arrayOf(Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    if (state.phase != CallManager.Phase.IDLE) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF17191F)) {
                CallContent(state)
            }
        }
    }
}

@Composable
private fun CallContent(state: CallManager.CallState) {
    when (state.phase) {
        CallManager.Phase.INCOMING -> IncomingContent(state)
        CallManager.Phase.OUTGOING, CallManager.Phase.CONNECTING -> RingingContent(state)
        CallManager.Phase.IN_CALL -> InCallContent(state)
        CallManager.Phase.IDLE -> Unit
    }
}

@Composable
private fun IncomingContent(state: CallManager.CallState) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CallAvatar(state.peerName)
        Spacer(Modifier.height(24.dp))
        Text(state.peerName, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            if (state.video) t(R.string.incoming_video_call) else t(R.string.incoming_voice_call),
            color = Color.White.copy(alpha = 0.7f)
        )
        Spacer(Modifier.height(48.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            CircleButton(label = t(R.string.decline), color = Color(0xFFD93025)) { CallManager.decline() }
            CircleButton(label = t(R.string.accept), color = Color(0xFF1E8E3E)) { CallManager.requestAccept() }
        }
    }
}

@Composable
private fun RingingContent(state: CallManager.CallState) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (state.video && state.localVideo != null) {
            LocalPreview(state.localVideo, Modifier.fillMaxWidth().height(320.dp))
            Spacer(Modifier.height(24.dp))
        } else {
            CallAvatar(state.peerName)
            Spacer(Modifier.height(24.dp))
        }
        Text(state.peerName, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            if (state.phase == CallManager.Phase.OUTGOING) "Ringing…" else "Connecting…",
            color = Color.White.copy(alpha = 0.7f)
        )
        Spacer(Modifier.height(48.dp))
        CircleButton(label = t(R.string.end), color = Color(0xFFD93025)) { CallManager.hangUp() }
    }
}

@Composable
private fun InCallContent(state: CallManager.CallState) {
    val elapsedSeconds by produceState(initialValue = 0L, state.connectedAtMs) {
        while (true) {
            value = if (state.connectedAtMs > 0) (System.currentTimeMillis() - state.connectedAtMs) / 1000 else 0L
            delay(1000)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (state.video) {
            RemoteVideo(state.remoteVideo, Modifier.fillMaxSize())
            if (state.localVideo != null && state.cameraOn) {
                LocalPreview(
                    state.localVideo,
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(width = 110.dp, height = 150.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CallAvatar(state.peerName)
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(state.peerName, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(formatDuration((elapsedSeconds * 1000).toInt()), color = Color.White.copy(alpha = 0.8f))
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 40.dp, start = 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmallControl(if (state.muted) t(R.string.unmute) else t(R.string.mute), active = state.muted) { CallManager.toggleMute() }
            SmallControl(if (state.speakerOn) t(R.string.earpiece) else t(R.string.speaker), active = state.speakerOn) {
                CallManager.toggleSpeaker()
            }
            if (state.video) {
                SmallControl(if (state.cameraOn) t(R.string.camera_off) else t(R.string.camera_on), active = !state.cameraOn) {
                    CallManager.toggleCamera()
                }
                SmallControl(t(R.string.flip), active = false) { CallManager.flipCamera() }
            }
            CircleButton(label = t(R.string.end), color = Color(0xFFD93025)) { CallManager.hangUp() }
        }
    }
}

@Composable
private fun CallAvatar(name: String) {
    Box(
        modifier = Modifier
            .size(120.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.firstOrNull()?.uppercase() ?: "?",
            color = Color.White,
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CircleButton(label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(
            onClick = onClick,
            modifier = Modifier.size(72.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) {
            Text(label.take(1), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun SmallControl(label: String, active: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) Color.White else Color.White.copy(alpha = 0.2f),
            contentColor = if (active) Color.Black else Color.White
        )
    ) {
        Text(label)
    }
}

/** The other person's video. Attaches to the call's track and detaches when it leaves. */
@Composable
private fun RemoteVideo(track: VideoTrack?, modifier: Modifier) {
    VideoSurface(track, modifier, mirror = false)
}

@Composable
private fun LocalPreview(track: VideoTrack?, modifier: Modifier) {
    VideoSurface(track, modifier, mirror = true)
}

@Composable
private fun VideoSurface(track: VideoTrack?, modifier: Modifier, mirror: Boolean) {
    val context = LocalContext.current
    val renderer = remember {
        SurfaceViewRenderer(context).apply {
            init(CallManager.eglContext(), null)
            setEnableHardwareScaler(true)
            setMirror(mirror)
        }
    }
    DisposableEffect(track) {
        if (track != null) CallManager.attach(track, renderer)
        onDispose { CallManager.detach(renderer) }
    }
    DisposableEffect(renderer) {
        onDispose { renderer.release() }
    }
    AndroidView(factory = { renderer }, modifier = modifier)
}
