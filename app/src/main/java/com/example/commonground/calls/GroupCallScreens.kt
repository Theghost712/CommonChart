package com.example.commonground.calls

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.model.GroupCallParticipant

/**
 * Full-screen panel for a group voice call. Shown from [GroupCallHost] whenever this user is in
 * one, from any screen. It sits beside the one-to-one call panel in CallHost.
 */
@Composable
fun GroupCallHost() {
    val state by GroupCallManager.state.collectAsState()
    val call = state.call
    if (state.phase == GroupCallManager.Phase.IDLE || call == null) return

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF17191F)) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(24.dp))
                Text(t(R.string.group_call_title), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(t(R.string.group_call_people, call.participants.size), color = Color.White.copy(alpha = 0.7f))
                Spacer(Modifier.height(24.dp))

                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    items(call.participants, key = { it.id }) { person ->
                        ParticipantRow(person, isMe = person.username == SessionManager.currentUsername)
                    }
                }

                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    CallActionButton(
                        label = if (state.muted) t(R.string.group_call_unmute) else t(R.string.mute),
                        color = Color(0xFF3C4043)
                    ) { GroupCallManager.toggleMute() }
                    CallActionButton(label = t(R.string.group_call_leave), color = Color(0xFFD93025)) {
                        GroupCallManager.hangUp()
                    }
                }
            }
        }
    }
}

@Composable
private fun ParticipantRow(person: GroupCallParticipant, isMe: Boolean) {
    val name = person.displayName.ifBlank { person.username }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF3C4043)),
            contentAlignment = Alignment.Center
        ) {
            Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.size(16.dp))
        Text(
            if (isMe) "$name (${t(R.string.group_call_you)})" else name,
            color = Color.White,
            fontSize = 18.sp
        )
    }
}

@Composable
private fun CallActionButton(label: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = color),
        modifier = Modifier.size(96.dp)
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

/**
 * Shown in a group chat while a voice call is running there and you're not in it.
 * Renders nothing otherwise.
 */
@Composable
fun GroupCallBanner(conversationId: Int) {
    val live by GroupCallManager.live.collectAsState()
    val state by GroupCallManager.state.collectAsState()

    LaunchedEffect(conversationId) { GroupCallManager.refreshLive() }

    val call = live[conversationId] ?: return
    if (state.phase != GroupCallManager.Phase.IDLE) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFE8F0FE))
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            t(R.string.group_call_in_progress, call.participants.size),
            modifier = Modifier.weight(1f),
            color = Color(0xFF1F2937)
        )
        TextButton(onClick = { GroupCallManager.requestJoin(conversationId) }) {
            Text(t(R.string.group_call_join), fontWeight = FontWeight.SemiBold)
        }
    }
}
