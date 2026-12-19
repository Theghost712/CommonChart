package com.example.commonground.e2ee

import com.example.commonground.data.remote.model.ChatEventSummary
import com.google.gson.annotations.SerializedName

/**
 * What an encrypted message really says. It is serialised to JSON and sealed with the chat key,
 * so the server only sees the coarse kind (photo, poll, ...) and an opaque ciphertext.
 */
data class SealedPayload(
    /** text, photo, voice, file, location, event, poll or poll_vote. */
    val type: String = "text",
    val text: String = "",
    /** Base64 key that decrypts the media file. Only in media payloads. */
    val key: String = "",
    val mime: String = "",
    val name: String = "",
    @SerializedName("duration_ms") val durationMs: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val event: ChatEventSummary? = null,
    /** Groups a poll with its votes. Chosen by the sender when the poll is created. */
    @SerializedName("poll_id") val pollId: String = "",
    val question: String = "",
    val options: List<String> = emptyList(),
    @SerializedName("allows_multiple") val allowsMultiple: Boolean = false,
    /** Option indexes this voter picked, in a poll_vote payload. */
    val choices: List<Int> = emptyList(),
    /** The sender's user id, sealed in so the server can't show this message as someone else's. 0 on old messages. */
    @SerializedName("sender_id") val senderId: Int = 0,
    /** A random id for this message. A second message with the same id is a replay and is hidden. */
    val mid: String = "",
    /** The message this one answers, when it is a reply. */
    @SerializedName("reply_to") val replyTo: ReplyRef? = null
)

/** What a reply shows of the message it answers. Sealed with the reply, so the server never sees it. */
data class ReplyRef(
    val id: Int = 0,
    val sender: String = "",
    val preview: String = ""
)

/**
 * Builds a poll's current tally from its encrypted votes. Each person's latest vote counts;
 * a vote message is any message whose sealed payload is a `poll_vote` for this poll.
 */
fun withPollState(
    messages: List<com.example.commonground.data.remote.model.MessageItem>,
    message: com.example.commonground.data.remote.model.MessageItem,
    me: String
): com.example.commonground.data.remote.model.MessageItem {
    val poll = message.decrypted ?: return message
    if (poll.type != "poll") return message
    val latestVotes = messages
        .filter { val v = it.decrypted; v != null && v.type == "poll_vote" && v.pollId == poll.pollId }
        .sortedBy { it.id }
        .associateBy { it.senderUsername }
    val counts = IntArray(poll.options.size)
    val mine = mutableSetOf<Int>()
    for ((voter, vote) in latestVotes) {
        for (choice in vote.decrypted?.choices.orEmpty()) {
            if (choice in poll.options.indices) {
                counts[choice]++
                if (voter == me) mine += choice
            }
        }
    }
    return message.copy(
        kind = "poll",
        poll = com.example.commonground.data.remote.model.ChatPoll(
            id = message.id,
            question = poll.question,
            allowsMultiple = poll.allowsMultiple,
            options = poll.options.mapIndexed { i, text ->
                com.example.commonground.data.remote.model.ChatPollOption(
                    id = i, text = text, votes = counts[i], mine = i in mine
                )
            }
        )
    )
}
