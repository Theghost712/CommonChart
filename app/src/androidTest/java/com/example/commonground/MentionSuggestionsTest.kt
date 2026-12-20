package com.example.commonground

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.commonground.data.remote.model.ChatUser
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The @mention picker on a real screen: tapping a suggestion reports that member. */
@RunWith(AndroidJUnit4::class)
class MentionSuggestionsTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun tappingASuggestionPicksThatMember() {
        val alice = ChatUser(id = 1, username = "alice", firstName = "Alice", displayName = "Alice Mwangi")
        var picked: String? = null

        rule.setContent {
            MentionSuggestions(candidates = listOf(alice), onPick = { picked = it.username })
        }
        rule.onNodeWithText("Alice Mwangi  @alice").performClick()

        assertEquals("alice", picked)
    }
}
