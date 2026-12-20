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

    /** This member's mute, as an ISO time, or null when notifications are on. */
    @SerializedName("my_muted_until")
    val myMutedUntil: String? = null,

    val members: List<ConversationMember> = emptyList(),

    @SerializedName("updated_at")
    val updatedAt: String? = null,

    /** Disappearing messages: seconds before new messages vanish (0 = off). */
    @SerializedName("disappear_seconds")
    val disappearSeconds: Int = 0,

    /** Community chats: the announcement chat, where only community admins can post. */
    @SerializedName("is_announcement")
    val isAnnouncement: Boolean = false,
    @SerializedName("can_post")
    val canPost: Boolean = true,
    val community: Int? = null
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
    /** "text", "photo", "voice", "video", "post" or "system". */
    val kind: String = "text",
    /** True when the text was end-to-end encrypted. [ciphertext] is then what the server holds. */
    val encrypted: Boolean = false,
    val ciphertext: String = "",
    @SerializedName("key_epoch")
    val keyEpoch: Int? = null,
    @SerializedName("media_url")
    val mediaUrl: String? = null,
    @SerializedName("thumb_url")
    val thumbUrl: String? = null,
    @SerializedName("duration_ms")
    val durationMs: Int? = null,
    @SerializedName("is_deleted")
    val isDeleted: Boolean = false,
    /** The sender's tick: "sent" (one grey tick), "delivered" (two grey) or "read" (two blue). */
    val status: String = "sent",
    /** Files: the name to show and save as. */
    @SerializedName("file_name")
    val fileName: String? = null,
    /** Location messages. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Event messages: the community event that was shared. */
    @SerializedName("shared_event")
    val sharedEvent: ChatEventSummary? = null,
    /** Set on this phone after an encrypted message is opened. Never sent by or to the server. */
    @Transient
    val decrypted: com.example.commonground.e2ee.SealedPayload? = null,
    /** Poll messages: the question, options and vote counts. */
    val poll: ChatPoll? = null,
    /** Emoji reactions: the viewer's own choice and the count for each emoji. */
    val reactions: MessageReactions? = null,
    /** How many people in the chat have read this message (for Message info). */
    @SerializedName("read_count")
    val readCount: Int = 0,
    @SerializedName("created_at")
    val createdAt: String? = null
)

data class ChatEventSummary(
    val id: Int = 0,
    val title: String = "",
    @SerializedName("starts_at")
    val startsAt: String = "",
    val location: String = "",
    val community: String = "",
    val cancelled: Boolean = false
)

data class ChatPoll(
    val id: Int = 0,
    val question: String = "",
    @SerializedName("allows_multiple")
    val allowsMultiple: Boolean = false,
    val options: List<ChatPollOption> = emptyList()
)

data class ChatPollOption(
    val id: Int = 0,
    val text: String = "",
    val votes: Int = 0,
    /** True when the signed-in user chose this option. */
    val mine: Boolean = false
)

data class LocationRequest(
    val latitude: Double,
    val longitude: Double
)

data class ShareEventRequest(
    @SerializedName("event_id")
    val eventId: Int,
    val caption: String = ""
)

data class CreatePollRequest(
    val question: String,
    val options: List<String>,
    @SerializedName("allows_multiple")
    val allowsMultiple: Boolean
)

data class PollVoteRequest(
    @SerializedName("option_ids")
    val optionIds: List<Int>
)

/** A community event as listed by /api/v1/events/. */
data class EventItem(
    val id: Int = 0,
    val title: String = "",
    @SerializedName("starts_at")
    val startsAt: String = "",
    val location: String = "",
    @SerializedName("community_name")
    val communityName: String = "",
    val status: String = "scheduled"
)

data class EventPage(
    val count: Int = 0,
    val results: List<EventItem> = emptyList()
)

data class SendMessageRequest(
    val body: String,
    val kind: String = "text",
    val encrypted: Boolean = false,
    val ciphertext: String = "",
    @SerializedName("key_epoch")
    val keyEpoch: Int? = null
)

data class WebSocketTicketResponse(
    val ticket: String = ""
)

/**
 * An event pushed over /ws/chat/{id}/.
 * "message.created" carries [message]; "poll.updated" carries [messageId] and [poll].
 */
data class ChatSocketEvent(
    val type: String = "",
    val username: String? = null,
    val message: MessageItem? = null,
    @SerializedName("message_id")
    val messageId: Int? = null,
    val poll: ChatPoll? = null,
    /** "message.read" and "message.delivered": the messages affected. */
    @SerializedName("message_ids")
    val messageIds: List<Int> = emptyList(),
    @SerializedName("user_id")
    val userId: Int? = null,
    /** "typing": true while the person is typing, false when they stop. */
    @SerializedName("is_typing")
    val isTyping: Boolean? = null,
    /** "message.reactions": the new counts. The socket does not say which emoji this viewer chose. */
    val reactions: MessageReactions? = null
)

data class MarkReadResponse(
    @SerializedName("marked_read")
    val markedRead: Int =0,
    @SerializedName("user_Id")
    val userId: Int = 0,
    val username: String = "",
    @SerializedName("message_ids")
    val messageIds: List<Int> = emptyList()
)

data class MessageReactions(
    val mine: String? = null,
    val counts: List<ReactionCount> = emptyList()
)

data class ReactionCount(
    val emoji: String = "",
    val count: Int = 0
)

data class ReactionRequest(
    val emoji: String
)

