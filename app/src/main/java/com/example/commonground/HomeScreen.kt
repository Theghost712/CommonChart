package com.example.commonground

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

private val Purple = Color(0xFF6554D9)
private val DarkText = Color(0xFF202033)
private val MutedText = Color(0xFF85859A)
private val PageBackground = Color(0xFFF7F7FB)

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
    var selectedTab by remember { mutableStateOf("Chats") }

    val scope = rememberCoroutineScope()
    val homeContext = LocalContext.current
    var messagesTool by remember { mutableStateOf<MessagesTool?>(null) }

    suspend fun loadConversations(query: String = "") {
        isLoading = true
        error = ""

        try {
            val response = ApiClient.service.getConversations(query.trim().ifEmpty { null })

            if (response.isSuccessful) {
                conversations = response.body()?.results ?: emptyList()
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
            if (selectedTab == "Chats") {
                ExtendedFloatingActionButton(
                    onClick = { showFindContacts = true },
                    containerColor = Purple,
                    contentColor = Color.White,
                    icon = { Text("👥") },
                    text = { Text(t(R.string.find_in_contacts)) }
                )
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = Color.White,
                tonalElevation = 8.dp
            ) {
                val tabs = listOf(
                    "Home" to "⌂",
                    "Calls" to "📞",
                    "Chats" to "✉",
                    "Communities" to "◎",
                    "Notifications" to "♧",
                    "Profile" to "●"
                )

                tabs.forEach { (name, icon) ->
                    NavigationBarItem(
                        selected = selectedTab == name,
                        onClick = { selectedTab = name },
                        icon = {
                            Text(
                                text = icon,
                                fontSize = 22.sp,
                                color = if (selectedTab == name) Purple else MutedText
                            )
                        },
                        label = {
                            Text(
                                tabLabel(name),
                                fontSize = 10.sp,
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
                    .background(Color.White)
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "CommonGround",
                        fontSize = 25.sp,
                        fontWeight = FontWeight.Bold,
                        color = Purple
                    )

                    Text(
                        t(R.string.connection_tagline),
                        fontSize = 11.sp,
                        color = MutedText
                    )
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Purple.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("CG", color = Purple, fontWeight = FontWeight.Bold)
                }
            }

            if (selectedTab == "Calls") {
                CallsSection(conversations = conversations, onOpenConversation = onOpenConversation)
            } else if (selectedTab == "Chats" || selectedTab == "Home") {

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp)
                ) {

                    Spacer(Modifier.height(22.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                if (selectedTab == "Chats") t(R.string.messages) else t(R.string.welcome_back_home),
                                fontSize = 27.sp,
                                fontWeight = FontWeight.Bold,
                                color = DarkText
                            )

                            Text(
                                t(R.string.stay_connected),
                                fontSize = 13.sp,
                                color = MutedText
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selectedTab == "Chats") {
                                MessagesOverflowMenu(onSelect = { action ->
                                    when (action) {
                                        MessagesMenuAction.NEW_GROUP -> messagesTool = MessagesTool.NEW_GROUP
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
                            }
                        }
                    }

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
                            unfocusedContainerColor = Color.White,
                            focusedContainerColor = Color.White,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = Purple
                        )
                    )

                    Spacer(Modifier.height(20.dp))

                    NewChatSection(query = search, onOpenConversation = onOpenConversation)

                    Spacer(Modifier.height(12.dp))

                    // Stories placeholder area
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            t(R.string.your_connections),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText
                        )

                        Spacer(Modifier.weight(1f))

                        Text(
                            t(R.string.stories_soon),
                            fontSize = 11.sp,
                            color = MutedText
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Purple.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+", fontSize = 25.sp, color = Purple)
                        }

                        Spacer(Modifier.width(12.dp))

                        Column {
                            Text(
                                t(R.string.share_moment),
                                fontWeight = FontWeight.SemiBold,
                                color = DarkText
                            )
                            Text(
                                t(R.string.stories_here),
                                fontSize = 12.sp,
                                color = MutedText
                            )
                        }
                    }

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

                        TextButton(
                            onClick = {
                                scope.launch { loadConversations() }
                            }
                        ) {
                            Text(t(R.string.refresh), color = Purple)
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
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                                contentPadding = PaddingValues(bottom = 12.dp)
                            ) {
                                items(
                                    filteredConversations,
                                    key = { it.id }
                                ) { conversation ->
                                    ConversationCard(
                                        conversation = conversation,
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
            } else if (selectedTab == "Profile") {
                ProfileScreen(onLogout = onLogout)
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
    "Notifications" -> t(R.string.tab_notifications)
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

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(title) },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Box {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Purple.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        initial,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Purple
                    )
                }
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

            if (conversation.unreadCount > 0) {
                Spacer(Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 23.dp, minHeight = 23.dp)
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
}

@Composable
private fun CallsSection(
    conversations: List<Conversation>,
    onOpenConversation: (Int, String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(22.dp))
        Text(
            t(R.string.recent_calls),
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = DarkText
        )
        Text(
            t(R.string.start_call_desc),
            fontSize = 12.sp,
            color = MutedText
        )
        Spacer(Modifier.height(16.dp))

        if (conversations.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(t(R.string.no_contacts_call), color = MutedText)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(conversations) { conversation ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Purple.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    conversation.displayTitle.take(1).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    color = Purple
                                )
                            }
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
                            Button(
                                onClick = { onOpenConversation(conversation.id, conversation.displayTitle) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Purple)
                            ) {
                                Text(t(R.string.call), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
