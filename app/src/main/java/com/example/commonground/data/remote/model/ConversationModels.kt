package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

data class ConversationPage(
    val count: Int = 0,
    val next: String? = null,
    val previous: String? = null,
    val results: List<Conversation> = emptyList()
)

data class Conversation(
    val id: Int,
    @SerializedName("conversation_type")
    val conversationType: String = "direct",

    @SerializedName("display_title")
    val displayTitle: String = "",

    val title: String? = null,

    @SerializedName("last_message")
    val lastMessage: ChatMessage? = null,

    @SerializedName("unread_count")
    val unreadCount: Int = 0,

    @SerializedName("other_user")
    val otherUser: ChatUser? = null,

    val members: List<ConversationMember> = emptyList(),

    @SerializedName("updated_at")
    val updatedAt: String? = null
)

data class ChatMessage(
    val id: Int,
    val body: String = "",
    val preview: String? = null,
    val kind: String = "text",

    @SerializedName("sender_username")
    val senderUsername: String? = null,

    @SerializedName("sender_display_name")
    val senderDisplayName: String? = null,

    @SerializedName("created_at")
    val createdAt: String? = null
)

data class ChatUser(
    val id: Int,
    val username: String = "",

    @SerializedName("first_name")
    val firstName: String = "",

    @SerializedName("last_name")
    val lastName: String = "",

    @SerializedName("display_name")
    val displayName: String = "",

    @SerializedName("avatar_url")
    val avatarUrl: String? = null
)

data class ConversationMember(
    val id: Int,
    val user: ChatUser? = null,
    val role: String? = null
)

data class MessagePage(
    val count: Int = 0,
    val next: String? = null,
    val previous: String? = null,
    val results: List<MessageItem> = emptyList()
)

data class MessageItem(
    val id: Int,
    val conversation: Int,
    val sender: Int,
    @SerializedName("sender_username")
    val senderUsername: String? = null,
    @SerializedName("sender_display_name")
    val senderDisplayName: String? = null,
    val body: String = "",
    val preview: String? = null,
    @SerializedName("created_at")
    val createdAt: String? = null
)

data class SendMessageRequest(
    val body: String
)
