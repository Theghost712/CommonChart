package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

data class BulkDeleteRequest(
    @SerializedName("message_ids")
    val messageIds: List<Int>,
    @SerializedName("for_everyone")
    val forEveryone: Boolean
)

data class BulkDeleteResponse(
    val unsent: List<Int> = emptyList(),
    val hidden: List<Int> = emptyList()
)

data class DeleteChatRequest(
    val exit: Boolean
)

data class DisappearingRequest(
    val seconds: Int
)

data class DisappearingResponse(
    @SerializedName("disappear_seconds")
    val disappearSeconds: Int = 0
)
