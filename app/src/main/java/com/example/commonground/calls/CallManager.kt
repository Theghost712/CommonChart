package com.example.commonground.calls

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.model.AcceptCallRequest
import com.example.commonground.data.remote.model.CallInfo
import com.example.commonground.data.remote.model.CallSocketEvent
import com.example.commonground.data.remote.model.EndCallRequest
import com.example.commonground.data.remote.model.IceServerConfig
import com.example.commonground.data.remote.model.StartCallRequest
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.DefaultVideoEncoderFactory
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import retrofit2.Response as RetrofitResponse

private const val TAG = "CallManager"
private const val STREAM_ID = "commonground-stream"
private const val ICE_RESTART_DELAY_MS = 2_000L

/**
 * One-to-one voice and video calls, matching the backend's calls app.
 *
 * Call lifecycle goes over the REST API (start, accept, decline, end). Offers, answers and
 * ICE candidates go over the /ws/calls/ socket, which the server relays between the two
 * people in the call. Media travels directly between the phones (or through TURN).
 *
 * Flow: the caller starts a call and waits. The callee accepts, and the server tells the
 * caller ("accepted"). Only then can signals be relayed, so the caller sends the offer.
 */
object CallManager {

    enum class Phase { IDLE, OUTGOING, INCOMING, CONNECTING, IN_CALL }

    data class CallState(
        val phase: Phase = Phase.IDLE,
        val call: CallInfo? = null,
        val video: Boolean = false,
        val muted: Boolean = false,
        val cameraOn: Boolean = true,
        val speakerOn: Boolean = false,
        val connectedAtMs: Long = 0L,
        val localVideo: VideoTrack? = null,
        val remoteVideo: VideoTrack? = null,
        val peerName: String = ""
    )

    /** Asks the UI to get microphone (and camera) permission, then run [onGranted]. */
    class PermissionRequest(val video: Boolean, val onGranted: () -> Unit)

    private val _state = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = _state.asStateFlow()

    private val _permissionRequest = MutableStateFlow<PermissionRequest?>(null)
    val permissionRequest: StateFlow<PermissionRequest?> = _permissionRequest.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val gson = Gson()
    private val api get() = ApiClient.service

    private lateinit var appContext: Context
    private var socket: WebSocket? = null
    private var socketJob: Job? = null

    private var iceServers: List<PeerConnection.IceServer> = emptyList()
    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peer: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudio: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideo: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var surfaceHelper: SurfaceTextureHelper? = null
    private var remoteDescriptionSet = false
    private val pendingCandidates = mutableListOf<IceCandidate>()
    private val sinks = mutableListOf<Pair<VideoTrack, VideoSink>>()

    fun init(context: Context) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
        // Ringing, the incoming-call notification and the ongoing-call service follow the call state.
        CallSync.start(appContext)
    }

    internal fun context(): Context = appContext

    /** True while a one-to-one call is ringing or in progress. */
    internal fun isBusy(): Boolean = _state.value.phase != Phase.IDLE

    /** Sends a raw frame over the calls socket. Returns false when the socket is not open. */
    internal fun sendRaw(json: String): Boolean = socket?.send(json) ?: false

    // ---- Public actions (called from the UI) -------------------------------------------

    /** Start a call from a chat. Permission is asked first. */
    fun requestStart(conversationId: Int, video: Boolean) {
        if (_state.value.phase != Phase.IDLE) {
            toast(t(R.string.already_on_call))
            return
        }
        if (GroupCallManager.isBusy()) {
            toast(t(R.string.group_call_busy))
            return
        }
        _permissionRequest.value = PermissionRequest(video) { performStart(conversationId, video) }
    }

    /** Answer the call that is ringing. Permission is asked first. */
    fun requestAccept() {
        if (GroupCallManager.isBusy()) {
            toast(t(R.string.group_call_busy))
            return
        }
        val call = _state.value.call ?: return
        _permissionRequest.value = PermissionRequest(call.kind == "video") { performAccept() }
    }

    /** Asks the UI for microphone permission, then runs [onGranted]. Used by group calls too. */
    fun requestPermission(video: Boolean, onGranted: () -> Unit) {
        _permissionRequest.value = PermissionRequest(video, onGranted)
    }

    /** Clears and returns the pending permission request (called once the user has answered). */
    fun takePermissionRequest(): PermissionRequest? {
        val request = _permissionRequest.value
        _permissionRequest.value = null
        return request
    }

    fun hasPermissions(video: Boolean): Boolean {
        val mic = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val cam = !video || ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        return mic && cam
    }

    fun decline() {
        val call = _state.value.call ?: return
        scope.launch {
            try {
                api.declineCall(call.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "decline failed", e)
            }
        }
        finish(null)
    }

    /** Ends the call, or cancels it while it is still ringing. */
    fun hangUp(failed: Boolean = false) {
        val call = _state.value.call
        if (call != null) {
            scope.launch {
                try {
                    api.endCall(call.id, EndCallRequest(failed = failed))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "end failed", e)
                }
            }
        }
        finish(null)
    }

    fun toggleMute() {
        val muted = !_state.value.muted
        localAudio?.setEnabled(!muted)
        _state.value = _state.value.copy(muted = muted)
    }

    fun toggleCamera() {
        val on = !_state.value.cameraOn
        localVideo?.setEnabled(on)
        _state.value = _state.value.copy(cameraOn = on)
    }

    fun toggleSpeaker() {
        val on = !_state.value.speakerOn
        audioManager()?.let { routeToSpeaker(it, on) }
        _state.value = _state.value.copy(speakerOn = on)
    }

    /**
     * Speaker on or off. Android 12+ chooses the call's audio device with setCommunicationDevice;
     * clearing it lets the system pick the earpiece or a connected headset (Bluetooth or wired).
     */
    internal fun routeToSpeaker(audio: AudioManager, on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (on) {
                audio.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { audio.setCommunicationDevice(it) }
            } else {
                audio.clearCommunicationDevice()
            }
        } else {
            @Suppress("DEPRECATION")
            audio.isSpeakerphoneOn = on
        }
    }

    fun flipCamera() {
        capturer?.switchCamera(null)
    }

    /** Shared EGL context, so video views can draw the call's frames. */
    fun eglContext(): EglBase.Context = (eglBase ?: EglBase.create().also { eglBase = it }).eglBaseContext

    /** Shows a video track in a view. [detach] must be called when the view goes away. */
    fun attach(track: VideoTrack, sink: VideoSink) {
        if (sinks.any { it.second === sink }) return
        track.addSink(sink)
        sinks.add(track to sink)
    }

    fun detach(sink: VideoSink) {
        val entry = sinks.firstOrNull { it.second === sink } ?: return
        sinks.remove(entry)
        runCatching { entry.first.removeSink(sink) }
    }

    // ---- Signalling socket -------------------------------------------------------------

    /** Keeps the calls socket open while the user is signed in. Safe to call repeatedly. */
    fun connect() {
        if (socketJob != null) return
        socketJob = scope.launch(Dispatchers.IO) {
            val backoff = com.example.commonground.core.network.Backoff()
            while (isActive) {
                val openedAt = System.currentTimeMillis()
                openSocket()
                if (!isActive) break
                delay(backoff.nextDelay(System.currentTimeMillis() - openedAt))
            }
        }
    }

    fun disconnect() {
        socketJob?.cancel()
        socketJob = null
        socket?.close(1000, null)
        socket = null
    }

    private suspend fun openSocket(): Int {
        val ticket = try {
            api.getWebSocketTicket().body()?.ticket
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not get socket ticket", e)
            null
        }
        if (ticket.isNullOrBlank()) return -1

        val request = Request.Builder()
            .url("${ApiClient.WS_BASE_URL}calls/?ticket=$ticket")
            .header("Origin", ApiClient.ORIGIN)
            .build()

        return suspendCancellableCoroutine { continuation ->
            val finished = AtomicBoolean(false)
            fun finish(code: Int) {
                if (finished.compareAndSet(false, true)) continuation.resumeWith(Result.success(code))
            }
            val ws = ApiClient.httpClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    socket = webSocket
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val raw = try {
                        gson.fromJson(text, JsonObject::class.java)
                    } catch (e: Exception) {
                        Log.w(TAG, "Ignoring unreadable call event", e)
                        null
                    } ?: return
                    // Group calls have their own events and their own ids, so they go to their own manager.
                    if (raw.str("type").orEmpty().startsWith("group_call.")) {
                        scope.launch { GroupCallManager.onSocketEvent(raw) }
                        return
                    }
                    val event = try {
                        gson.fromJson(raw, CallSocketEvent::class.java)
                    } catch (e: Exception) {
                        Log.w(TAG, "Ignoring unreadable call event", e)
                        null
                    } ?: return
                    scope.launch { onSocketEvent(event) }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, null)
                    finish(code)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "Calls socket failed (HTTP ${response?.code})", t)
                    finish(response?.code ?: -1)
                }
            })
            continuation.invokeOnCancellation {
                ws.cancel()
                finished.set(true)
            }
        }.also { socket = null }
    }

    private fun sendSignal(callId: Int, data: Map<String, Any>) {
        val payload = mapOf(
            "type" to "signal",
            "call_id" to callId,
            "data" to data,
            "device_id" to deviceId()
        )
        socket?.send(gson.toJson(payload))
    }

    private fun onSocketEvent(event: CallSocketEvent) {
        when (event.type) {
            "call.incoming" -> {
                val call = event.call ?: return
                if (_state.value.phase != Phase.IDLE) return
                setCall(call, Phase.INCOMING)
            }
            "call.update" -> event.call?.let { onCallUpdate(it) }
            "call.signal" -> onSignal(event)
            "call.error" -> event.detail?.let { toast(it) }
        }
    }

    private fun onCallUpdate(update: CallInfo) {
        val current = _state.value.call ?: return
        if (update.id != current.id) return
        _state.value = _state.value.copy(call = update)
        when (update.status) {
            "accepted" -> {
                // Only the caller sends the offer, and only once the callee has accepted.
                if (_state.value.phase == Phase.OUTGOING && isCaller(update)) {
                    _state.value = _state.value.copy(phase = Phase.CONNECTING)
                    val pc = createPeer() ?: return finish(t(R.string.call_could_not_start))
                    sendOffer(pc, update.id)
                }
            }
            "declined" -> finish(t(R.string.call_declined))
            "cancelled" -> finish(t(R.string.call_cancelled))
            "missed" -> finish(t(R.string.call_no_answer))
            "ended" -> finish(t(R.string.call_ended))
            "failed" -> finish(t(R.string.call_failed))
        }
    }

    private fun onSignal(event: CallSocketEvent) {
        val call = _state.value.call ?: return
        if (event.callId != call.id) return
        val data = event.data ?: return
        data.getAsJsonObject("sdp")?.let { sdp ->
            val type = sdp.str("type")
            val text = sdp.str("sdp") ?: return@let
            val pc = peer ?: return
            when (type) {
                "offer" -> handleOffer(pc, call.id, text)
                "answer" -> pc.setRemoteDescription(
                    callbacks(onSet = { remoteDescriptionSet = true; drainCandidates() }),
                    SessionDescription(SessionDescription.Type.ANSWER, text)
                )
            }
        }
        data.getAsJsonObject("candidate")?.let { c ->
            val candidate = IceCandidate(
                c.str("sdpMid") ?: "",
                c.get("sdpMLineIndex")?.takeUnless { it.isJsonNull }?.asInt ?: 0,
                c.str("candidate") ?: return@let
            )
            addRemoteCandidate(candidate)
        }
    }

    // ---- Call actions -------------------------------------------------------------------

    private fun performStart(conversationId: Int, video: Boolean) {
        scope.launch {
            try {
                val response = api.startCall(StartCallRequest(conversationId, if (video) "video" else "audio"))
                val body = response.body()
                val call = body?.call
                if (!response.isSuccessful || call == null) {
                    toast(failureText(response, t(R.string.call_could_not_start)))
                    return@launch
                }
                iceServers = toWebRtcServers(body.iceServers)
                setCall(call, Phase.OUTGOING)
                startLocalMedia(video)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "start call failed", e)
                toast(e.message ?: t(R.string.call_could_not_start))
            }
        }
    }

    private fun performAccept() {
        val call = _state.value.call ?: return
        scope.launch {
            try {
                val response = api.acceptCall(call.id, AcceptCallRequest(deviceId()))
                val body = response.body()
                if (!response.isSuccessful || body == null) {
                    toast(failureText(response, t(R.string.call_could_not_answer)))
                    finish(null)
                    return@launch
                }
                iceServers = toWebRtcServers(body.iceServers)
                _state.value = _state.value.copy(call = body.call ?: call, phase = Phase.CONNECTING)
                startLocalMedia(call.kind == "video")
                // The caller sends the offer; createPeer() here makes the answer ready to go.
                if (createPeer() == null) finish(t(R.string.call_could_not_start))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "accept call failed", e)
                toast(e.message ?: t(R.string.call_could_not_answer))
                finish(null)
            }
        }
    }

    // ---- WebRTC ------------------------------------------------------------------------

    internal fun factory(): PeerConnectionFactory {
        factory?.let { return it }
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext).createInitializationOptions()
        )
        val egl = eglBase ?: EglBase.create().also { eglBase = it }
        return PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
            .also { factory = it }
    }

    private fun startLocalMedia(video: Boolean) {
        val f = factory()
        val audio = f.createAudioSource(MediaConstraints())
        audioSource = audio
        localAudio = f.createAudioTrack("audio0", audio).also { it.setEnabled(!_state.value.muted) }

        if (video) {
            val enumerator = Camera2Enumerator(appContext)
            val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                ?: enumerator.deviceNames.firstOrNull()
            if (name != null) {
                val cam = enumerator.createCapturer(name, null)
                val helper = SurfaceTextureHelper.create("CaptureThread", eglContext())
                val source = f.createVideoSource(cam.isScreencast)
                cam.initialize(helper, appContext, source.capturerObserver)
                cam.startCapture(1280, 720, 30)
                capturer = cam
                surfaceHelper = helper
                videoSource = source
                localVideo = f.createVideoTrack("video0", source)
            }
        }
        audioManager()?.mode = AudioManager.MODE_IN_COMMUNICATION
        _state.value = _state.value.copy(localVideo = localVideo)
    }

    private fun createPeer(): PeerConnection? {
        peer?.let { return it }
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val pc = factory().createPeerConnection(config, observer()) ?: return null
        peer = pc
        localAudio?.let { pc.addTrack(it, listOf(STREAM_ID)) }
        localVideo?.let { pc.addTrack(it, listOf(STREAM_ID)) }
        return pc
    }

    private fun observer() = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit

        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
            scope.launch {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> {
                        iceRestartJob?.cancel()
                        iceRestartJob = null
                        val current = _state.value
                        if (current.call != null && current.phase != Phase.IN_CALL) {
                            _state.value = current.copy(
                                phase = Phase.IN_CALL,
                                connectedAtMs = System.currentTimeMillis()
                            )
                        }
                    }
                    // The network changed (Wi-Fi to mobile data, a weak signal): try to reconnect.
                    PeerConnection.IceConnectionState.DISCONNECTED -> scheduleIceRestart()
                    PeerConnection.IceConnectionState.FAILED -> hangUp(failed = true)
                    else -> Unit
                }
            }
        }

        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit

        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit

        override fun onIceCandidate(candidate: IceCandidate?) {
            val call = _state.value.call ?: return
            candidate ?: return
            sendSignal(call.id, mapOf("candidate" to mapOf(
                "sdpMid" to candidate.sdpMid,
                "sdpMLineIndex" to candidate.sdpMLineIndex,
                "candidate" to candidate.sdp
            )))
        }

        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit

        override fun onAddStream(stream: MediaStream?) = Unit

        override fun onRemoveStream(stream: MediaStream?) = Unit

        override fun onDataChannel(channel: DataChannel?) = Unit

        override fun onRenegotiationNeeded() = Unit

        override fun onTrack(transceiver: RtpTransceiver?) {
            val track = transceiver?.receiver?.track() as? VideoTrack ?: return
            scope.launch { _state.value = _state.value.copy(remoteVideo = track) }
        }
    }

    private fun sendOffer(pc: PeerConnection, callId: Int) {
        pc.createOffer(callbacks(onCreated = { offer ->
            pc.setLocalDescription(callbacks(onSet = {
                sendSignal(callId, mapOf("sdp" to mapOf("type" to "offer", "sdp" to offer.description)))
            }, onError = ::fail), offer)
        }, onError = ::fail), MediaConstraints())
    }

    private var iceRestartJob: Job? = null

    /**
     * When the connection drops mid-call, the caller sends a fresh offer with an ICE restart after a
     * short wait, so the call recovers on the new network instead of freezing. The callee answers it
     * through [handleOffer] like the first offer.
     */
    private fun scheduleIceRestart() {
        val call = _state.value.call ?: return
        if (!isCaller(call) || _state.value.phase != Phase.IN_CALL) return
        iceRestartJob?.cancel()
        iceRestartJob = scope.launch {
            delay(ICE_RESTART_DELAY_MS)
            val pc = peer ?: return@launch
            if (pc.iceConnectionState() != PeerConnection.IceConnectionState.DISCONNECTED) return@launch
            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
            val quietError: (String) -> Unit = { Log.w(TAG, "ICE restart step failed: $it") }
            pc.createOffer(callbacks(onCreated = { offer ->
                pc.setLocalDescription(callbacks(onSet = {
                    sendSignal(call.id, mapOf("sdp" to mapOf("type" to "offer", "sdp" to offer.description)))
                }, onError = quietError), offer)
            }, onError = quietError), constraints)
        }
    }

    private fun handleOffer(pc: PeerConnection, callId: Int, sdp: String) {
        pc.setRemoteDescription(callbacks(onSet = {
            remoteDescriptionSet = true
            drainCandidates()
            pc.createAnswer(callbacks(onCreated = { answer ->
                pc.setLocalDescription(callbacks(onSet = {
                    sendSignal(callId, mapOf("sdp" to mapOf("type" to "answer", "sdp" to answer.description)))
                }, onError = ::fail), answer)
            }, onError = ::fail), MediaConstraints())
        }, onError = ::fail), SessionDescription(SessionDescription.Type.OFFER, sdp))
    }

    private fun addRemoteCandidate(candidate: IceCandidate) {
        val pc = peer ?: return
        if (remoteDescriptionSet) pc.addIceCandidate(candidate) else pendingCandidates.add(candidate)
    }

    private fun drainCandidates() {
        val pc = peer ?: return
        pendingCandidates.forEach { pc.addIceCandidate(it) }
        pendingCandidates.clear()
    }

    private fun fail(message: String) {
        Log.w(TAG, "WebRTC step failed: $message")
        finish(t(R.string.call_failed))
    }

    // ---- Teardown and helpers -----------------------------------------------------------

    /** Ends the local call, releases the media and returns to idle. [message] is shown as a toast. */
    private fun finish(message: String?) {
        message?.let { toast(it) }
        scope.launch {
            sinks.forEach { (track, sink) -> runCatching { track.removeSink(sink) } }
            sinks.clear()
            peer?.close()
            peer?.dispose()
            peer = null
            capturer?.let { runCatching { it.stopCapture() }; it.dispose() }
            capturer = null
            surfaceHelper?.dispose()
            surfaceHelper = null
            localVideo?.dispose()
            localVideo = null
            videoSource?.dispose()
            videoSource = null
            localAudio?.dispose()
            localAudio = null
            audioSource?.dispose()
            audioSource = null
            remoteDescriptionSet = false
            pendingCandidates.clear()
            iceRestartJob?.cancel()
            iceRestartJob = null
            audioManager()?.let {
                routeToSpeaker(it, false)
                it.mode = AudioManager.MODE_NORMAL
            }
            _state.value = CallState()
        }
    }

    private fun setCall(call: CallInfo, phase: Phase) {
        val me = SessionManager.currentUsername
        val peerPerson = if (call.caller?.username == me) call.callee else call.caller
        _state.value = CallState(
            phase = phase,
            call = call,
            video = call.kind == "video",
            peerName = peerPerson?.displayName?.ifBlank { peerPerson.username } ?: peerPerson?.username ?: ""
        )
    }

    private fun isCaller(call: CallInfo): Boolean = call.caller?.username == SessionManager.currentUsername

    internal fun callbacks(
        onCreated: (SessionDescription) -> Unit = {},
        onSet: () -> Unit = {},
        onError: (String) -> Unit = ::fail
    ): SdpObserver = object : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {
            if (desc != null) onCreated(desc)
        }

        override fun onSetSuccess() = onSet()

        override fun onCreateFailure(error: String?) = onError(error ?: "create failed")

        override fun onSetFailure(error: String?) = onError(error ?: "set failed")
    }

    internal fun toWebRtcServers(configs: List<IceServerConfig>?): List<PeerConnection.IceServer> =
        configs.orEmpty().mapNotNull { cfg ->
            val urls = when (val u = cfg.urls) {
                null -> emptyList()
                is JsonArray -> u.map { it.asString }
                else -> listOf(u.asString)
            }
            if (urls.isEmpty()) return@mapNotNull null
            val builder = PeerConnection.IceServer.builder(urls)
            cfg.username?.takeIf { it.isNotBlank() }?.let { builder.setUsername(it) }
            cfg.credential?.takeIf { it.isNotBlank() }?.let { builder.setPassword(it) }
            builder.createIceServer()
        }

    internal fun deviceId(): String {
        val prefs = appContext.getSharedPreferences("calls", Context.MODE_PRIVATE)
        return prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
    }

    private fun audioManager(): AudioManager? =
        if (::appContext.isInitialized) appContext.getSystemService(AudioManager::class.java) else null

    internal fun toast(message: String) {
        if (!::appContext.isInitialized) return
        scope.launch { Toast.makeText(appContext, message, Toast.LENGTH_LONG).show() }
    }

    private fun failureText(response: RetrofitResponse<*>, fallback: String): String {
        val raw = response.errorBody()?.string()
        val detail = try {
            gson.fromJson(raw, JsonObject::class.java)?.get("detail")?.asString
        } catch (e: Exception) {
            null
        }
        return detail ?: fallback
    }

    private fun JsonElement.str(): String? = takeUnless { it.isJsonNull }?.asString

    private fun JsonObject.str(key: String): String? = get(key)?.str()
}
