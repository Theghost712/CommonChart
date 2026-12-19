package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** Reply to a profile photo upload: the new photo path, e.g. /api/v1/accounts/avatar/me/?v=… */
data class AvatarResponse(
    @SerializedName("avatar_url") val avatarUrl: String = ""
)
