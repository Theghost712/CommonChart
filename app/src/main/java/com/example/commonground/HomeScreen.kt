package com.example.commonground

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
import com.example.commonground.data.remote.model.Conversation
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

    suspend fun loadConversations() {
        isLoading = true
        error = ""

        try {
            val response = ApiClient.service.getConversations()

            if (response.isSuccessful) {
                conversations = response.body()?.results ?: emptyList()
            } else {
                error = when (response.code()) {
                    401 -> "Your session has expired. Please sign in again."
                    else -> "Unable to load conversations. HTTP ${response.code()}"
                }
            }
        } catch (e: Exception) {
            error = e.localizedMessage ?: "Unable to connect to server."
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadConversations()
    }

    val filteredConversations = conversations.filter { conversation ->
        val matchesSearch = conversation.displayTitle.contains(
            search,
            ignoreCase = true
        )

        val matchesFilter = when (selectedFilter) {
            "Unread" -> conversation.unreadCount > 0
            "Groups" -> conversation.conversationType == "group"
            else -> true
        }

        matchesSearch && matchesFilter
    }

    Scaffold(
        containerColor = PageBackground,
        bottomBar = {
            NavigationBar(
                containerColor = Color.White,
                tonalElevation = 8.dp
            ) {
                val tabs = listOf(
                    "Home" to "⌂",
                    "Calls" to "📞",
                    "Chats" to "✉",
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
                                name,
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
                        "Connect. Communicate. Belong.",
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
                                if (selectedTab == "Chats") "Messages" else "Welcome back",
                                fontSize = 27.sp,
                                fontWeight = FontWeight.Bold,
                                color = DarkText
                            )

                            Text(
                                "Stay connected with your people.",
                                fontSize = 13.sp,
                                color = MutedText
                            )
                        }

                        TextButton(onClick = onLogout) {
                            Text("Logout", color = Purple)
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text("Search conversations...")
                        },
                        leadingIcon = {
                            Text("⌕", fontSize = 25.sp, color = MutedText)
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

                    // Stories placeholder area
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Your connections",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText
                        )

                        Spacer(Modifier.weight(1f))

                        Text(
                            "Stories coming soon",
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
                                "Share your moment",
                                fontWeight = FontWeight.SemiBold,
                                color = DarkText
                            )
                            Text(
                                "Stories will appear here.",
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
                            "Recent chats",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText
                        )

                        Spacer(Modifier.weight(1f))

                        Text(
                            "${conversations.size} conversations",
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
                                label = { Text(filter) },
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
                            Text("Refresh", color = Purple)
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
                                        Text("Try again")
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
                                            "No conversations yet"
                                        else
                                            "No matching conversations",
                                        fontWeight = FontWeight.Bold,
                                        color = DarkText
                                    )
                                    Text(
                                        "Your conversations will appear here.",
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
                            selectedTab,
                            fontSize = 25.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "This section will be connected next.",
                            color = MutedText
                        )
                        Spacer(Modifier.height(20.dp))
                        TextButton(onClick = onLogout) {
                            Text("Sign out")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationCard(
    conversation: Conversation,
    onClick: (String) -> Unit
) {

    val title = if (conversation.conversationType == "direct") {
        conversation.otherUser?.let {
            it.displayName.ifBlank { it.username }
        } ?: conversation.displayTitle.ifBlank { "Conversation" }
    } else {
        conversation.displayTitle.ifBlank { conversation.title ?: "Group" }
    }

    val message = conversation.lastMessage?.let {
        it.preview?.ifBlank { it.body } ?: it.body
    } ?: "Start a conversation"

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
            "Recent Calls & Contacts",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = DarkText
        )
        Text(
            "Start an audio or video call with your contacts",
            fontSize = 12.sp,
            color = MutedText
        )
        Spacer(Modifier.height(16.dp))

        if (conversations.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text("No contacts available for calling", color = MutedText)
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
                                    "Tap to open chat & call",
                                    fontSize = 12.sp,
                                    color = MutedText
                                )
                            }
                            Button(
                                onClick = { onOpenConversation(conversation.id, conversation.displayTitle) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Purple)
                            ) {
                                Text("Call", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
