package com.example.commonground

import com.example.commonground.data.local.MessageLocalStore
import com.example.commonground.data.remote.model.MessageItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Merging the server's recent window with older messages kept on the phone. */
class MessageMergeTest {

    private fun msg(id: Int, deleted: Boolean = false) =
        MessageItem(id = id, conversation = 1, sender = 1, isDeleted = deleted)

    @Test fun shortServerListIsTheWholeChat() {
        // Below the window the server returned everything, so the phone's copy is replaced.
        val local = (1..50).map { msg(it) }
        val server = (40..70).map { msg(it) } // 31 messages, under the window
        val merged = MessageLocalStore.mergeWithServer(local, server)
        assertEquals(server, merged)
    }

    @Test fun olderLocalMessagesAreKeptBelowTheWindow() {
        // A full window means older messages were dropped by the server; keep ours.
        val server = (101..200).map { msg(it) } // exactly SERVER_WINDOW, oldest id 101
        val local = (1..150).map { msg(it) }
        val merged = MessageLocalStore.mergeWithServer(local, server)
        // Older-than-101 locals (1..100) come first, then the server window.
        assertEquals(200, merged.size)
        assertEquals(1, merged.first().id)
        assertEquals(200, merged.last().id)
    }

    @Test fun deletedOlderMessagesAreDropped() {
        val server = (101..200).map { msg(it) }
        val local = listOf(msg(1), msg(2, deleted = true), msg(3))
        val merged = MessageLocalStore.mergeWithServer(local, server)
        val olderIds = merged.filter { it.id < 101 }.map { it.id }
        assertEquals(listOf(1, 3), olderIds) // id 2 was deleted
    }

    @Test fun localMessagesInsideTheWindowAreNotDuplicated() {
        val server = (101..200).map { msg(it) }
        // These locals overlap the server window; they must not be added again.
        val local = (90..205).map { msg(it) }
        val merged = MessageLocalStore.mergeWithServer(local, server)
        assertEquals(merged.map { it.id }.distinct().size, merged.size)
        assertEquals((90..200).toList(), merged.map { it.id })
    }

    @Test fun storedListIsCappedAtMaxStored() {
        val server = (1..MessageLocalStore.SERVER_WINDOW).map { msg(10_000 + it) }
        val local = (1..9_000).map { msg(it) }
        val merged = MessageLocalStore.mergeWithServer(local, server)
        assertTrue(merged.size <= MessageLocalStore.MAX_STORED)
        // The newest (server) messages are always kept.
        assertTrue(merged.containsAll(server))
    }
}
