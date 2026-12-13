package com.example.commonground

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.ChatEventSummary
import com.example.commonground.data.remote.model.ChatPoll
import com.example.commonground.data.remote.model.EventItem
import kotlinx.coroutines.CancellationException
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

private const val ATTACH_TAG = "ChatAttachments"

/** Files over this size are refused before upload (the backend enforces the same limit). */
const val MAX_CHAT_FILE_BYTES = 25 * 1024 * 1024

/** The display name of a picked file, or null if the provider doesn't give one. */
fun queryFileName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (column >= 0 && cursor.moveToFirst()) {
            return cursor.getString(column)
        }
    }
    return null
}

/** The size of a picked file in bytes, or null if unknown. */
fun queryFileSize(context: Context, uri: Uri): Long? {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val column = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) {
            return cursor.getLong(column)
        }
    }
    return null
}

/**
 * Gets the phone's current position. Uses a recent fix if there is one, otherwise waits up to
 * 15 seconds for a new one. Calls [onResult] once, on the main thread; null if nothing is available.
 * The caller must already have location permission.
 */
@SuppressLint("MissingPermission")
fun requestCurrentLocation(context: Context, onResult: (Location?) -> Unit) {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .filter { manager.isProviderEnabled(it) }
    val lastKnown = providers.mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }

    if (lastKnown != null && System.currentTimeMillis() - lastKnown.time < 2 * 60_000) {
        onResult(lastKnown)
        return
    }
    if (providers.isEmpty()) {
        onResult(lastKnown)
        return
    }

    val handler = Handler(Looper.getMainLooper())
    var finished = false
    lateinit var listener: LocationListener

    fun finish(location: Location?) {
        if (finished) return
        finished = true
        manager.removeUpdates(listener)
        handler.removeCallbacksAndMessages(null)
        onResult(location ?: lastKnown)
    }

    listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = finish(location)
    }
    providers.forEach { provider ->
        manager.requestLocationUpdates(provider, 0L, 0f, listener)
    }
    handler.postDelayed({ finish(null) }, 15_000L)
}

/** Opens a link in whichever app handles it (the browser downloads files). */
fun Context.openLink(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Log.w(ATTACH_TAG, "No app can open $url", e)
    }
}

/**
 * Formats an ISO time from the API in this phone's time zone, e.g. "2030-01-01T10:00:00Z" →
 * "2030-01-01 13:00" on a UTC+3 phone. The API mixes offsets (UTC in chat, server-local in
 * the events list), so converting is what makes the same event show the same time everywhere.
 */
fun shortDate(iso: String): String = try {
    OffsetDateTime.parse(iso)
        .atZoneSameInstant(ZoneId.systemDefault())
        .format(SHORT_DATE_FORMAT)
} catch (e: DateTimeParseException) {
    iso.replace('T', ' ').take(16)
}

private val SHORT_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

@Composable
fun FileBubble(name: String, url: String?) {
    val context = LocalContext.current
    TextButton(
        enabled = url != null,
        onClick = { url?.let { context.openLink(it) } }
    ) {
        Text("📎 ${name.ifBlank { t(R.string.file) }}")
    }
}

@Composable
fun LocationBubble(latitude: Double?, longitude: Double?) {
    val context = LocalContext.current
    Column {
        Text("📍 Location", fontWeight = FontWeight.SemiBold)
        if (latitude != null && longitude != null) {
            Text(
                text = String.format(Locale.US, "%.5f, %.5f", latitude, longitude),
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = {
                context.openLink(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f", latitude, longitude, latitude, longitude))
            }) {
                Text(t(R.string.open_in_maps))
            }
        }
    }
}

@Composable
fun EventBubble(event: ChatEventSummary) {
    Column {
        Text("📅 ${event.title}", fontWeight = FontWeight.SemiBold)
        Text(event.community, style = MaterialTheme.typography.bodySmall)
        val when_ = shortDate(event.startsAt)
        val where = event.location.takeIf { it.isNotBlank() }
        Text(
            text = if (where != null) "$when_ · $where" else when_,
            style = MaterialTheme.typography.bodySmall
        )
        if (event.cancelled) {
            Text(t(R.string.cancelled), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** A poll with live counts. Tapping an option votes (or takes the vote back). */
@Composable
fun PollBubble(poll: ChatPoll, onOption: (Int) -> Unit) {
    val total = poll.options.sumOf { it.votes }
    Column {
        Text("📊 ${poll.question}", fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(4.dp))
        poll.options.forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOption(option.id) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (option.mine) "◉" else "○")
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(option.text)
                    LinearProgressIndicator(
                        progress = { if (total == 0) 0f else option.votes.toFloat() / total },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text("${option.votes}", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            text = if (poll.allowsMultiple) t(R.string.choose_one_or_more) else t(R.string.choose_one),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Dialog for writing a poll: a question and one option per line (2 to 6 options). */
@Composable
fun PollDialog(
    onSend: (question: String, options: List<String>, allowsMultiple: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var question by remember { mutableStateOf("") }
    var optionsText by remember { mutableStateOf("") }
    var allowsMultiple by remember { mutableStateOf(false) }

    val options = optionsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val valid = question.isNotBlank() &&
        question.trim().length <= 300 &&
        options.size in 2..6 &&
        options.all { it.length <= 100 } &&
        options.map { it.lowercase(Locale.ROOT) }.distinct().size == options.size

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.create_poll)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text(t(R.string.question)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = optionsText,
                    onValueChange = { optionsText = it },
                    label = { Text(t(R.string.poll_options)) },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = allowsMultiple, onCheckedChange = { allowsMultiple = it })
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(t(R.string.allow_several))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onSend(question.trim(), options, allowsMultiple) }
            ) {
                Text(t(R.string.send))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t(R.string.cancel))
            }
        }
    )
}

/** Bottom sheet listing upcoming community events the user can share. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventPickerSheet(onPick: (EventItem) -> Unit, onDismiss: () -> Unit) {
    var events by remember { mutableStateOf<List<EventItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        try {
            val response = ApiClient.service.getEvents(status = "scheduled", ordering = "starts_at")
            if (response.isSuccessful) {
                events = response.body()?.results.orEmpty()
            } else {
                error = t(R.string.events_load_failed, response.code())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: t(R.string.connection_error)
        } finally {
            loading = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(t(R.string.share_an_event), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            when {
                loading -> CircularProgressIndicator()
                error.isNotBlank() -> Text(error, color = MaterialTheme.colorScheme.error)
                events.isEmpty() -> Text(t(R.string.no_events))
                else -> events.forEach { event ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(event) }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(event.title, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${event.communityName} · ${shortDate(event.startsAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
