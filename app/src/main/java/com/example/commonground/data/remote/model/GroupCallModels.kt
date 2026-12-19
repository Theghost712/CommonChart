package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** Someone in a group call. `device_id` is the phone or browser tab they joined from. */
data class GroupCallParticipant(
    val id: Int = 0,
    val username: String = "",
    @SerializedName("display_name") val displayName: String = "",
    @SerializedName("device_id") val deviceId: String = "",
    @SerializedName("joined_at") val joinedAt: String? = null
)

/** A call in a group chat, as the group-call API describes it. */
data class GroupCallInfo(
    val id: Int = 0,
    @SerializedName("conversation_id") val conversationId: Int = 0,
    @SerializedName("conversation_title") val conversationTitle: String = "",
    val kind: String = "audio",
    val status: String = "live",
    @SerializedName("started_by") val startedBy: CallPerson? = null,
    val participants: List<GroupCallParticipant> = emptyList()
)

data class GroupCallResponse(
    val call: GroupCallInfo? = null,
    @SerializedName("ice_servers") val iceServers: List<IceServerConfig>? = null,
    val detail: String? = null
)

data class GroupCallStartRequest(
    @SerializedName("conversation_id") val conversationId: Int,
    val kind: String,
    @SerializedName("device_id") val deviceId: String
)

data class GroupCallDeviceRequest(@SerializedName("device_id") val deviceId: String)

data class GroupCallActiveResponse(val calls: List<GroupCallInfo> = emptyList())
