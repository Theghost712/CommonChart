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

private val StoryInk: Color @Composable get() = appInk
private val StoryMuted: Color @Composable get() = appMuted
private val StoryAccent = Color(0xFF6554D9)
private val StoryUnseen = Color(0xFF6554D9)

/** WhatsApp green, used only on the Updates tab (rings, add badge, camera and pencil buttons). */
val UpdatesGreen = Color(0xFF25D366)
private val StorySeen = Color(0xFFC9C9D6)

/** Background colours for text stories; the keys match Story.BACKGROUNDS on the server. */
private val STORY_BACKGROUNDS = linkedMapOf(
    "violet" to Color(0xFF6554D9),
    "sunset" to Color(0xFFF97316),
    "ocean" to Color(0xFF0EA5E9),
    "forest" to Color(0xFF16A34A),
    "night" to Color(0xFF1E293B),
    "rose" to Color(0xFFE11D48),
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
private fun StoryPeoplePicker(title: String, selected: List<PersonSearchItem>, onChange: (List<PersonSearchItem>) -> Unit) {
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
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text(t(R.string.story_privacy)) },
            text = { Text(t(R.string.story_privacy_body)) },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text(t(R.string.close)) } }
        )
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
private fun StoryComposer(startAsText: Boolean = false, onDismiss: () -> Unit, onPosted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(if (startAsText) "text" else "photo") }
    var mediaUri by remember { mutableStateOf<Uri?>(null) }
    var caption by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var background by remember { mutableStateOf("violet") }
    var audience by remember { mutableStateOf("followers") }
    var namedPeople by remember { mutableStateOf<List<PersonSearchItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) mediaUri = uri
    }
    val canPost = !busy && if (mode == "photo") mediaUri != null else text.isNotBlank()

    fun post() {
        busy = true
        error = ""
        scope.launch {
            try {
                val plain = "text/plain".toMediaType()
                val typeValue: String
                var filePart: MultipartBody.Part? = null
                if (mode == "photo") {
                    val uri = mediaUri ?: return@launch
                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                    typeValue = if (mime.startsWith("video/")) "video" else "image"
                    val bytes = withContext(Dispatchers.IO) { readUriBytes(context, uri) }
                    if (bytes == null) {
                        error = t(R.string.story_post_failed)
                        return@launch
                    }
                    filePart = MultipartBody.Part.createFormData(
                        name = "file",
                        filename = "story",
                        body = bytes.toRequestBody(mime.toMediaType())
                    )
                } else {
                    typeValue = "text"
                }
                val body = if (mode == "photo") caption.trim() else text.trim()
                val named = audience == "except" || audience == "only"
                if (audience == "only" && namedPeople.isEmpty()) {
                    error = t(R.string.story_choose_people)
                    return@launch
                }
                val response = ApiClient.service.createStory(
                    mediaType = typeValue.toRequestBody(plain),
                    text = body.toRequestBody(plain),
                    background = background.toRequestBody(plain),
                    audience = audience.toRequestBody(plain),
                    audienceUserIds = if (named) namedPeople.joinToString(",") { it.id.toString() }.toRequestBody(plain) else null,
                    file = filePart
                )
                if (response.isSuccessful) {
                    onPosted()
                } else {
                    error = t(R.string.story_post_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = t(R.string.story_post_failed)
            } finally {
                busy = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // The page is always white, so its controls use the light scheme even in dark mode.
        MaterialTheme(colorScheme = lightColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (!busy) onDismiss() }) { Text(t(R.string.close)) }
                    Text(
                        t(R.string.share_moment),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == "photo",
                        onClick = { mode = "photo" },
                        label = { Text(t(R.string.story_tab_media)) }
                    )
                    FilterChip(
                        selected = mode == "text",
                        onClick = { mode = "text" },
                        label = { Text(t(R.string.story_tab_text)) }
                    )
                }

                if (mode == "photo") {
                    OutlinedButton(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (mediaUri == null) t(R.string.story_pick_media) else t(R.string.story_media_chosen))
                    }
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it.take(500) },
                        label = { Text(t(R.string.story_caption)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    val bg = STORY_BACKGROUNDS[background] ?: StoryAccent
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(bg)
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text.ifBlank { t(R.string.story_text_hint) },
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(500) },
                        label = { Text(t(R.string.story_text_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        STORY_BACKGROUNDS.forEach { (key, color) ->
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (background == key) Color(0xFF202033) else Color.Transparent)
                                    .clickable { background = key }
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(color)
                            )
                        }
                    }
                }

                Text(t(R.string.story_audience), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = audience == "followers",
                        onClick = { audience = "followers" },
                        label = { Text(t(R.string.story_audience_followers)) }
                    )
                    FilterChip(
                        selected = audience == "close_friends",
                        onClick = { audience = "close_friends" },
                        label = { Text(t(R.string.story_audience_close)) }
                    )
                    FilterChip(
                        selected = audience == "except",
                        onClick = { audience = "except" },
                        label = { Text(t(R.string.story_audience_except)) }
                    )
                    FilterChip(
                        selected = audience == "only",
                        onClick = { audience = "only" },
                        label = { Text(t(R.string.story_audience_only)) }
                    )
                }
                if (audience == "except" || audience == "only") {
                    StoryPeoplePicker(
                        title = t(if (audience == "except") R.string.story_hide_from else R.string.story_share_with),
                        selected = namedPeople,
                        onChange = { namedPeople = it }
                    )
                }

                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                }

                Button(
                    onClick = { post() },
                    enabled = canPost,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (busy) t(R.string.story_posting) else t(R.string.story_post))
                }
            }
        }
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
        if (paused || isVideo) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = story.durationMs.coerceAtLeast(1000), easing = LinearEasing))
        next()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            StoryContent(story = story)

            // Taps: left third goes back, the rest goes forward.
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight().clickable { previous() })
                Box(modifier = Modifier.weight(2f).fillMaxHeight().clickable { next() })
            }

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
                    Text(
                        if (story.isOwn) t(R.string.story_you) else user.displayName.ifBlank { user.username },
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
private fun StoryContent(story: StoryItem) {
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
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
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
