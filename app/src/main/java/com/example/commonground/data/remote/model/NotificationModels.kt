package com.example.commonground.data.remote.model

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName

/** One page of GET api/v1/notifications/ (page size 20 on the server). */
data class UnreadNotificationCount(@SerializedName("unread_count") val unreadCount: Int = 0)

data class NotificationPage(
    val count: Int = 0,
    val next: String? = null,
    val results: List<NotificationItem> = emptyList()
)

data class NotificationItem(
    val id: Int,
    @SerializedName("notification_type") val notificationType: String = "",
    val title: String = "",
    val body: String = "",
    @SerializedName("target_url") val targetUrl: String = "",
    /** Extra fields, e.g. `conversation_id` for chat messages. */
    val data: JsonObject? = null,
    @SerializedName("actor_username") val actorUsername: String? = null,
    @SerializedName("is_read") val isRead: Boolean = false,
    @SerializedName("created_at") val createdAt: String = ""
)
