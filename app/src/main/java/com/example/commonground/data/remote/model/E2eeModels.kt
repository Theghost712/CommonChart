package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** Body for PUT /api/v1/e2ee/devices/. */
data class E2eeDeviceRequest(
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("public_key") val publicKey: String
)

/** One device of a conversation member, from /api/v1/conversations/{id}/devices/. */
data class E2eeDevice(
    val id: Int,
    @SerializedName("user_id") val userId: Int,
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("public_key") val publicKey: String
)

/** Response of GET /api/v1/conversations/{id}/keys/?device_id=... */
data class E2eeKeyState(
    @SerializedName("latest_epoch") val latestEpoch: Int = 0,
    val envelopes: List<E2eeWrappedKey> = emptyList()
)

data class E2eeWrappedKey(
    val epoch: Int,
    @SerializedName("wrapped_key") val wrappedKey: String
)

/** Body for POST /api/v1/conversations/{id}/keys/. */
data class E2eeKeyUpload(val envelopes: List<E2eeKeyEnvelope>)

data class E2eeKeyEnvelope(
    @SerializedName("device_id") val deviceId: Int,
    val epoch: Int,
    @SerializedName("wrapped_key") val wrappedKey: String
)

/** Body for PUT /api/v1/e2ee/backup/. */
data class E2eeBackupUpload(
    val salt: String,
    val iterations: Int,
    val blob: String
)

/** Response of GET /api/v1/e2ee/backup/. */
data class E2eeBackup(
    val salt: String,
    val iterations: Int,
    val blob: String
)
