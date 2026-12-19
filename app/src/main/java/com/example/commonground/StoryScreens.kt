package com.example.commonground

import com.example.commonground.ui.theme.*

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.StoryItem
import com.example.commonground.data.remote.model.StoryReactionRequest
import com.example.commonground.data.remote.model.StoryReplyRequest
import com.example.commonground.data.remote.model.StoryTrayEntry
import com.example.commonground.data.remote.model.PersonSearchItem
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.IconButton
import java.time.OffsetDateTime
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import android.graphics.BitmapFactory

private val StoryInk: Color @Composable get() = appInk
private val StoryMuted: Color @Composable get() = appMuted
internal val StoryAccent = Color(0xFF6554D9)
private val StoryUnseen = Color(0xFF6554D9)

/** WhatsApp green, used only on the Updates tab (rings, add badge, camera and pencil buttons). */
val UpdatesGreen = Color(0xFF25D366)
private val StorySeen = Color(0xFFC9C9D6)

/** Background colours for text stories; the keys match Story.BACKGROUNDS on the server. */
internal val STORY_BACKGROUNDS = linkedMapOf(
    "violet" to Color(0xFF6554D9),
    "sunset" to Color(0xFFF97316),
    "ocean" to Color(0xFF0EA5E9),
    "forest" to Color(0xFF16A34A),
    "night" to Color(0xFF1E293B),
    "rose" to Color(0xFFE11D48),
    "sun" to Color(0xFFEAB308),
    "mint" to Color(0xFF14B8A6),
    "plum" to Color(0xFF86198F),
    "sand" to Color(0xFFC2A878),
    "navy" to Color(0xFF1E3A8A),
    "coral" to Color(0xFFFF7A59),
)

private const val RecentPreviewCount = 3

/** Background colour of a text status, matching the composer's swatches. */
private fun storyColorFor(key: String): Color = STORY_BACKGROUNDS[key] ?: StoryAccent

/** Time of the newest story, shown the way chat rows show times (e.g. 01:20, Yesterday, 19/12). */
private fun latestStoryLabel(stories: List<StoryItem>): String? =
    stories.mapNotNull { story ->
        story.createdAt?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
    }.maxOrNull()?.let { formatChatTime(it) }

/** Pick people by search for the "except" / "only" audiences. Selection is kept until the story is posted. */
@Composable
internal fun StoryPeoplePicker(title: String, selected: List<PersonSearchItem>, onChange: (List<PersonSearchItem>) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PersonSearchItem>>(emptyList()) }
    LaunchedEffect(query) {
        val term = query.trim()
        if (term.length < 2) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        try {
            val response = ApiClient.service.searchPeople(term)
            if (response.isSuccessful) results = response.body()?.results.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            results = emptyList()
        }
    }
    val chosen = selected.map { it.id }.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${selected.size}", color = StoryMuted, fontSize = 13.sp)
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(60) },
            label = { Text(t(R.string.story_search_people)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        val shown = if (query.trim().length >= 2) results else selected
        shown.forEach { person ->
            val added = person.id in chosen
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onChange(if (added) selected.filter { it.id != person.id } else selected + person)
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(person.username, modifier = Modifier.weight(1f))
                Text(
                    if (added) t(R.string.story_remove) else t(R.string.story_add),
                    color = if (added) MaterialTheme.colorScheme.primary else StoryMuted,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (shown.isEmpty()) {
            Text(t(R.string.story_search_hint), color = StoryMuted, fontSize = 13.sp)
        }
    }
}

/** WhatsApp-style Status: "My status" first, then recent updates from people you follow. Owns its loading, composer and viewer. */
@Composable
fun StatusSection(addRequest: Int = 0, textRequest: Int = 0, privacyRequest: Int = 0, query: String = "") {
    var entries by remember { mutableStateOf<List<StoryTrayEntry>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    var composing by remember { mutableStateOf(false) }
    var viewingIndex by remember { mutableStateOf<Int?>(null) }
    var showAllRecent by remember { mutableStateOf(false) }
    var composeAsText by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }

    // The camera button on the Updates tab bumps addRequest; the pencil bumps textRequest.
    LaunchedEffect(addRequest) {
        if (addRequest > 0) {
            composeAsText = false
            composing = true
        }
    }
    LaunchedEffect(privacyRequest) {
        if (privacyRequest > 0) showPrivacy = true
    }
    LaunchedEffect(textRequest) {
        if (textRequest > 0) {
            composeAsText = true
            composing = true
        }
    }

    LaunchedEffect(refresh) {
        try {
            val response = ApiClient.service.getStoryTray()
            if (response.isSuccessful) entries = response.body().orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the last list; the next refresh tries again.
        }
    }

    val mine = entries.firstOrNull { entry -> entry.stories.any { it.isOwn } }
    val others = entries.filter { entry -> entry.stories.none { it.isOwn } }
    val needle = query.trim()
    val shownOthers = if (needle.isBlank()) others else others.filter { entry ->
        entry.user.displayName.contains(needle, ignoreCase = true) || entry.user.username.contains(needle, ignoreCase = true)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                t(R.string.story_section),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = StoryInk,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showPrivacy = true }) {
                Icon(Icons.Filled.Lock, contentDescription = t(R.string.story_privacy), tint = StoryMuted)
            }
        }
        StatusRow(
            name = t(R.string.story_my_status),
            subtitle = if (mine != null) latestStoryLabel(mine.stories) ?: t(R.string.story_tap_add) else t(R.string.story_tap_add),
            initials = t(R.string.story_you).take(1).uppercase(),
            photoPath = mine?.user?.avatarUrl,
            preview = mine?.stories?.lastOrNull(),
            ring = mine?.let { if (it.allSeen) StorySeen else UpdatesGreen },
            onClick = {
                if (mine != null) viewingIndex = entries.indexOf(mine) else composing = true
            },
            onAdd = { composing = true }
        )

        if (shownOthers.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                t(R.string.story_recent),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = StoryMuted
            )
            val visible = if (showAllRecent) shownOthers else shownOthers.take(RecentPreviewCount)
            visible.forEach { entry ->
                val name = entry.user.displayName.ifBlank { entry.user.username }
                StatusRow(
                    name = name,
                    subtitle = latestStoryLabel(entry.stories) ?: t(R.string.story_count, entry.stories.size),
                    initials = name.take(1).uppercase(),
                    photoPath = entry.user.avatarUrl,
                    preview = entry.stories.lastOrNull(),
                    ring = if (entry.allSeen) StorySeen else UpdatesGreen,
                    onClick = { viewingIndex = entries.indexOf(entry) }
                )
            }
            if (shownOthers.size > RecentPreviewCount) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAllRecent = !showAllRecent }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (showAllRecent) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = StoryMuted,
                        modifier = Modifier.padding(start = 14.dp).size(24.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        if (showAllRecent) t(R.string.story_view_less)
                        else t(R.string.story_view_more, shownOthers.size - RecentPreviewCount),
                        color = StoryMuted,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }

    if (showPrivacy) {
        StoryPrivacyDialog(onDismiss = { showPrivacy = false })
    }

    if (composing) {
        StoryComposer(
            startAsText = composeAsText,
            onDismiss = { composing = false },
            onPosted = {
                composing = false
                refresh++
            }
        )
    }

    viewingIndex?.let { start ->
        StoryViewer(
            entries = entries,
            startUser = start,
            onDismiss = {
                viewingIndex = null
                refresh++
            }
        )
    }
}

/** One Status row: a ring around the photo (purple unseen, grey seen), the name, and a count. */
@Composable
private fun StatusRow(
    name: String,
    subtitle: String,
    initials: String,
    photoPath: String?,
    ring: Color?,
    onClick: () -> Unit,
    onAdd: (() -> Unit)? = null,
    preview: StoryItem? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(ring ?: Color.Transparent)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(appSurface)
                    .padding(2.dp),
                contentAlignment = Alignment.Center
            ) {
                if (preview != null && preview.mediaType == "text") {
                    // WhatsApp-style: a text status is a coloured disc with its words in it.
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(storyColorFor(preview.background)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            preview.text.take(6).ifBlank { initials },
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    UserAvatar(
                        initials = initials,
                        photoPath = preview?.let { it.thumbnailUrl ?: it.mediaUrl } ?: photoPath,
                        size = 50.dp
                    )
                }
            }
            if (onAdd != null) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(UpdatesGreen)
                        .clickable(onClick = onAdd),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = t(R.string.story_add_status),
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                name,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = StoryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                fontSize = 13.sp,
                color = StoryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StoryViewer(entries: List<StoryTrayEntry>, startUser: Int, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    // Every story in tray order, so one tap moves on to the next person's stories.
    var items by remember(entries) {
        mutableStateOf(entries.flatMap { entry -> entry.stories.map { entry.user to it } })
    }
    val firstOfStart = entries.take(startUser).sumOf { it.stories.size }
    var index by remember { mutableIntStateOf(firstOfStart) }
    var reply by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(items.size) {
        if (items.isEmpty()) onDismiss()
    }
    if (items.isEmpty()) return

    index = index.coerceIn(0, items.lastIndex)
    val (user, story) = items[index]
    var replyFocused by remember { mutableStateOf(false) }
    // Like Instagram: the story holds still while you are typing a reply.
    val paused = reply.isNotBlank() || replyFocused || confirmDelete
    val isVideo = story.mediaType == "video"
    // Audio moves on when its clip has finished playing.
    val isAudio = story.mediaType == "audio"
    // "Status 2 of 3": position among this person's stories in the viewer.
    val sameUser = items.filter { it.first.username == user.username }
    val position = sameUser.indexOfFirst { it.second.id == story.id } + 1

    fun next() {
        if (index < items.lastIndex) index++ else onDismiss()
    }

    fun previous() {
        if (index > 0) index--
    }

    // Mark seen once per story, the way the web app does.
    LaunchedEffect(story.id) {
        if (!story.isOwn && !story.seen) {
            try {
                ApiClient.service.markStoryViewed(story.id)
                items = items.map { (u, s) -> u to if (s.id == story.id) s.copy(seen = true) else s }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // It will be marked on the next visit.
            }
        }
    }

    // Photos and text advance after their duration; videos wait for the user.
    LaunchedEffect(story.id, paused) {
        if (paused || isVideo || isAudio) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = story.durationMs.coerceAtLeast(1000), easing = LinearEasing))
        next()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            // Taps: left third goes back, the rest goes forward. They sit underneath the
            // content so buttons on the story (such as audio play) still get their taps.
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight().clickable { previous() })
                Box(modifier = Modifier.weight(2f).fillMaxHeight().clickable { next() })
            }
            StoryContent(story = story, onAudioFinished = { next() })

            Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.3f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.value)
                            .fillMaxHeight()
                            .background(Color.White)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(
                        initials = user.displayName.ifBlank { user.username }.take(1).uppercase(),
                        photoPath = user.avatarUrl,
                        size = 34.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (story.isOwn) t(R.string.story_you) else user.displayName.ifBlank { user.username },
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            t(R.string.story_counter, position, sameUser.size),
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 12.sp
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("✕", color = Color.White) }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (notice.isNotBlank()) {
                    Text(notice, color = Color.White, fontSize = 13.sp)
                }
                if (story.isOwn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            t(R.string.story_views, story.viewCount ?: 0),
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { confirmDelete = true }) {
                            Text(t(R.string.story_delete), color = Color(0xFFFCA5A5), fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ReactionBar(current = story.myReaction) { emoji ->
                            scope.launch {
                                try {
                                    val response = if (story.myReaction == emoji) {
                                        ApiClient.service.removeStoryReaction(story.id)
                                    } else {
                                        ApiClient.service.reactToStory(story.id, StoryReactionRequest(emoji))
                                    }
                                    if (response.isSuccessful) {
                                        val next = response.body()?.myReaction
                                        items = items.map { (u, s) -> u to if (s.id == story.id) s.copy(myReaction = next) else s }
                                    } else {
                                        notice = t(R.string.story_reaction_failed)
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    notice = t(R.string.story_reaction_failed)
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (story.allowReshare) {
                            TextButton(onClick = {
                                scope.launch {
                                    try {
                                        val response = ApiClient.service.reshareStory(story.id)
                                        notice = when {
                                            response.isSuccessful -> t(R.string.story_reshared)
                                            response.code() == 403 -> t(R.string.story_reshare_blocked)
                                            else -> t(R.string.story_reshare_failed)
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        notice = t(R.string.story_reshare_failed)
                                    }
                                }
                            }) {
                                Text(t(R.string.story_reshare), color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = reply,
                            onValueChange = { reply = it.take(1000) },
                            placeholder = { Text(t(R.string.story_reply_hint), color = Color.White.copy(alpha = 0.7f)) },
                            modifier = Modifier.weight(1f).onFocusChanged { replyFocused = it.isFocused },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.6f),
                                cursorColor = Color.White
                            )
                        )
                        Button(
                            onClick = {
                                val body = reply.trim()
                                if (body.isEmpty()) return@Button
                                scope.launch {
                                    try {
                                        val response = ApiClient.service.replyToStory(story.id, StoryReplyRequest(body))
                                        if (response.isSuccessful) {
                                            reply = ""
                                            notice = t(R.string.story_reply_sent)
                                        } else {
                                            notice = t(R.string.story_reply_failed)
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        notice = t(R.string.story_reply_failed)
                                    }
                                }
                            },
                            enabled = reply.isNotBlank()
                        ) {
                            Text(t(R.string.story_send))
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t(R.string.story_delete_title)) },
            text = { Text(t(R.string.story_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            val response = ApiClient.service.deleteStory(story.id)
                            if (response.isSuccessful) {
                                items = items.filterNot { it.second.id == story.id }
                            } else {
                                notice = t(R.string.story_delete_failed)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            notice = t(R.string.story_delete_failed)
                        }
                    }
                }) { Text(t(R.string.story_delete), color = Color(0xFFDC2626)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(t(R.string.cancel)) }
            }
        )
    }
}

/** The picture, text or video frame of one story. */
@Composable
private fun StoryContent(story: StoryItem, onAudioFinished: () -> Unit = {}) {
    val context = LocalContext.current
    if (story.mediaType == "text") {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(STORY_BACKGROUNDS[story.background] ?: StoryAccent)
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                story.text,
                color = Color.White,
                fontSize = 28.sp,
                fontFamily = statusFontFamily(story.font),
                fontWeight = statusFontWeight(story.font),
                textAlign = TextAlign.Center
            )
        }
        return
    }

    if (story.mediaType == "audio") {
        Box(
            modifier = Modifier.fillMaxSize().background(StoryAccent).padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            AudioClip(
                source = absoluteMediaUrl(story.mediaUrl)?.let { Uri.parse(it) },
                title = story.title,
                durationMs = story.durationMs,
                onDark = true,
                onFinished = onAudioFinished
            )
        }
        return
    }

    val picturePath = if (story.mediaType == "video") story.thumbnailUrl else story.mediaUrl
    val bitmap by produceState<ImageBitmap?>(initialValue = null, picturePath) {
        value = picturePath?.let { path ->
            withContext(Dispatchers.IO) { absoluteMediaUrl(path)?.let { downloadImage(it) } }
        }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        bitmap?.let { Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }

        if (story.mediaType == "video") {
            if (story.processing.isNotBlank()) {
                Text(t(R.string.story_processing), color = Color.White, fontWeight = FontWeight.SemiBold)
            } else {
                // Videos open in the phone's video player.
                Button(onClick = {
                    absoluteMediaUrl(story.mediaUrl)?.let { url ->
                        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")
                        context.startActivity(Intent.createChooser(intent, null))
                    }
                }) {
                    Text(t(R.string.story_play))
                }
            }
        }
    }
}
