package com.example.commonground.calls

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.model.GroupCallDeviceRequest
import com.example.commonground.data.remote.model.GroupCallInfo
import com.example.commonground.data.remote.model.GroupCallResponse
import com.example.commonground.data.remote.model.GroupCallStartRequest
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import retrofit2.Response as RetrofitResponse

private const val TAG = "GroupCallManager"
private const val STREAM_ID = "commonground-group"
private const val HEARTBEAT_MS = 20_000L

/**
 * Voice calls in group chats, matching the backend's group calls (apps/calls/group.py).
 *
 * The call is a full mesh: every participant has one audio connection to every other one.
 * Whoever joins sends an offer to everyone already in the call, and they answer. Offers,
 * answers and ICE candidates go over the calls socket as `group_signal` frames, which the
 * server relays only between active participants. Joining and leaving use the REST API, and
 * a heartbeat keeps the seat alive.
 */
object GroupCallManager {

    enum class Phase { IDLE, IN_CALL }

    data class State(
        val phase: Phase = Phase.IDLE,
        val call: GroupCallInfo? = null,
        val muted: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Live group calls by chat id, so each chat can show a "join" banner. */
    private val _live = MutableStateFlow<Map<Int, GroupCallInfo>>(emptyMap())
    val live: StateFlow<Map<Int, GroupCallInfo>> = _live.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val gson = Gson()
    private val api get() = ApiClient.service

    private var iceServers: List<org.webrtc.PeerConnection.IceServer> = emptyList()
    private var myDevice = ""
    private var audioSource: AudioSource? = null
    private var localAudio: AudioTrack? = null
    private var heartbeat: Job? = null
    private val peers = mutableMapOf<Int, Peer>()

    /** One connection to one other participant. Candidates wait until the remote description is set. */
    private class Peer(val pc: PeerConnection) {
        var remoteSet = false
        val pending = mutableListOf<IceCandidate>()

        fun close() {
            runCatching { pc.close() }
            runCatching { pc.dispose() }
        }
    }

    fun isBusy(): Boolean = _state.value.phase != Phase.IDLE

    // ---- Public actions ----------------------------------------------------------------

    /** Starts the voice call in a chat, or joins the one already running there. */
    fun requestJoin(conversationId: Int) {
        if (isBusy() || CallManager.isBusy()) {
            CallManager.toast(t(R.string.group_call_busy))
            return
        }
        CallManager.requestPermission(video = false) { performJoin(conversationId) }
    }

    fun hangUp() {
        val call = _state.value.call ?: return
        val device = myDevice
        scope.launch {
            try {
                api.leaveGroupCall(call.id, GroupCallDeviceRequest(device))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "leave failed", e)
            }
        }
        teardown()
    }

    fun toggleMute() {
        val muted = !_state.value.muted
        localAudio?.setEnabled(!muted)
        _state.value = _state.value.copy(muted = muted)
    }

    /** Loads the live group calls in the signed-in user's chats. */
    fun refreshLive() {
        scope.launch {
            try {
                val response = api.getActiveGroupCalls()
                val calls = response.body()?.calls ?: return@launch
                _live.value = calls.associateBy { it.conversationId }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "could not load live group calls", e)
            }
        }
    }

    /** Socket frames with a type starting `group_call.`, already parsed from JSON. */
    fun onSocketEvent(raw: JsonObject) {
        when (raw.str("type")) {
            "group_call.started", "group_call.update" -> {
                val info = raw.get("call")?.takeUnless { it.isJsonNull }?.let { gson.fromJson(it, GroupCallInfo::class.java) }
                    ?: return
                if (raw.str("type") == "group_call.started") maybeNotifyStarted(info)
                onCallUpdate(info)
            }
            "group_call.signal" -> onSignal(raw)
            "group_call.error" -> raw.str("detail")?.let { CallManager.toast(it) }
        }
    }

    // ---- Joining and leaving -----------------------------------------------------------

    private fun performJoin(conversationId: Int) {
        scope.launch {
            val device = CallManager.deviceId()
            try {
                val response = api.startGroupCall(GroupCallStartRequest(conversationId, "audio", device))
                val body = response.body()
                val call = body?.call
                if (!response.isSuccessful || call == null) {
                    CallManager.toast(failureText(response, t(R.string.call_could_not_start)))
                    return@launch
                }
                myDevice = device
                iceServers = CallManager.toWebRtcServers(body.iceServers)
                startLocalAudio()
                _state.value = State(Phase.IN_CALL, call, muted = false)
                rememberLive(call)
                GroupCallAlerts.cancel(CallManager.context(), conversationId)
                val me = call.participants.firstOrNull { it.username == SessionManager.currentUsername }?.id
                // Joining: send an offer to everyone already in the call. They answer us.
                call.participants.filter { it.id != me }.forEach { other ->
                    makePeer(other.id)?.let { sendOffer(other.id, it) }
                }
                startHeartbeat()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "join group call failed", e)
                CallManager.toast(e.message ?: t(R.string.call_could_not_start))
                teardown()
            }
        }
    }

    /** Frees the microphone and every connection, and returns to idle. */
    private fun teardown() {
        heartbeat?.cancel()
        heartbeat = null
        peers.values.forEach { it.close() }
        peers.clear()
        localAudio?.dispose()
        localAudio = null
        audioSource?.dispose()
        audioSource = null
        audioManager()?.let {
            CallManager.routeToSpeaker(it, false)
            it.mode = AudioManager.MODE_NORMAL
        }
        _state.value = State()
    }

    private fun startHeartbeat() {
        heartbeat?.cancel()
        heartbeat = scope.launch {
            while (isActive) {
                delay(HEARTBEAT_MS)
                val call = _state.value.call ?: return@launch
                try {
                    val response = api.groupCallHeartbeat(call.id, GroupCallDeviceRequest(myDevice))
                    if (response.code() == 410) {
                        // The server dropped our seat (for example, we were silent too long).
                        CallManager.toast(t(R.string.group_call_removed))
                        teardown()
                        return@launch
                    }
                    response.body()?.call?.let { onCallUpdate(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "heartbeat failed", e)
                }
            }
        }
    }

    // ---- Call updates from the server --------------------------------------------------

    private fun rememberLive(info: GroupCallInfo) {
        val current = _live.value
        _live.value = if (info.status == "live") current + (info.conversationId to info) else current - info.conversationId
    }

    /** Someone else started a call in a chat you're not already in or looking at: pop up. */
    private fun maybeNotifyStarted(info: GroupCallInfo) {
        val context = CallManager.context()
        val starter = info.startedBy?.username
        if (info.status != "live" || starter == null || starter == SessionManager.currentUsername) return
        if (isBusy() || CallManager.isBusy() || GroupCallAlerts.isChatOpen(info.conversationId)) return
        GroupCallAlerts.showIncoming(context, info)
    }

    private fun onCallUpdate(info: GroupCallInfo) {
        rememberLive(info)
        if (info.status != "live") GroupCallAlerts.cancel(CallManager.context(), info.conversationId)
        val current = _state.value.call ?: return
        if (info.id != current.id || !isBusy()) return
        if (info.status != "live") {
            teardown()
            CallManager.toast(t(R.string.group_call_ended))
            return
        }
        _state.value = _state.value.copy(call = info)
        // Anyone who left: close their connection.
        val present = info.participants.map { it.id }.toSet()
        peers.keys.filter { it !in present }.forEach { id -> peers.remove(id)?.close() }
    }

    // ---- Signalling --------------------------------------------------------------------

    private fun onSignal(raw: JsonObject) {
        val call = _state.value.call ?: return
        if (raw.int("group_call_id") != call.id) return
        val from = raw.int("from") ?: return
        val data = raw.get("data")?.takeUnless { it.isJsonNull }?.asJsonObject ?: return

        data.get("sdp")?.takeUnless { it.isJsonNull }?.asJsonObject?.let { sdp ->
            val text = sdp.str("sdp") ?: return@let
            when (sdp.str("type")) {
                "offer" -> handleOffer(from, text)
                "answer" -> peers[from]?.let { peer ->
                    peer.pc.setRemoteDescription(
                        CallManager.callbacks(onSet = { scope.launch { peer.remoteSet = true; drain(peer) } }, onError = ::fail),
                        SessionDescription(SessionDescription.Type.ANSWER, text)
                    )
                }
            }
        }
        data.get("candidate")?.takeUnless { it.isJsonNull }?.asJsonObject?.let { c ->
            val candidate = IceCandidate(
                c.str("sdpMid") ?: "",
                c.get("sdpMLineIndex")?.takeUnless { it.isJsonNull }?.asInt ?: 0,
                c.str("candidate") ?: return@let
            )
            peers[from]?.let { addCandidate(it, candidate) }
        }
    }

    private fun handleOffer(from: Int, sdp: String) {
        peers.remove(from)?.close()
        val peer = makePeer(from) ?: return
        peer.pc.setRemoteDescription(CallManager.callbacks(onSet = {
            scope.launch { peer.remoteSet = true; drain(peer) }
            peer.pc.createAnswer(CallManager.callbacks(onCreated = { answer ->
                peer.pc.setLocalDescription(CallManager.callbacks(onSet = {
                    sendSignal(from, mapOf("sdp" to mapOf("type" to "answer", "sdp" to answer.description)))
                }, onError = ::fail), answer)
            }, onError = ::fail), MediaConstraints())
        }, onError = ::fail), SessionDescription(SessionDescription.Type.OFFER, sdp))
    }

    private fun sendOffer(userId: Int, peer: Peer) {
        peer.pc.createOffer(CallManager.callbacks(onCreated = { offer ->
            peer.pc.setLocalDescription(CallManager.callbacks(onSet = {
                sendSignal(userId, mapOf("sdp" to mapOf("type" to "offer", "sdp" to offer.description)))
            }, onError = ::fail), offer)
        }, onError = ::fail), MediaConstraints())
    }

    private fun addCandidate(peer: Peer, candidate: IceCandidate) {
        if (peer.remoteSet) peer.pc.addIceCandidate(candidate) else peer.pending.add(candidate)
    }

    private fun drain(peer: Peer) {
        peer.pending.forEach { peer.pc.addIceCandidate(it) }
        peer.pending.clear()
    }

    private fun sendSignal(userId: Int, data: Map<String, Any>) {
        val call = _state.value.call ?: return
        val payload = mapOf(
            "type" to "group_signal",
            "group_call_id" to call.id,
            "to" to userId,
            "data" to data,
            "device_id" to myDevice
        )
        CallManager.sendRaw(gson.toJson(payload))
    }

    // ---- WebRTC ------------------------------------------------------------------------

    private fun startLocalAudio() {
        val f = CallManager.factory()
        val source = f.createAudioSource(MediaConstraints())
        audioSource = source
        localAudio = f.createAudioTrack("group-audio0", source).also { it.setEnabled(!_state.value.muted) }
        audioManager()?.mode = AudioManager.MODE_IN_COMMUNICATION
    }

    private fun makePeer(userId: Int): Peer? {
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val pc = CallManager.factory().createPeerConnection(config, observer(userId)) ?: run {
            Log.w(TAG, "could not create a connection to user $userId")
            return null
        }
        localAudio?.let { pc.addTrack(it, listOf(STREAM_ID)) }
        return Peer(pc).also { peers[userId] = it }
    }

    private fun observer(userId: Int) = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit

        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
            Log.d(TAG, "connection to user $userId: $state")
            if (state == PeerConnection.IceConnectionState.FAILED) {
                // This one pair failed. The others keep going.
                Log.w(TAG, "connection to user $userId failed")
                scope.launch { peers.remove(userId)?.close() }
            }
        }

        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit

        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit

        override fun onIceCandidate(candidate: IceCandidate?) {
            candidate ?: return
            sendSignal(userId, mapOf("candidate" to mapOf(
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

        override fun onTrack(transceiver: RtpTransceiver?) = Unit
    }

    private fun fail(message: String) {
        // One failed step costs one connection, not the whole call.
        Log.w(TAG, "group call WebRTC step failed: $message")
    }

    // ---- Helpers -----------------------------------------------------------------------

    private fun audioManager(): AudioManager? =
        CallManager.context().getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private fun failureText(response: RetrofitResponse<*>, fallback: String): String {
        val raw = response.errorBody()?.string()
        val detail = try {
            gson.fromJson(raw, GroupCallResponse::class.java)?.detail
        } catch (e: Exception) {
            null
        }
        return detail ?: fallback
    }

    private fun JsonObject.str(key: String): String? =
        get(key)?.takeUnless { it.isJsonNull }?.asString

    private fun JsonObject.int(key: String): Int? =
        get(key)?.takeUnless { it.isJsonNull }?.asInt
}
