package com.example.commonground

import com.example.commonground.data.remote.model.ChatUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** @mention parsing in the composer and in message text. */
class MentionTest {

    @Test fun queryIsTheNameBeingTyped() {
        assertEquals("", activeMentionQuery("hi @"))
        assertEquals("al", activeMentionQuery("hi @al"))
        assertEquals("al", activeMentionQuery("@al"))
    }

    @Test fun noQueryOutsideAMention() {
        assertNull(activeMentionQuery("hello"))
        assertNull(activeMentionQuery("mail me at a@b.com"))   // "@" inside a word is not a mention
        assertNull(activeMentionQuery("hi @al there"))         // the mention is already finished
    }

    @Test fun insertReplacesThePartialName() {
        assertEquals("hi @alice ", insertMention("hi @al", "alice"))
        assertEquals("@bob ", insertMention("@", "bob"))
    }

    @Test fun candidatesExcludeMeAndMatchByPrefix() {
        val members = listOf(
            user(1, "alice", "Alice", "Mwangi"),
            user(2, "bob", "Bob", ""),
            user(3, "me", "Me", "")
        )
        assertEquals(listOf("alice", "bob"), mentionCandidates(members, me = "me", query = "").map { it.username })
        assertEquals(listOf("alice"), mentionCandidates(members, me = "me", query = "al").map { it.username })
        assertEquals(listOf("alice"), mentionCandidates(members, me = "me", query = "mwa").map { it.username })
    }

    @Test fun mentionedUsernamesAreExtracted() {
        assertEquals(listOf("alice", "bob"), mentionedUsernames("hey @alice and @bob, see me@home"))
        assertEquals(emptyList<String>(), mentionedUsernames("no mentions here"))
    }

    private fun user(id: Int, username: String, first: String, last: String) = ChatUser(
        id = id,
        username = username,
        firstName = first,
        lastName = last,
        displayName = listOf(first, last).filter { it.isNotBlank() }.joinToString(" ")
    )
}
