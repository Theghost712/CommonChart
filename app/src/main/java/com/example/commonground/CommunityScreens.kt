package com.example.commonground

import com.example.commonground.ui.theme.*

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.ChatGroup
import com.example.commonground.data.remote.model.Community
import com.example.commonground.data.remote.model.CommunityChatInfo
import com.example.commonground.data.remote.model.CommunityMemberItem
import com.example.commonground.data.remote.model.CreateCommunityRequest
import com.example.commonground.data.remote.model.CreateGroupRequest
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val COMMUNITY_TAG = "Communities"
private val CommunityPurple = Color(0xFF6554D9)
private val CommunityMuted: Color @Composable get() = appMuted
private val CommunityCard: Color @Composable get() = appSurface

/** The Communities tab: communities you belong to, then the ones you can join. */
@Composable
fun CommunitiesTab(onOpenConversation: (Int, String) -> Unit) {
    var communities by remember { mutableStateOf<List<Community>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var openId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    suspend fun reload() {
        isLoading = true
        error = ""
        try {
            val response = ApiClient.service.getCommunities()
            if (response.isSuccessful) {
                // Follow every page, so communities past the first page appear too.
                val all = response.body()?.results.orEmpty().toMutableList()
                var next = response.body()?.next
                var pages = 1
                while (!next.isNullOrBlank() && pages < com.example.commonground.data.remote.MAX_LIST_PAGES) {
                    val more = ApiClient.paging.communitiesPage(next)
                    if (!more.isSuccessful) break
                    all += more.body()?.results.orEmpty()
                    next = more.body()?.next
                    pages++
                }
                communities = all.distinctBy { it.id }
            } else {
                error = t(R.string.community_load_failed, response.code())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(COMMUNITY_TAG, "Could not load communities", e)
            error = e.localizedMessage ?: t(R.string.server_unreachable)
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    val detailId = openId
    if (detailId != null) {
        CommunityDetailScreen(
            communityId = detailId,
            onBack = {
                openId = null
                scope.launch { reload() }
            },
            onOpenConversation = onOpenConversation
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            Button(onClick = { showCreate = true }) { Text(t(R.string.create_community)) }
        }
        Spacer(Modifier.height(12.dp))

        when {
            isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error.isNotBlank() -> Text(text = error, color = MaterialTheme.colorScheme.error)
            communities.isEmpty() -> Text(text = t(R.string.communities_empty), color = CommunityMuted)
            else -> {
                val mine = communities.filter { it.isMember }
                val others = communities.filter { !it.isMember }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (mine.isNotEmpty()) {
                        item { SectionHeading(t(R.string.your_communities)) }
                        items(mine, key = { it.id }) { community ->
                            CommunityRow(community) { openId = community.id }
                        }
                    }
                    if (others.isNotEmpty()) {
                        item { SectionHeading(t(R.string.discover_communities)) }
                        items(others, key = { it.id }) { community ->
                            CommunityRow(community) { openId = community.id }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateCommunityDialog(
            onDismiss = { showCreate = false },
            onCreated = { pending ->
                showCreate = false
                if (pending) {
                    Toast.makeText(context, t(R.string.community_pending_note), Toast.LENGTH_LONG).show()
                }
                scope.launch { reload() }
            }
        )
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = CommunityMuted,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun CommunityRow(community: Community, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CommunityCard)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(text = community.name, color = appInk, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            if (community.description.isNotBlank()) {
                Text(
                    text = community.description,
                    color = CommunityMuted,
                    fontSize = 13.sp,
                    maxLines = 2
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = t(R.string.community_members_count, community.membersCount),
                color = CommunityMuted,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun CreateCommunityDialog(onDismiss: () -> Unit, onCreated: (pending: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var visibility by remember { mutableStateOf("public") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(t(R.string.create_community)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(t(R.string.community_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(t(R.string.community_description)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VisibilityChip(t(R.string.community_public), visibility == "public") { visibility = "public" }
                    VisibilityChip(t(R.string.community_private), visibility == "private") { visibility = "private" }
                }
                if (error.isNotBlank()) {
                    Text(text = error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && name.isNotBlank(),
                onClick = {
                    busy = true
                    error = ""
                    scope.launch {
                        try {
                            val response = ApiClient.service.createCommunity(
                                CreateCommunityRequest(name.trim(), description.trim(), visibility)
                            )
                            if (response.isSuccessful) {
                                val pending = response.body()?.approvalStatus == "pending"
                                onCreated(pending)
                            } else {
                                error = t(R.string.community_action_failed)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.localizedMessage ?: t(R.string.server_unreachable)
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(t(R.string.create)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}

@Composable
private fun VisibilityChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val background = if (selected) CommunityPurple else Color(0xFFEDEDF3)
    val foreground = if (selected) Color.White else CommunityMuted
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text = label, color = foreground, fontSize = 13.sp)
    }
}

/** One community: its announcement chat, its groups, and (for managers) the tools to add groups. */
@Composable
fun CommunityDetailScreen(
    communityId: Int,
    onBack: () -> Unit,
    onOpenConversation: (Int, String) -> Unit
) {
    var community by remember { mutableStateOf<Community?>(null) }
    var chat by remember { mutableStateOf<CommunityChatInfo?>(null) }
    var members by remember { mutableStateOf<List<CommunityMemberItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var showNewGroup by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    suspend fun reload() {
        isLoading = true
        error = ""
        try {
            val detail = ApiClient.service.getCommunity(communityId)
            if (!detail.isSuccessful) {
                error = t(R.string.community_load_failed, detail.code())
                return
            }
            val loaded = detail.body()
            community = loaded
            if (loaded?.isMember == true) {
                val info = ApiClient.service.getCommunityChat(communityId)
                chat = if (info.isSuccessful) info.body() else null
                val people = ApiClient.service.getCommunityMembers(communityId)
                members = if (people.isSuccessful) people.body().orEmpty() else emptyList()
            } else {
                chat = null
                members = emptyList()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(COMMUNITY_TAG, "Could not load community $communityId", e)
            error = e.localizedMessage ?: t(R.string.server_unreachable)
        } finally {
            isLoading = false
        }
    }

    // Runs one membership or group action, then reloads the screen.
    fun act(action: suspend () -> retrofit2.Response<*>, onSuccess: () -> Unit = {}) {
        scope.launch {
            busy = true
            error = ""
            try {
                val response = action()
                if (response.isSuccessful) {
                    onSuccess()
                    reload()
                } else {
                    error = t(R.string.community_action_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.localizedMessage ?: t(R.string.server_unreachable)
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(communityId) { reload() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        TextButton(onClick = onBack) { Text("← " + t(R.string.back)) }

        if (isLoading && community == null) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        val current = community
        if (current == null) {
            Text(text = error.ifBlank { t(R.string.community_action_failed) }, color = MaterialTheme.colorScheme.error)
            return@Column
        }

        Text(text = current.name, color = appInk, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (current.description.isNotBlank()) {
            Text(text = current.description, color = CommunityMuted, modifier = Modifier.padding(top = 4.dp))
        }
        Text(
            text = t(R.string.community_members_count, current.membersCount),
            color = CommunityMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
        Spacer(Modifier.height(12.dp))

        if (error.isNotBlank()) {
            Text(text = error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
        }

        if (!current.isMember) {
            when {
                current.membershipStatus == "pending" ->
                    Text(text = t(R.string.request_pending), color = CommunityMuted)
                current.visibility == "private" ->
                    Text(text = t(R.string.invitation_only_note), color = CommunityMuted)
                else -> Button(
                    enabled = !busy,
                    onClick = {
                        act(
                            action = { ApiClient.service.joinCommunity(communityId) },
                        )
                    }
                ) { Text(t(R.string.join)) }
            }
            return@Column
        }

        val info = chat
        if (info == null) {
            Text(text = t(R.string.join_to_see_chats), color = CommunityMuted)
        } else {
            info.announcement?.let { announcement ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        onOpenConversation(announcement.id, t(R.string.announcements_chat))
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CommunityCard)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(text = t(R.string.announcements_chat), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(
                            text = if (announcement.canPost) t(R.string.announcements_post_note) else t(R.string.announcements_admins_only),
                            color = CommunityMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = t(R.string.groups_title),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                if (info.canManage) {
                    OutlinedButton(enabled = !busy, onClick = { showNewGroup = true }) {
                        Text(t(R.string.new_group))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            if (info.groups.isEmpty()) {
                Text(text = t(R.string.no_groups_yet), color = CommunityMuted)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    info.groups.forEach { group ->
                        GroupRow(
                            group = group,
                            busy = busy,
                            onOpen = { onOpenConversation(group.id, group.title) },
                            onJoin = {
                                act(
                                    action = { ApiClient.service.joinCommunityGroup(communityId, group.id) },
                                    onSuccess = { onOpenConversation(group.id, group.title) }
                                )
                            }
                        )
                    }
                }
            }

            if (current.myRole != "owner") {
                Spacer(Modifier.height(24.dp))
                OutlinedButton(enabled = !busy, onClick = {
                    act(action = { ApiClient.service.leaveCommunity(communityId) }, onSuccess = onBack)
                }) { Text(t(R.string.leave_community)) }
            }
        }
    }

    if (showNewGroup) {
        NewGroupDialog(
            members = members.filter { it.status == "active" },
            onDismiss = { showNewGroup = false },
            onCreate = { title, memberIds ->
                showNewGroup = false
                act(action = {
                    ApiClient.service.createCommunityGroup(communityId, CreateGroupRequest(title, memberIds))
                })
            }
        )
    }
}

@Composable
private fun GroupRow(group: ChatGroup, busy: Boolean, onOpen: () -> Unit, onJoin: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CommunityCard)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = group.title, fontWeight = FontWeight.SemiBold)
                Text(
                    text = t(R.string.community_members_count, group.memberCount),
                    color = CommunityMuted,
                    fontSize = 12.sp
                )
            }
            if (group.isMember) {
                OutlinedButton(enabled = !busy, onClick = onOpen) { Text(t(R.string.open)) }
            } else {
                Button(enabled = !busy, onClick = onJoin) { Text(t(R.string.join)) }
            }
        }
    }
}

@Composable
private fun NewGroupDialog(
    members: List<CommunityMemberItem>,
    onDismiss: () -> Unit,
    onCreate: (title: String, memberIds: List<Int>) -> Unit
) {
    var title by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<Int>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.new_group)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(t(R.string.group_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(text = t(R.string.pick_members), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Column(
                    modifier = Modifier.fillMaxWidth().height(220.dp).verticalScroll(rememberScrollState())
                ) {
                    members.forEach { person ->
                        val checked = person.userId in picked
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) picked.remove(person.userId) else picked.add(person.userId)
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(6.dp))
                            Text(text = person.displayName.ifBlank { person.username })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onCreate(title.trim(), picked.toList()) }
            ) { Text(t(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t(R.string.cancel)) } }
    )
}
