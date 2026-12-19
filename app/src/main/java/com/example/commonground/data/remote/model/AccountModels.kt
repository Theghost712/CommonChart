package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** Body for POST /api/v1/auth/register/. Phone number is required so contacts can find the account. */
data class RegisterRequest(
    @SerializedName("first_name") val firstName: String,
    @SerializedName("last_name") val lastName: String,
    val username: String,
    val email: String,
    @SerializedName("phone_number") val phoneNumber: String,
    val password: String,
    @SerializedName("password_confirm") val passwordConfirm: String
)
