package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** The group's invite link. [url] is null until an owner or admin creates one. */
data class InviteLinkResponse(val url: String? = null)

data class JoinGroupResponse(
    @SerializedName("conversation_id")
    val conversationId: Int = 0,
    val joined: Boolean = false
)

data class MuteRequest(val duration: String)

data class MuteResponse(
    @SerializedName("muted_until")
    val mutedUntil: String? = null
)

data class AddMembersRequest(
    @SerializedName("member_ids")
    val memberIds: List<Int>
)

data class ReportRequest(
    @SerializedName("target_type")
    val targetType: String,
    @SerializedName("target_id")
    val targetId: Int,
    val reason: String,
    val details: String = ""
)
