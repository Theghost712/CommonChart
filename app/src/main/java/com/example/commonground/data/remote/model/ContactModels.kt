package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** A direct chat's other person, with the group chats you both belong to. */
data class ContactCard(
    @SerializedName("user_id") val userId: Int = 0,
    val username: String = "",
    @SerializedName("display_name") val displayName: String = "",
    @SerializedName("groups_in_common") val groupsInCommon: List<SharedGroup> = emptyList(),
)

data class SharedGroup(
    val id: Int = 0,
    val title: String = "",
)
