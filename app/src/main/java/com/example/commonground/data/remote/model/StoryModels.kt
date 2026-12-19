package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** One story, as returned by /api/v1/stories/ and the tray. */
data class StoryItem(
    val id: Int,
    @SerializedName("media_type") val mediaType: String = "text",
    @SerializedName("media_url") val mediaUrl: String? = null,
    @SerializedName("thumbnail_url") val thumbnailUrl: String? = null,
    val text: String = "",
    val background: String = "violet",
    @SerializedName("duration_ms") val durationMs: Int = 5000,
    val audience: String = "followers",
    val font: String = "sans",
    @SerializedName("allow_reshare") val allowReshare: Boolean = true,
    val processing: String = "",
    val seen: Boolean = false,
    @SerializedName("view_count") val viewCount: Int? = null,
    @SerializedName("is_own") val isOwn: Boolean = false,
    /** Track name for a music status, "Voice status" for a recording. */
    val title: String = "",
    @SerializedName("my_reaction") val myReaction: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)

/** A person returned by the people search (used to pick who a story is hidden from or shared with). */
data class PersonSearchItem(
    val id: Int = 0,
    val username: String = "",
    @SerializedName("display_name") val displayName: String = "",
    @SerializedName("avatar_url") val avatarUrl: String? = null,
)

data class PeoplePage(val results: List<PersonSearchItem> = emptyList())

data class StoryTrayUser(
    val username: String = "",
    @SerializedName("display_name") val displayName: String = "",
    @SerializedName("avatar_url") val avatarUrl: String? = null,
)

/** One person in the stories tray with their active stories. */
data class StoryTrayEntry(
    val user: StoryTrayUser,
    val stories: List<StoryItem> = emptyList(),
    @SerializedName("all_seen") val allSeen: Boolean = false,
)

data class StoryReplyRequest(val body: String)

data class StoryReactionRequest(val emoji: String)

data class StoryReactionResponse(@SerializedName("my_reaction") val myReaction: String? = null)

data class AiPictureRequest(val prompt: String)

/** Counts for the Status privacy screen (GET /stories/privacy/). */
data class StoryPrivacySummary(
    @SerializedName("my_contacts") val myContacts: Int = 0,
    val except: Int = 0,
    @SerializedName("close_friends") val closeFriends: Int = 0,
    @SerializedName("allow_reshare") val allowReshare: Boolean = true,
)

data class StoryPreferences(@SerializedName("allow_reshare") val allowReshare: Boolean = true)
