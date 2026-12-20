package com.example.commonground

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.ContactCard
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException

/** The contact card for a direct chat: the person's name, and the groups you share with them. */
@Composable
fun ContactCardDialog(conversationId: Int, fallbackName: String, onDismiss: () -> Unit) {
    var card by remember { mutableStateOf<ContactCard?>(null) }
    var failed by remember { mutableStateOf(false) }
    var showSafetyCode by remember { mutableStateOf(false) }

    if (showSafetyCode) {
        com.example.commonground.e2ee.SafetyCodeDialog(
            conversationId = conversationId,
            name = card?.displayName?.ifBlank { null } ?: fallbackName,
            onDismiss = { showSafetyCode = false }
        )
    }

    LaunchedEffect(conversationId) {
        try {
            val response = ApiClient.service.getContactCard(conversationId)
            card = response.body()
            failed = card == null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(card?.displayName?.ifBlank { null } ?: fallbackName, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                card?.let { info ->
                    Text("@${info.username}", fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    Text(t(R.string.groups_in_common), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(6.dp))
                    if (info.groupsInCommon.isEmpty()) {
                        Text(t(R.string.no_groups_in_common), fontSize = 13.sp)
                    } else {
                        info.groupsInCommon.forEach { group ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(group.title.ifBlank { t(R.string.group) }, fontSize = 15.sp)
                            }
                        }
                    }
                } ?: Text(if (failed) t(R.string.contact_failed) else t(R.string.loading), fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = { showSafetyCode = true }) { Text(t(R.string.verify_security_code)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.close)) } }
    )
}
