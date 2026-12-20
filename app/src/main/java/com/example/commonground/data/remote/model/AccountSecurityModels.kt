package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** GET /api/v1/auth/me/: who is signed in. The username here is the one the server uses everywhere. */
data class CurrentUser(
    val id: Int = 0,
    val username: String = "",
    val email: String = "",
    @SerializedName("email_verified") val emailVerified: Boolean = false,
    @SerializedName("two_factor_enabled") val twoFactorEnabled: Boolean = false,
    @SerializedName("has_password") val hasPassword: Boolean = true
)

/** The second sign-in step: the challenge from the password step and a 6-digit or recovery code. */
data class TwoFactorLoginRequest(
    val challenge: String,
    val code: String
)

/** The answer to a successful sign-in, refresh or two-step check. The refresh token arrives as a cookie. */
data class AccessResponse(
    val access: String? = null,
    val detail: String? = null,
    val code: String? = null,
    @SerializedName("recovery_codes_left") val recoveryCodesLeft: Int? = null
)

data class PasswordResetRequest(val login: String)

data class DetailResponse(val detail: String? = null)

data class AccountDeleteRequest(
    val password: String,
    val code: String,
    val confirm: String = "DELETE"
)

data class SignOutEverywhereRequest(
    @SerializedName("keep_current") val keepCurrent: Boolean = true
)

data class PasswordOnlyRequest(val password: String)

data class TwoFactorCodeRequest(val code: String)

data class PasswordAndCodeRequest(val password: String, val code: String)

/** Answer to starting two-step setup: the secret for the authenticator app. */
data class TwoFactorSetupResponse(
    val secret: String = "",
    @SerializedName("otpauth_uri") val otpauthUri: String = ""
)

/** Answer to confirming setup or replacing recovery codes. The codes are shown once. */
data class TwoFactorCodesResponse(
    val enabled: Boolean = true,
    @SerializedName("recovery_codes") val recoveryCodes: List<String> = emptyList()
)

/** One person in the blocked list. */
data class BlockedPerson(
    val id: Int = 0,
    val username: String = "",
    @SerializedName("display_name") val displayName: String? = null,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null
) {
    val shownName: String
        get() = displayName?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(firstName, lastName).joinToString(" ").trim().ifBlank { username }
}

data class RemoveMemberRequest(
    @SerializedName("user_id") val userId: Int
)
