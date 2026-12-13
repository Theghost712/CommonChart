package com.example.commonground.data.remote.model

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName

/** Someone on a call. */
data class CallPerson(
    val id: Int = 0,
    val username: String = "",
    @SerializedName("display_name") val displayName: String = ""
)

/** One voice or video call, as the calls API describes it. */
data class CallInfo(
    val id: Int = 0,
    @SerializedName("conversation_id") val conversationId: Int = 0,
    val kind: String = "audio",
    val status: String = "ringing",
    val caller: CallPerson? = null,
    val callee: CallPerson? = null,
    @SerializedName("answered_device") val answeredDevice: String = ""
)

/** A STUN or TURN server. `urls` is a string or a list of strings. */
data class IceServerConfig(
    val urls: JsonElement? = null,
    val username: String? = null,
    val credential: String? = null
)

data class CallStateResponse(
    val call: CallInfo? = null,
    @SerializedName("ice_servers") val iceServers: List<IceServerConfig>? = null
)

data class ActiveCallResponse(val call: CallInfo? = null)

data class StartCallRequest(
    @SerializedName("conversation_id") val conversationId: Int,
    val kind: String
)

data class AcceptCallRequest(@SerializedName("device_id") val deviceId: String)

data class EndCallRequest(val failed: Boolean = false)

/** Messages pushed over /ws/calls/: call.incoming, call.update, call.signal, call.error. */
data class CallSocketEvent(
    val type: String = "",
    val call: CallInfo? = null,
    @SerializedName("call_id") val callId: Int? = null,
    val data: JsonObject? = null,
    val from: Int? = null,
    @SerializedName("device_id") val deviceId: String? = null,
    val detail: String? = null
)
