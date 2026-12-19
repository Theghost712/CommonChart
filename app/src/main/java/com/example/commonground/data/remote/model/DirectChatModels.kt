package com.example.commonground.data.remote.model

data class ChatUserSearchResponse(
    val results: List<ChatUser> = emptyList()
)

data class StartDirectRequest(
    val user_id: Int
)
