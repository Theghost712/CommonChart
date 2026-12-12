package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

data class LoginResponse(
    val access: String? = null,

    @SerializedName("two_factor_required")
    val twoFactorRequired: Boolean = false,

    val challenge: String? = null,
    val detail: String? = null,
    val code: String? = null
)
