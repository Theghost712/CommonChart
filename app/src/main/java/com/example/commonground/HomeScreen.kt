package com.example.commonground

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable

import com.example.commonground.calls.CallManager
import androidx.compose.material.icons.filled.Videocam
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults

import com.example.commonground.ui.theme.*

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import android.widget.Toast
import com.example.commonground.alerts.ChatUpdates
import androidx.compose.runtime.collectAsState
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import com.example.commonground.data.remote.model.Conversation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.SmallFloatingActionButton

private val Purple = Color(0xFF6554D9)
private val DarkText: Color @Composable get() = appInk
private val MutedText: Color @Composable get() = appMuted
private val PageBackground: Color @Composable get() = appPage

@Composable
fun HomeScreen(
    onLogout: () -> Unit,
    onOpenConversation: (Int, String) -> Unit = { _, _ -> }
) {
    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedTab by rememberSaveable { mutableStateOf("Chats") }
    // Back on another tab returns to Chats first; Back on Chats leaves the app as usual.
    BackHandler(enabled = selectedTab != "Chats") { selectedTab = "Chats" }
    var statusAddRequest by remember { mutableIntStateOf(0) }
    var statusTextRequest by remember { mutableIntStateOf(0) }
    var statusPrivacyRequest by remember { mutableIntStateOf(0) }
    var markAllRequest by remember { mutableIntStateOf(0) }
    var updatesQuery by remember { mutableStateOf("") }
    var updatesSearching by remember { mutableStateOf(false) }
    var updatesMenuOpen by remember { mutableStateOf(false) }
    var alertUnread by remember { mutableIntStateOf(0) }

    // Refresh the bell's count whenever the user moves between screens (reading alerts changes it).
    LaunchedEffect(selectedTab) {
        try {
            val response = ApiClient.service.getUnreadNotificationCount()
            if (response.isSuccessful) alertUnread = response.body()?.unreadCount ?: 0
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the last count; the next move between screens tries again.
        }
    }

    val scope = rememberCoroutineScope()
    val homeContext = LocalContext.current
    var messagesTool by remember { mutableStateOf<MessagesTool?>(null) }
    var showNewCall by remember { mutableStateOf(false) }
    var showJoinGroup by remember { mutableStateOf(false) }
    var showScanQr by remember { mutableStateOf(false) }
    if (showScanQr) {
        ScanQrDialog(
            onOpenChat = { id, title ->
                showScanQr = false
                onOpenConversation(id, title)
            },
            onJoined = { id ->
                showScanQr = false
                onOpenConversation(id, "")
            },
            onDismiss = { showScanQr = false }
        )
    }
    if (showJoinGroup) {
        JoinGroupDialog(
            onJoined = { id ->
                showJoinGroup = false
                onOpenConversation(id, "")
            },
            onDismiss = { showJoinGroup = false }
        )
    }

    suspend fun loadConversations(query: String = "") {
        isLoading = true
        error = ""

        try {
            val response = ApiClient.service.getConversations(query.trim().ifEmpty { null })

            if (response.isSuccessful) {
                // The server pages the list; follow every page so older chats appear too.
                val all = response.body()?.results.orEmpty().toMutableList()
                var next = response.body()?.next
                var pages = 1
                while (!next.isNullOrBlank() && pages < com.example.commonground.data.remote.MAX_LIST_PAGES) {
                    val more = ApiClient.paging.conversationsPage(next)
                    if (!more.isSuccessful) break
                    all += more.body()?.results.orEmpty()
                    next = more.body()?.next
                    pages++
                }
                conversations = all.distinctBy { it.id }
            } else {
                error = when (response.code()) {
                    401 -> t(R.string.session_expired)
                    else -> t(R.string.conversations_load_failed, response.code())
                }
            }
        } catch (e: Exception) {
            error = e.localizedMessage ?: t(R.string.server_unreachable)
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadConversations()
    }

    // A new message arrived: reload so unread counts and previews are current.
    val chatVersion by ChatUpdates.version.collectAsState()
    LaunchedEffect(chatVersion) {
        if (chatVersion > 0) loadConversations(search)
    }

    // Search runs on the server across all chats, a short pause after typing stops.
    LaunchedEffect(search) {
        delay(300)
        loadConversations(search)
    }

    val filteredConversations = conversations.filter { conversation ->
        val matchesSearch = matchesSearch(conversation, search)

        val matchesFilter = when (selectedFilter) {
            "Unread" -> conversation.unreadCount > 0
            "Groups" -> conversation.conversationType == "group"
            else -> true
        }

        matchesSearch && matchesFilter
    }.sortedByDescending { arrivalMillis(it) }

    val myPhoto by MyProfilePhoto.url.collectAsState()
    LaunchedEffect(Unit) { MyProfilePhoto.refresh() }

    var showFindContacts by remember { mutableStateOf(false) }
    if (showFindContacts) {
        FindContactsDialog(
            onOpenConversation = { conversationId, title ->
                showFindContacts = false
                onOpenConversation(conversationId, title)
            },
            onDismiss = { showFindContacts = false }
        )
    }

    if (showNewCall) {
        NewCallDialog(onDismiss = { showNewCall = false })
    }
    messagesTool?.let { tool ->
        when (tool) {
            MessagesTool.NEW_GROUP -> NewGroupScreen(
                onBack = { messagesTool = null },
                onCreated = { conversationId, title ->
                    messagesTool = null
                    onOpenConversation(conversationId, title)
                }
            )
            MessagesTool.BROADCAST -> BroadcastScreen(onBack = { messagesTool = null })
            MessagesTool.LINKED_DEVICES -> LinkedDevicesScreen(onBack = { messagesTool = null })
            MessagesTool.STARRED -> StarredScreen(
                onBack = { messagesTool = null },
                onOpen = { conversationId, name ->
                    messagesTool = null
                    onOpenConversation(conversationId, name)
                }
            )
            MessagesTool.EVENTS -> EventsScreen(onBack = { messagesTool = null })
        }
        return
    }

    Scaffold(
        containerColor = PageBackground,
        floatingActionButton = {
            if (selectedTab == "Calls") {
                FloatingActionButton(
                    onClick = { showNewCall = true },
                    containerColor = Purple,
                    contentColor = Color.White,
                    shape = CircleShape
                ) {
                    Icon(Icons.Filled.Call, contentDescription = t(R.string.new_call))
                }
            } else if (selectedTab == "Chats") {
                FloatingActionButton(
                    onClick = { showFindContacts = true },
                    containerColor = Purple,
                    contentColor = Color.White,
                    shape = CircleShape
                ) {
                    Icon(Icons.Filled.Add, contentDescription = t(R.string.find_in_contacts))
                }
            } else if (selectedTab == "Notifications") {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmallFloatingActionButton(
                        onClick = { statusTextRequest++ },
                        containerColor = appSurface,
                        contentColor = UpdatesGreen,
                        shape = CircleShape
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = t(R.string.story_text_status))
                    }
                    FloatingActionButton(
                        onClick = { statusAddRequest++ },
                        containerColor = UpdatesGreen,
                        contentColor = Color.White,
                        shape = CircleShape
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = t(R.string.story_add_status))
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = appSurface,
                tonalElevation = 8.dp
            ) {
                val tabs: List<Pair<String, ImageVector>> = listOf(
                    "Chats" to Icons.Filled.Email,
                    "Notifications" to Icons.Filled.Notifications,
                    "Communities" to Icons.Filled.Groups,
                    "Calls" to Icons.Filled.Call
                )

                tabs.forEach { (name, icon) ->
                    NavigationBarItem(
                        selected = selectedTab == name,
                        onClick = { selectedTab = name },
                        icon = {
                            Icon(imageVector = icon, contentDescription = null)
                        },
                        label = {
                            Text(
                                tabLabel(name),
                                fontSize = 9.sp,
                                letterSpacing = 0.sp,
                                maxLines = 1
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Purple,
                            selectedTextColor = Purple,
                            indicatorColor = Purple.copy(alpha = 0.10f),
                            unselectedTextColor = MutedText
                        )
                    )
                }
            }
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .background(PageBackground)
        ) {

            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(appSurface)
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedTab == "Alerts") {
                    IconButton(onClick = { selectedTab = "Chats" }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t(R.string.close), tint = DarkText)
                    }
                    Text(tabLabel(selectedTab), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DarkText, modifier = Modifier.weight(1f))
                } else if (selectedTab == "Notifications" && updatesSearching) {
                    OutlinedTextField(
                        value = updatesQuery,
                        onValueChange = { updatesQuery = it.take(60) },
                        placeholder = { Text(t(R.string.search_updates)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Text(
                        if (selectedTab == "Home") "CommonGround" else tabLabel(selectedTab),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedTab == "Home") Purple else DarkText
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectedTab == "Notifications") {
                        IconButton(onClick = {
                            updatesSearching = !updatesSearching
                            if (!updatesSearching) updatesQuery = ""
                        }) {
                            Icon(Icons.Filled.Search, contentDescription = t(R.string.search_updates), tint = DarkText)
                        }
                        Box {
                            IconButton(onClick = { updatesMenuOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = null, tint = DarkText)
                            }
                            DropdownMenu(expanded = updatesMenuOpen, onDismissRequest = { updatesMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(t(R.string.story_privacy)) },
                                    onClick = { updatesMenuOpen = false; statusPrivacyRequest++ }
                                )
                            }
                        }
                    }
                    if (selectedTab == "Chats") {
                        BadgedBox(badge = {
                            if (alertUnread > 0) {
                                Badge { Text(if (alertUnread > 99) "99+" else alertUnread.toString()) }
                            }
                        }) {
                            IconButton(onClick = { selectedTab = "Alerts" }) {
                                Icon(Icons.Filled.Notifications, contentDescription = t(R.string.alerts_title), tint = DarkText)
                            }
                        }
                        MessagesOverflowMenu(onSelect = { action ->
                                    when (action) {
                                        MessagesMenuAction.NEW_GROUP -> messagesTool = MessagesTool.NEW_GROUP
                                        MessagesMenuAction.JOIN_GROUP -> showJoinGroup = true
                                        MessagesMenuAction.SCAN_QR -> showScanQr = true
                                        MessagesMenuAction.BROADCAST -> messagesTool = MessagesTool.BROADCAST
                                        MessagesMenuAction.LINKED_DEVICES -> messagesTool = MessagesTool.LINKED_DEVICES
                                        MessagesMenuAction.STARRED -> messagesTool = MessagesTool.STARRED
                                        MessagesMenuAction.EVENTS -> messagesTool = MessagesTool.EVENTS
                                        MessagesMenuAction.SETTINGS -> selectedTab = "Profile"
                                        MessagesMenuAction.READ_ALL -> scope.launch {
                                            try {
                                                val page = ApiClient.service.getConversations().body()
                                                var count = 0
                                                page?.results.orEmpty().filter { it.unreadCount > 0 }.forEach { chat ->
                                                    if (ApiClient.service.markConversationRead(chat.id).isSuccessful) count++
                                                }
                                                Toast.makeText(homeContext, t(R.string.read_all_done, count), Toast.LENGTH_SHORT).show()
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                Toast.makeText(homeContext, t(R.string.read_all_failed), Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                })
                        Spacer(Modifier.width(4.dp))
                    }
                    UserAvatar(
                        initials = "CG",
                        photoPath = myPhoto,
                        size = 46.dp,
                        modifier = Modifier.clickable { selectedTab = "Profile" }
                    )
                }
            }

            if (selectedTab == "Calls") {
                CallsSection(
                    conversations = conversations,
                    onOpenConversation = onOpenConversation,
                    onCall = { conversationId, video -> CallManager.requestStart(conversationId, video) }
                )
            } else if (selectedTab == "Chats" || selectedTab == "Home") {

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp)
                ) {

                    Spacer(Modifier.height(20.dp))

                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(t(R.string.search_conversations))
                        },
                        leadingIcon = {
                            Text("⌕", fontSize = 25.sp, color = MutedText)
                        },
                        trailingIcon = {
                            if (search.isNotEmpty()) {
                                TextButton(onClick = { search = "" }) {
                                    Text("✕", color = MutedText)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = appSurface,
                            focusedContainerColor = appSurface,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = Purple
                        )
                    )

                    Spacer(Modifier.height(20.dp))

                    NewChatSection(query = search, onOpenConversation = onOpenConversation)

                    Spacer(Modifier.height(22.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            t(R.string.recent_chats),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText
                        )

                        Spacer(Modifier.weight(1f))

                        Text(
                            t(R.string.conversation_count, conversations.size),
                            fontSize = 11.sp,
                            color = MutedText
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("All", "Unread", "Groups").forEach { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { selectedFilter = filter },
                                label = { Text(filterLabel(filter)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Purple,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        IconButton(
                            onClick = {
                                scope.launch { loadConversations() }
                            }
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = t(R.string.refresh), tint = Purple)
                        }
                    }

                    when {
                        isLoading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = Purple)
                            }
                        }

                        error.isNotBlank() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        error,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            scope.launch { loadConversations() }
                                        }
                                    ) {
                                        Text(t(R.string.try_again_btn))
                                    }
                                }
                            }
                        }

                        filteredConversations.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("✉", fontSize = 42.sp, color = Purple)
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        if (conversations.isEmpty())
                                            t(R.string.no_conversations)
                                        else
                                            t(R.string.no_matching),
                                        fontWeight = FontWeight.Bold,
                                        color = DarkText
                                    )
                                    Text(
                                        t(R.string.convs_here),
                                        color = MutedText,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(bottom = 88.dp)
                            ) {
                                itemsIndexed(
                                    filteredConversations,
                                    key = { _, it -> it.id }
                                ) { index, conversation ->
                                    ConversationCard(
                                        conversation = conversation,
                                        showDivider = index < filteredConversations.lastIndex,
                                        onClick = { title ->
                                            onOpenConversation(conversation.id, title)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (selectedTab == "Communities") {
                CommunitiesTab(onOpenConversation = onOpenConversation)
            } else if (selectedTab == "Notifications") {
                UpdatesTab(
                    statusAddRequest = statusAddRequest,
                    statusTextRequest = statusTextRequest,
                    statusPrivacyRequest = statusPrivacyRequest,
                    query = updatesQuery
                )
            } else if (selectedTab == "Alerts") {
                NotificationsTab(onOpenConversation = onOpenConversation)
            } else if (selectedTab == "Profile") {
                ProfileScreen(onLogout = onLogout, onOpenTool = { messagesTool = it })
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            tabLabel(selectedTab),
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            t(R.string.section_soon),
                            color = MutedText
                        )
                    }
                }
            }
        }
    }
}

/** Shown text for a tab. The id stays English because the code compares it. */
private fun tabLabel(id: String): String = when (id) {
    "Home" -> t(R.string.tab_home)
    "Calls" -> t(R.string.tab_calls)
    "Chats" -> t(R.string.tab_chats)
    "Communities" -> t(R.string.tab_communities)
    "Notifications" -> t(R.string.tab_updates)
    "Alerts" -> t(R.string.alerts_title)
    "Profile" -> t(R.string.tab_profile)
    else -> id
}

/** Shown text for a conversation filter. The id stays English because the code compares it. */
private fun filterLabel(id: String): String = when (id) {
    "All" -> t(R.string.filter_all)
    "Unread" -> t(R.string.filter_unread)
    "Groups" -> t(R.string.filter_groups)
    else -> id
}

/** When the latest message in a chat arrived (falls back to the chat's last update). Used to order the list. */
private fun arrivalMillis(conversation: Conversation): Long {
    val iso = conversation.lastMessage?.createdAt ?: conversation.updatedAt ?: return 0L
    return try {
        OffsetDateTime.parse(iso).toInstant().toEpochMilli()
    } catch (e: DateTimeParseException) {
        0L
    }
}

/**
 * Search matches the names the card shows: the other person's name and username for a direct chat,
 * the group's title otherwise. Message text is not searched, because it is end-to-end encrypted.
 */
private fun matchesSearch(conversation: Conversation, query: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    val other = conversation.otherUser
    val names = listOfNotNull(
        conversation.displayTitle,
        conversation.title,
        other?.displayName,
        other?.username
    )
    return names.any { it.contains(q, ignoreCase = true) }
}

@Composable
private fun ConversationCard(
    conversation: Conversation,
    showDivider: Boolean,
    onClick: (String) -> Unit
) {

    val title = if (conversation.conversationType == "direct") {
        conversation.otherUser?.let {
            it.displayName.ifBlank { it.username }
        } ?: conversation.displayTitle.ifBlank { t(R.string.conversation) }
    } else {
        conversation.displayTitle.ifBlank { conversation.title ?: t(R.string.group) }
    }

    val message = conversation.lastMessage?.let {
        it.preview?.ifBlank { it.body } ?: it.body
    } ?: t(R.string.start_conversation)

    val initial = title.firstOrNull()?.uppercase() ?: "?"

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick(title) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Box {
                UserAvatar(
                    initials = initial,
                    photoPath = conversation.otherUser?.avatarUrl,
                    size = 52.dp
                )
            }

            Spacer(Modifier.width(13.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = DarkText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(5.dp))

                Text(
                    message,
                    fontSize = 12.sp,
                    color = MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                val arrived = arrivalMillis(conversation)
                if (arrived > 0L) {
                    Text(
                        formatChatTime(arrived),
                        fontSize = 11.sp,
                        color = if (conversation.unreadCount > 0) Purple else MutedText
                    )
                    Spacer(Modifier.height(6.dp))
                }
                if (conversation.unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                            .clip(CircleShape)
                            .background(Purple)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            conversation.unreadCount.toString(),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        if (showDivider) HorizontalDivider(modifier = Modifier.padding(start = 80.dp), color = appTint)
    }
}

/** Short time for a chat row: clock time today, "Yesterday", otherwise day and month. */
internal fun formatChatTime(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val then = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    return when (then.toLocalDate()) {
        today -> then.format(DateTimeFormatter.ofPattern("HH:mm"))
        today.minusDays(1) -> t(R.string.yesterday)
        else -> then.format(DateTimeFormatter.ofPattern("dd/MM"))
    }
}

@Composable
private fun CallsSection(
    conversations: List<Conversation>,
    onOpenConversation: (Int, String) -> Unit,
    onCall: (Int, Boolean) -> Unit = { _, _ -> }
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(12.dp))

        if (conversations.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(t(R.string.no_contacts_call), color = MutedText)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                itemsIndexed(conversations) { index, conversation ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(
                                initials = conversation.displayTitle.take(1).uppercase(),
                                photoPath = conversation.otherUser?.avatarUrl,
                                size = 46.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    conversation.displayTitle,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = DarkText
                                )
                                Text(
                                    t(R.string.tap_open_chat_call),
                                    fontSize = 12.sp,
                                    color = MutedText
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { onCall(conversation.id, true) },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Purple.copy(alpha = 0.12f),
                                    contentColor = Purple
                                )
                            ) {
                                Icon(Icons.Filled.Videocam, contentDescription = t(R.string.video_call))
                            }
                            Spacer(Modifier.width(6.dp))
                            FilledTonalIconButton(
                                onClick = { onCall(conversation.id, false) },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Purple.copy(alpha = 0.12f),
                                    contentColor = Purple
                                )
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = t(R.string.call))
                            }
                        }
                        if (index < conversations.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(start = 80.dp), color = appTint)
                        }
                    }
                }
            }
        }
    }
}
