package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** The signed-in user's profile, from /api/v1/auth/profile/. */
data class UserProfile(
    val id: Int = 0,
    val username: String = "",
    val email: String = "",
    @SerializedName("first_name") val firstName: String = "",
    @SerializedName("last_name") val lastName: String = "",
    @SerializedName("date_joined") val dateJoined: String? = null,
    val bio: String = "",
    val country: String = "",
    @SerializedName("preferred_language") val preferredLanguage: String = "en",
    val interests: String = "",
    @SerializedName("avatar_url") val avatarUrl: String = "",
    val website: String = "",
    @SerializedName("is_private") val isPrivate: Boolean = false,
    @SerializedName("discoverable_by_contacts") val discoverableByContacts: Boolean = false,
    @SerializedName("phone_number") val phoneNumber: String = "",
    @SerializedName("invite_link") val inviteLink: String = ""
)

/** Fields the user can change. Sent as a PATCH, so only these fields are updated. */
data class ProfileUpdate(
    @SerializedName("first_name") val firstName: String,
    @SerializedName("last_name") val lastName: String,
    val bio: String,
    val country: String,
    @SerializedName("preferred_language") val preferredLanguage: String,
    val interests: String,
    @SerializedName("avatar_url") val avatarUrl: String,
    val website: String,
    @SerializedName("is_private") val isPrivate: Boolean,
    @SerializedName("discoverable_by_contacts") val discoverableByContacts: Boolean,
    /** Only sent when the phone number changes; null is left out of the request. */
    @SerializedName("phone_number") val phoneNumber: String? = null
)

/** Notification switches, from /api/v1/notifications/preferences/. */
data class NotificationPreferences(
    @SerializedName("messages_enabled") val messagesEnabled: Boolean = true,
    @SerializedName("discussions_enabled") val discussionsEnabled: Boolean = true,
    @SerializedName("communities_enabled") val communitiesEnabled: Boolean = true,
    @SerializedName("mentions_enabled") val mentionsEnabled: Boolean = true,
    @SerializedName("system_enabled") val systemEnabled: Boolean = true,
    @SerializedName("social_enabled") val socialEnabled: Boolean = true,
    @SerializedName("sound_enabled") val soundEnabled: Boolean = true,
    @SerializedName("popup_enabled") val popupEnabled: Boolean = true,
    @SerializedName("email_digest_enabled") val emailDigestEnabled: Boolean = true
)

/** Two-step verification state, from /api/v1/auth/2fa/. */
data class TwoFactorStatus(
    val enabled: Boolean = false,
    @SerializedName("recovery_codes_left") val recoveryCodesLeft: Int = 0
)

/** Body for /api/v1/auth/password/change/. */
data class PasswordChangeRequest(
    @SerializedName("current_password") val currentPassword: String,
    @SerializedName("new_password") val newPassword: String,
    @SerializedName("new_password_confirm") val newPasswordConfirm: String
)
