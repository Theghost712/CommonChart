package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** One device registered for end-to-end encryption, from GET /api/v1/e2ee/devices/. */
data class LinkedDevice(
    val id: Int = 0,
    @SerializedName("device_id") val deviceId: String = "",
    @SerializedName("public_key") val publicKey: String = ""
)
