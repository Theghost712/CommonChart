package com.example.commonground

import com.example.commonground.ui.theme.*

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.commonground.contacts.PhoneBook
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.ContactMatchPerson
import com.example.commonground.data.remote.model.ContactMatchRequest
import com.example.commonground.data.remote.model.StartDirectRequest
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val FindPurple = Color(0xFF6554D9)
private val FindDarkText: Color @Composable get() = appInk
private val FindMutedText: Color @Composable get() = appMuted

private enum class FindPhase { ASK, DENIED, LOADING, ERROR, NO_CONTACTS, DONE }

/** A member found in the phone book, with the name the phone uses for them. */
private data class FoundMember(val person: ContactMatchPerson, val contactName: String?)

/** A phone-book contact that is not on CommonGround yet. Only kept on this phone. */
private data class InviteeContact(val key: String, val name: String, val detail: String)

/**
 * Finds people from this phone's address book who have chosen to be found by their number or email.
 * Numbers and emails go to the server once for matching and are not stored; names never leave the phone.
 */
@Composable
fun FindContactsDialog(
    onOpenConversation: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(FindPhase.ASK) }
    var found by remember { mutableStateOf<List<FoundMember>>(emptyList()) }
    var invitees by remember { mutableStateOf<List<InviteeContact>>(emptyList()) }
    var checkedCount by remember { mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf("") }
    var actionError by remember { mutableStateOf("") }
    var startingUserId by remember { mutableStateOf<Int?>(null) }

    fun syncContacts() {
        scope.launch {
            phase = FindPhase.LOADING
            errorText = ""
            try {
                val entries = withContext(Dispatchers.IO) { PhoneBook.read(context) }
                if (entries.isEmpty()) {
                    phase = FindPhase.NO_CONTACTS
                    return@launch
                }
                val names = entries.associate { it.key to it.name }
                val entriesByKey = entries.associateBy { it.key }
                val members = LinkedHashMap<Int, FoundMember>()
                val notOnApp = LinkedHashMap<String, InviteeContact>()
                var checked = 0
                for (batch in PhoneBook.batches(entries)) {
                    val response = ApiClient.service.matchContacts(
                        ContactMatchRequest(contacts = batch.map { it.toPicked() })
                    )
                    if (!response.isSuccessful) {
                        errorText = t(R.string.contacts_match_failed, response.code().toString())
                        phase = FindPhase.ERROR
                        return@launch
                    }
                    val body = response.body() ?: continue
                    checked += body.checked
                    val people = body.matches.associateBy { it.id }
                    body.contacts.forEach { picked ->
                        val userId = picked.userId
                        if (userId == null) {
                            entriesByKey[picked.key]?.let { entry ->
                                notOnApp[picked.key] = InviteeContact(
                                    key = picked.key,
                                    name = entry.name,
                                    detail = (entry.phones + entry.emails).firstOrNull().orEmpty()
                                )
                            }
                            return@forEach
                        }
                        val person = people[userId] ?: return@forEach
                        members.getOrPut(userId) { FoundMember(person, names[picked.key]?.takeIf { it.isNotBlank() }) }
                    }
                }
                checkedCount = checked
                found = members.values.toList()
                invitees = notOnApp.values.toList()
                phase = FindPhase.DONE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorText = e.message ?: t(R.string.connection_error)
                phase = FindPhase.ERROR
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) syncContacts() else phase = FindPhase.DENIED
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) syncContacts()
    }

    fun startChat(member: FoundMember) {
        scope.launch {
            startingUserId = member.person.id
            actionError = ""
            try {
                val response = ApiClient.service.startDirectConversation(StartDirectRequest(member.person.id))
                val conversation = response.body()
                if (response.isSuccessful && conversation != null) {
                    onOpenConversation(conversation.id, member.person.displayName.ifBlank { member.person.username })
                } else {
                    actionError = t(R.string.start_chat_failed, response.code().toString())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                actionError = t(R.string.start_chat_failed, "network")
            } finally {
                startingUserId = null
            }
        }
    }

    fun shareInvite(invitee: InviteeContact) {
        scope.launch {
            actionError = ""
            val link = try {
                ApiClient.service.getProfile().body()?.inviteLink.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
            if (link.isBlank()) {
                actionError = t(R.string.invite_unavailable)
                return@launch
            }
            val text = t(R.string.invite_message, invitee.name.substringBefore(' '), link)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(send, null))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = appSurface) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        t(R.string.find_contacts_title),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = FindDarkText,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) {
                        Text(t(R.string.close), color = FindPurple)
                    }
                }

                Spacer(Modifier.height(12.dp))

                when (phase) {
                    FindPhase.ASK -> {
                        Text(t(R.string.find_contacts_explain), color = FindMutedText)
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            colors = ButtonDefaults.buttonColors(containerColor = FindPurple)
                        ) {
                            Text(t(R.string.allow_contacts))
                        }
                    }

                    FindPhase.DENIED -> {
                        Text(t(R.string.contacts_denied), color = FindMutedText)
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            colors = ButtonDefaults.buttonColors(containerColor = FindPurple)
                        ) {
                            Text(t(R.string.allow_contacts))
                        }
                    }

                    FindPhase.LOADING -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(40.dp))
                        CircularProgressIndicator(color = FindPurple)
                        Spacer(Modifier.height(12.dp))
                        Text(t(R.string.checking_contacts), color = FindMutedText)
                    }

                    FindPhase.ERROR -> {
                        Text(errorText, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { syncContacts() }) { Text(t(R.string.try_again_btn)) }
                    }

                    FindPhase.NO_CONTACTS -> Text(t(R.string.no_contacts_on_phone), color = FindMutedText)

                    FindPhase.DONE -> {
                        Text(
                            if (found.isEmpty()) {
                                t(R.string.contacts_none_found)
                            } else {
                                t(R.string.contacts_summary, found.size)
                            },
                            fontWeight = FontWeight.Bold,
                            color = FindDarkText
                        )
                        Text(
                            t(R.string.contacts_checked, checkedCount),
                            color = FindMutedText,
                            fontSize = 12.sp
                        )
                        if (actionError.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(actionError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(found, key = { it.person.id }) { member ->
                                MemberRow(
                                    member = member,
                                    busy = startingUserId == member.person.id,
                                    onMessage = { startChat(member) }
                                )
                            }
                            if (invitees.isNotEmpty()) {
                                item {
                                    Spacer(Modifier.height(10.dp))
                                    Text(t(R.string.invite_to_app), fontWeight = FontWeight.Bold, color = FindDarkText)
                                    Text(t(R.string.invite_to_app_explain), color = FindMutedText, fontSize = 12.sp)
                                }
                                items(invitees, key = { it.key }) { invitee ->
                                    InviteRow(invitee = invitee, onInvite = { shareInvite(invitee) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberRow(member: FoundMember, busy: Boolean, onMessage: () -> Unit) {
    val name = member.person.displayName.ifBlank { member.person.username }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(appTint, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(Color(0xFFEAE7FA), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(name.take(1).uppercase(), color = FindPurple, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.Bold, color = FindDarkText)
            Text("@${member.person.username}", color = FindMutedText, fontSize = 12.sp)
            member.contactName?.let {
                Text(t(R.string.contact_saved_as, it), color = FindMutedText, fontSize = 12.sp)
            }
        }
        Button(
            onClick = onMessage,
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = FindPurple)
        ) {
            Text(if (busy) "…" else t(R.string.contact_message))
        }
    }
}

@Composable
private fun InviteRow(invitee: InviteeContact, onInvite: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(appTint, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(Color(0xFFEAE7FA), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(invitee.name.take(1).uppercase(), color = FindPurple, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(invitee.name, fontWeight = FontWeight.Bold, color = FindDarkText)
            if (invitee.detail.isNotBlank()) {
                Text(invitee.detail, color = FindMutedText, fontSize = 12.sp)
            }
        }
        OutlinedButton(onClick = onInvite) {
            Text(t(R.string.invite_button))
        }
    }
}
