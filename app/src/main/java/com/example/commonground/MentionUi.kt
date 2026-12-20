package com.example.commonground

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.commonground.data.remote.model.ChatUser

/**
 * @mentions in group chats. A mention is plain text ("@alice") in the message body, so older
 * apps and the server see an ordinary message; only this phone highlights it.
 */

private val mentionTokenChars = Regex("[A-Za-z0-9_.]+")
private val mentionInText = Regex("(?<![A-Za-z0-9_])@[A-Za-z0-9_.]+")

/**
 * The partial name being typed after an "@" at the end of [text], or null when the composer
 * is not in the middle of a mention. "hi @al" gives "al"; "hi @" gives ""; "hi al" gives null.
 */
fun activeMentionQuery(text: String): String? {
    val at = text.lastIndexOf('@')
    if (at < 0) return null
    if (at > 0 && !text[at - 1].isWhitespace()) return null
    val partial = text.substring(at + 1)
    return if (mentionTokenChars.matches(partial) || partial.isEmpty()) partial else null
}

/** Replaces the unfinished "@partial" at the end of [text] with "@username ". */
fun insertMention(text: String, username: String): String {
    val at = text.lastIndexOf('@')
    val head = if (at >= 0) text.substring(0, at) else text
    return "$head@$username "
}

/** Group members a mention can point at: everyone except [me], matched by username or name. */
fun mentionCandidates(members: List<ChatUser>, me: String, query: String): List<ChatUser> {
    val q = query.lowercase()
    return members
        .filter { it.username.isNotBlank() && it.username != me }
        .filter { u ->
            q.isEmpty() ||
                u.username.lowercase().startsWith(q) ||
                u.displayName.lowercase().contains(q) ||
                u.firstName.lowercase().startsWith(q)
        }
        .sortedBy { it.username.lowercase() }
        .take(6)
}

/** The message text with each "@mention" drawn in bold [color]. */
fun mentionAnnotated(text: String, color: Color) = buildAnnotatedString {
    var last = 0
    for (match in mentionInText.findAll(text)) {
        append(text.substring(last, match.range.first))
        withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(match.value) }
        last = match.range.last + 1
    }
    append(text.substring(last))
}

/** Usernames that [text] mentions, without the "@". */
fun mentionedUsernames(text: String): List<String> =
    mentionInText.findAll(text).map { it.value.drop(1) }.toList()

/** The suggestions shown above the composer while the user types "@". */
@Composable
fun MentionSuggestions(candidates: List<ChatUser>, onPick: (ChatUser) -> Unit) {
    if (candidates.isEmpty()) return
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        tonalElevation = 4.dp
    ) {
        Column {
            candidates.forEach { user ->
                val name = user.displayName.ifBlank { user.firstName.ifBlank { user.username } }
                Text(
                    text = "$name  @${user.username}",
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(user) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}
