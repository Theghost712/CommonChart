package com.example.commonground

import com.example.commonground.data.remote.model.MessageItem
import com.example.commonground.e2ee.SealedPayload
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sealed payload is what the server cannot read, but the field names it uses are a contract
 * with other clients. Also: a replayed message (same mid) is shown once, and a message
 * claiming a sender it does not come from is rejected.
 */
class SealedPayloadTest {

    private val gson = Gson()

    @Test fun wireNamesMatchTheOtherClients() {
        val json = gson.toJson(SealedPayload(type = "photo", senderId = 7, mid = "abc", durationMs = 900))
        assertTrue(json, json.contains("\"sender_id\":7"))
        assertTrue(json, json.contains("\"mid\":\"abc\""))
        assertTrue(json, json.contains("\"duration_ms\":900"))
    }

    @Test fun payloadSurvivesAJsonRoundTrip() {
        val original = SealedPayload(type = "text", text = "hi", senderId = 3, mid = "m-1")
        val back = gson.fromJson(gson.toJson(original), SealedPayload::class.java)
        assertEquals(original.text, back.text)
        assertEquals(original.senderId, back.senderId)
        assertEquals(original.mid, back.mid)
    }

    @Test fun repeatedMessageIdIsShownOnce() {
        val list = listOf(
            message(1, mid = "same"),
            message(2, mid = "same"),   // a replay of message 1
            message(3, mid = "other"),
            message(4, mid = "")        // older messages have no mid: never dropped
        )
        assertEquals(listOf(1, 3, 4), withoutReplays(list).map { it.id })
    }

    @Test fun senderMustMatchTheSealedSenderId() {
        val mine = message(1, sender = 5, mid = "a")
        assertTrue(senderMatches(SealedPayload(senderId = 5), mine))
        assertFalse(senderMatches(SealedPayload(senderId = 9), mine))
        // Messages from before the sender was sealed in (senderId 0) are accepted as they are.
        assertTrue(senderMatches(SealedPayload(senderId = 0), mine))
    }

    private fun message(id: Int, sender: Int = 1, mid: String) = MessageItem(
        id = id,
        conversation = 1,
        sender = sender,
        decrypted = SealedPayload(mid = mid)
    )
}
