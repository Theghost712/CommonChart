package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

data class CommunityPage(
    val count: Int = 0,
    val next: String? = null,
    val results: List<Community> = emptyList()
)

data class Community(
    val id: Int,
    val name: String = "",
    val description: String = "",
    val visibility: String = "public",
    @SerializedName("members_count")
    val membersCount: Int = 0,
    @SerializedName("is_member")
    val isMember: Boolean = false,
    /** "owner", "admin", "moderator" or "member" for active members; null otherwise. */
    @SerializedName("my_role")
    val myRole: String? = null,
    /** "active", "pending" or null when there is no membership. */
    @SerializedName("membership_status")
    val membershipStatus: String? = null,
    @SerializedName("approval_status")
    val approvalStatus: String = "approved"
)

/** GET /communities/{id}/chat/: the announcement chat and the community's group chats. */
data class CommunityChatInfo(
    @SerializedName("community_id")
    val communityId: Int = 0,
    @SerializedName("can_manage")
    val canManage: Boolean = false,
    val announcement: AnnouncementChat? = null,
    val groups: List<ChatGroup> = emptyList()
)

data class AnnouncementChat(
    val id: Int,
    val title: String = "",
    @SerializedName("can_post")
    val canPost: Boolean = false
)

data class ChatGroup(
    val id: Int,
    val title: String = "",
    @SerializedName("member_count")
    val memberCount: Int = 0,
    @SerializedName("is_member")
    val isMember: Boolean = false
)

/** One active member of a community, from GET /communities/{id}/members/. */
data class CommunityMemberItem(
    val id: Int = 0,
    @SerializedName("user_id")
    val userId: Int = 0,
    val username: String = "",
    @SerializedName("display_name")
    val displayName: String = "",
    val role: String = "member",
    val status: String = "active"
)

data class CreateCommunityRequest(
    val name: String,
    val description: String,
    val visibility: String
)

data class CreateGroupRequest(
    val title: String,
    @SerializedName("member_ids")
    val memberIds: List<Int>
)
