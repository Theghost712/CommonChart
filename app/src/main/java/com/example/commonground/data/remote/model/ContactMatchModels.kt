package com.example.commonground.data.remote.model

import com.google.gson.annotations.SerializedName

/** One phone-book contact. The name stays on this phone; only the key, numbers and emails are sent. */
data class PickedContact(
    val key: String,
    val phones: List<String> = emptyList(),
    val emails: List<String> = emptyList()
)

data class ContactMatchRequest(
    val contacts: List<PickedContact>
)

data class ContactMatchResponse(
    val checked: Int = 0,
    val matches: List<ContactMatchPerson> = emptyList(),
    val contacts: List<ContactMatchPicked> = emptyList()
)

/** A member who opted in to being found by their number or email. */
data class ContactMatchPerson(
    val id: Int,
    val username: String = "",
    @SerializedName("first_name")
    val firstName: String = "",
    @SerializedName("last_name")
    val lastName: String = "",
    @SerializedName("display_name")
    val displayName: String = "",
    @SerializedName("avatar_url")
    val avatarUrl: String? = null
)

/** Which member, if any, one phone-book contact belongs to. */
data class ContactMatchPicked(
    val key: String,
    @SerializedName("user_id")
    val userId: Int? = null
)
