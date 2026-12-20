package com.example.commonground

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings

import com.example.commonground.ui.theme.*

import com.example.commonground.R
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.commonground.i18n.Strings.t


import android.app.Activity
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import com.example.commonground.i18n.Strings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.RadioButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.local.ThemeStore
import com.example.commonground.data.remote.model.NotificationPreferences
import com.example.commonground.e2ee.E2ee
import com.example.commonground.e2ee.E2eeBackupDialog
import com.example.commonground.data.remote.model.PasswordChangeRequest
import com.example.commonground.data.remote.model.ProfileUpdate
import com.example.commonground.data.remote.model.TwoFactorStatus
import com.example.commonground.data.remote.model.UserProfile
import com.example.commonground.data.remote.model.AccountDeleteRequest
import com.example.commonground.data.auth.SessionManager
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.commonground.data.local.TextSizeStore
import com.example.commonground.data.local.NotificationPreviewStore
import com.example.commonground.data.local.DataSaverStore
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.runtime.mutableLongStateOf
import retrofit2.Response

private const val SETTINGS_TAG = "SettingsScreen"
private const val BIO_MAX = 300
private const val INTERESTS_MAX = 500
private const val DEFAULT_ABOUT = "Hey there! I am using CommonGround."

private val PageColor: Color @Composable get() = appPage
private val MutedColor: Color @Composable get() = appMuted
private val DangerColor = Color(0xFFD93025)

// Only fully translated languages are offered, so the whole app is always in one language.
// Names are shown in their own language, so they don't change with the app language.
private val SETTINGS_LANGUAGES = listOf(
    "en" to t(R.string.language_english),
    "sw" to t(R.string.language_kiswahili)
)

private val settingsGson = Gson()

/** The pages reachable from Settings. ROOT is the main list. */
private enum class SettingsPage { ROOT, EDIT_PROFILE, PRIVACY, NOTIFICATIONS, ACCOUNT, APPEARANCE, STORAGE, ACCESSIBILITY }

/**
 * The Profile tab, laid out like WhatsApp's Settings: a profile card at the top, then
 * Account, Privacy and Notifications pages, and Sign out at the bottom.
 */
@Composable
fun ProfileScreen(onLogout: () -> Unit, onOpenTool: (MessagesTool) -> Unit = {}) {
    var profile by remember { mutableStateOf<UserProfile?>(null) }
    var prefs by remember { mutableStateOf<NotificationPreferences?>(null) }
    var twoFactor by remember { mutableStateOf<TwoFactorStatus?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf("") }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf(SettingsPage.ROOT) }
    var notice by remember { mutableStateOf("") }
    var confirmSignOut by remember { mutableStateOf(false) }
    // Sign out always asks first: it removes this account's messages and keys from the phone.
    val askSignOut: () -> Unit = { confirmSignOut = true }

    BackHandler(enabled = page != SettingsPage.ROOT) { page = SettingsPage.ROOT }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(t(R.string.sign_out_confirm_title)) },
            text = { Text(t(R.string.sign_out_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    onLogout()
                }) { Text(t(R.string.sign_out), color = DangerColor) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text(t(R.string.cancel)) }
            }
        )
    }

    LaunchedEffect(loadAttempt) {
        loading = true
        loadError = ""
        try {
            val response = ApiClient.service.getProfile()
            val body = response.body()
            if (response.isSuccessful && body != null) {
                profile = body
            } else {
                loadError = t(R.string.could_not_load_settings, response.code())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: t(R.string.connection_error)
        }
        // The other sections are optional: if they fail, their pages say so.
        try {
            val response = ApiClient.service.getNotificationPreferences()
            if (response.isSuccessful) prefs = response.body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(SETTINGS_TAG, "Notification preferences unavailable", e)
        }
        try {
            val response = ApiClient.service.getTwoFactorStatus()
            if (response.isSuccessful) twoFactor = response.body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(SETTINGS_TAG, "Two-step status unavailable", e)
        }
        loading = false
    }

    val current = profile
    when {
        current == null && loading -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) { CircularProgressIndicator() }

        current == null -> Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(loadError, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { loadAttempt++ }) { Text(t(R.string.retry)) }
        }

        else -> when (page) {
            SettingsPage.ROOT -> SettingsRoot(
                p = current,
                notice = notice,
                onOpen = { target ->
                    notice = ""
                    page = target
                },
                onSignOut = askSignOut,
                onOpenTool = onOpenTool
            )

            SettingsPage.EDIT_PROFILE -> SettingsEditProfilePage(
                p = current,
                onBack = { page = SettingsPage.ROOT },
                onSaved = { updated ->
                    profile = updated
                    notice = t(R.string.profile_saved)
                    page = SettingsPage.ROOT
                },
                onPhotoChanged = { updated -> profile = updated }
            )

            SettingsPage.PRIVACY -> SettingsPrivacyPage(
                p = current,
                onBack = { page = SettingsPage.ROOT },
                onChanged = { profile = it }
            )

            SettingsPage.NOTIFICATIONS -> SettingsNotificationsPage(
                prefs = prefs,
                onBack = { page = SettingsPage.ROOT },
                onChanged = { prefs = it }
            )

            SettingsPage.APPEARANCE -> SettingsAppearancePage(
                onBack = { page = SettingsPage.ROOT }
            )

            SettingsPage.STORAGE -> SettingsStoragePage(onBack = { page = SettingsPage.ROOT })

            SettingsPage.ACCESSIBILITY -> SettingsAccessibilityPage(onBack = { page = SettingsPage.ROOT })

            SettingsPage.ACCOUNT -> SettingsAccountPage(
                p = current,
                twoFactor = twoFactor,
                onBack = { page = SettingsPage.ROOT },
                onSignOut = askSignOut,
                onAccountDeleted = onLogout,
                onTwoFactorChanged = { twoFactor = it }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Root
// ---------------------------------------------------------------------------

@Composable
private fun SettingsRoot(
    p: UserProfile,
    notice: String,
    onOpen: (SettingsPage) -> Unit,
    onSignOut: () -> Unit,
    onOpenTool: (MessagesTool) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageColor)
            .verticalScroll(rememberScrollState())
    ) {
        // Profile card: tap to edit name, about and photo.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(appSurface)
                .clickable { onOpen(SettingsPage.EDIT_PROFILE) }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsAvatar(p = p, photoUrl = p.avatarUrl, size = 64.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(settingsFullName(p), color = appInk, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    p.bio.ifBlank { DEFAULT_ABOUT },
                    color = MutedColor,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text("›", fontSize = 24.sp, color = MutedColor)
        }

        if (notice.isNotBlank()) {
            Text(
                notice,
                color = Color(0xFF6554D9),
                modifier = Modifier.padding(start = 16.dp, top = 10.dp)
            )
        }

        Spacer(Modifier.height(10.dp))
        SettingsGroup {
            SettingsRow(Icons.Filled.Devices, t(R.string.settings_linked_devices), t(R.string.settings_linked_devices_desc)) {
                onOpenTool(MessagesTool.LINKED_DEVICES)
            }
        }

        Spacer(Modifier.height(10.dp))
        SettingsGroup {
            SettingsRow(Icons.Filled.Person, t(R.string.account), t(R.string.account_desc)) {
                onOpen(SettingsPage.ACCOUNT)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow(Icons.Filled.Lock, t(R.string.privacy), t(R.string.privacy_desc)) {
                onOpen(SettingsPage.PRIVACY)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow(Icons.Filled.Settings, t(R.string.appearance), t(R.string.appearance_desc)) {
                onOpen(SettingsPage.APPEARANCE)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow(Icons.Filled.Notifications, t(R.string.notifications), t(R.string.notifications_desc)) {
                onOpen(SettingsPage.NOTIFICATIONS)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow(Icons.Filled.Campaign, t(R.string.settings_broadcasts), t(R.string.settings_broadcasts_desc)) {
                onOpenTool(MessagesTool.BROADCAST)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow(Icons.Filled.Event, t(R.string.settings_events), t(R.string.settings_events_desc)) {
                onOpenTool(MessagesTool.EVENTS)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow(Icons.Filled.Storage, t(R.string.settings_storage), t(R.string.settings_storage_desc)) {
                onOpen(SettingsPage.STORAGE)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow(Icons.Filled.Accessibility, t(R.string.settings_accessibility), t(R.string.settings_accessibility_desc)) {
                onOpen(SettingsPage.ACCESSIBILITY)
            }
        }

        Spacer(Modifier.height(10.dp))
        SettingsGroup {
            SettingsRow(Icons.AutoMirrored.Filled.ExitToApp, t(R.string.sign_out), "", danger = true, onClick = onSignOut)
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------------------
// Sub-pages
// ---------------------------------------------------------------------------

@Composable
private fun SettingsAppearancePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val options = listOf(
        ThemeStore.SYSTEM to R.string.theme_system,
        ThemeStore.LIGHT to R.string.theme_light,
        ThemeStore.DARK to R.string.theme_dark
    )
    SettingsSubPage(title = t(R.string.appearance), onBack = onBack) {
        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(t(R.string.appearance_hint), color = MutedColor, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { ThemeStore.save(context, value) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = ThemeStore.mode == value, onClick = { ThemeStore.save(context, value) })
                        Text(t(label), color = appInk, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsStoragePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sizeBytes by remember { mutableLongStateOf(-1L) }
    var notice by remember { mutableStateOf("") }
    var clearing by remember { mutableStateOf(false) }
    var dataSaver by remember { mutableStateOf(DataSaverStore.enabled(context)) }

    LaunchedEffect(notice) {
        sizeBytes = withContext(Dispatchers.IO) { dirSize(context.cacheDir) }
    }

    SettingsSubPage(title = t(R.string.settings_storage), onBack = onBack) {
        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SettingsToggle(
                    title = t(R.string.data_saver_title),
                    subtitle = t(R.string.data_saver_desc),
                    checked = dataSaver,
                    enabled = true
                ) { on ->
                    dataSaver = on
                    DataSaverStore.setEnabled(context, on)
                }
            }
        }
        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(t(R.string.storage_app_cache), color = appInk, fontWeight = FontWeight.SemiBold)
                Text(
                    if (sizeBytes < 0) "…" else formatBytes(sizeBytes),
                    color = appMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
                Button(
                    enabled = !clearing,
                    onClick = {
                        clearing = true
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                            }
                            clearing = false
                            notice = t(R.string.storage_cleared)
                        }
                    }
                ) { Text(t(R.string.storage_clear_cache)) }
                if (notice.isNotBlank()) {
                    Text(notice, color = appMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

private fun dirSize(file: java.io.File): Long =
    if (file.isDirectory) file.listFiles()?.sumOf { dirSize(it) } ?: 0L else file.length()

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / 1048576.0)
    bytes >= 1L shl 10 -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
private fun SettingsAccessibilityPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val options = listOf(
        TextSizeStore.SMALL to R.string.text_size_small,
        TextSizeStore.DEFAULT to R.string.text_size_default,
        TextSizeStore.LARGE to R.string.text_size_large,
        TextSizeStore.LARGEST to R.string.text_size_largest
    )
    SettingsSubPage(title = t(R.string.settings_accessibility), onBack = onBack) {
        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(t(R.string.text_size), color = appInk, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp))
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { TextSizeStore.save(context, value) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = TextSizeStore.size == value, onClick = { TextSizeStore.save(context, value) })
                        Text(t(label), color = appInk, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSubPage(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(PageColor)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(appSurface)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ Back") }
            Text(title, color = appInk, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun SettingsEditProfilePage(
    p: UserProfile,
    onBack: () -> Unit,
    onSaved: (UserProfile) -> Unit,
    onPhotoChanged: (UserProfile) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var firstName by remember(p) { mutableStateOf(p.firstName) }
    var lastName by remember(p) { mutableStateOf(p.lastName) }
    var bio by remember(p) { mutableStateOf(p.bio) }
    var country by remember(p) { mutableStateOf(p.country) }
    var language by remember(p) { mutableStateOf(p.preferredLanguage) }
    var interests by remember(p) { mutableStateOf(p.interests) }
    var website by remember(p) { mutableStateOf(p.website) }
    var phone by remember(p) { mutableStateOf(p.phoneNumber) }
    var avatarUrl by remember(p) { mutableStateOf(p.avatarUrl) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var photoBusy by remember { mutableStateOf(false) }

    // Re-reads the profile so the card, this form and the header all show the new photo.
    // Stays on this page: leaving it would cancel this scope before the header is updated.
    suspend fun reloadProfile() {
        val body = ApiClient.service.getProfile().body() ?: return
        MyProfilePhoto.set(body.avatarUrl)
        onPhotoChanged(body)
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                photoBusy = true
                error = ""
                try {
                    val response = uploadProfilePhoto(context, uri)
                    when {
                        response == null -> error = t(R.string.could_not_read_photo)
                        response.isSuccessful -> reloadProfile()
                        else -> error = t(R.string.photo_upload_failed, settingsFirstError(response))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message ?: t(R.string.connection_error)
                } finally {
                    photoBusy = false
                }
            }
        }
    }

    fun removePhoto() {
        scope.launch {
            photoBusy = true
            error = ""
            try {
                val response = ApiClient.service.removeAvatar()
                if (response.isSuccessful) reloadProfile()
                else error = t(R.string.could_not_save, settingsFirstError(response))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: t(R.string.connection_error)
            } finally {
                photoBusy = false
            }
        }
    }

    fun validationError(): String? = when {
        bio.length > BIO_MAX -> t(R.string.bio_too_long, BIO_MAX)
        interests.length > INTERESTS_MAX -> t(R.string.interests_too_long, INTERESTS_MAX)
        website.isNotBlank() && !website.trim().startsWith("http") ->
            t(R.string.website_scheme)
        else -> null
    }

    fun save() {
        validationError()?.let {
            error = it
            return
        }
        scope.launch {
            saving = true
            error = ""
            try {
                val response = ApiClient.service.updateProfile(
                    ProfileUpdate(
                        firstName = firstName.trim(),
                        lastName = lastName.trim(),
                        bio = bio.trim(),
                        country = country.trim(),
                        preferredLanguage = language,
                        interests = interests.trim(),
                        avatarUrl = avatarUrl.trim(),
                        website = website.trim(),
                        isPrivate = p.isPrivate,
                        discoverableByContacts = p.discoverableByContacts,
                        phoneNumber = phone.trim().takeIf { it != p.phoneNumber }
                    )
                )
                val body = response.body()
                if (response.isSuccessful && body != null) {
                    onSaved(body)
                    // Apply the chosen language straight away, on this screen and every other.
                    if (language != Strings.current(context)) {
                        Strings.save(context, language)
                        (context as? Activity)?.recreate()
                    }
                } else {
                    error = t(R.string.could_not_save, settingsFirstError(response))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: t(R.string.connection_error)
            } finally {
                saving = false
            }
        }
    }

    SettingsSubPage(
        title = t(R.string.edit_profile),
        onBack = onBack,
        trailing = {
            // Always visible at the top, so saving does not depend on scrolling to the bottom.
            TextButton(onClick = { save() }, enabled = !saving) {
                Text(if (saving) t(R.string.saving) else t(R.string.save), fontWeight = FontWeight.SemiBold, color = Color(0xFF6554D9))
            }
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            SettingsAvatar(p = p, photoUrl = avatarUrl.trim(), size = 96.dp)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { photoPicker.launch("image/*") }, enabled = !photoBusy) {
                Text(t(R.string.change_photo))
            }
            if (avatarUrl.isNotBlank()) {
                TextButton(onClick = { removePhoto() }, enabled = !photoBusy) {
                    Text(t(R.string.remove_photo), color = DangerColor)
                }
            }
        }
        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsField(t(R.string.first_name), firstName) { firstName = it }
                SettingsField(t(R.string.last_name), lastName) { lastName = it }
                SettingsField(t(R.string.phone_number), phone, keyboard = KeyboardType.Phone) { phone = it }
                Text(t(R.string.phone_hint), color = appMuted, fontSize = 12.sp)
                SettingsField(t(R.string.about_count, bio.length, BIO_MAX), bio, singleLine = false) { bio = it }
                SettingsField(t(R.string.country), country) { country = it }
                SettingsField(t(R.string.interests), interests) { interests = it }
                SettingsField(t(R.string.website), website, keyboard = KeyboardType.Uri) { website = it }
                Text(t(R.string.language), color = appInk, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SETTINGS_LANGUAGES.forEach { (code, label) ->
                        FilterChip(
                            selected = language == code,
                            onClick = { language = code },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = { save() },
            enabled = !saving,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (saving) t(R.string.saving) else t(R.string.save))
        }
    }
}

@Composable
private fun SettingsPrivacyPage(
    p: UserProfile,
    onBack: () -> Unit,
    onChanged: (UserProfile) -> Unit
) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var showBlocked by remember { mutableStateOf(false) }
    // Device-only: whether notifications reveal the sender and message.
    var showNotifPreview by remember { mutableStateOf(NotificationPreviewStore.showPreview(ctx)) }

    // Each switch saves straight away, like WhatsApp. The full profile is sent so the
    // other fields keep their current values.
    fun change(update: ProfileUpdate) {
        scope.launch {
            busy = true
            error = ""
            try {
                val response = ApiClient.service.updateProfile(update)
                val body = response.body()
                if (response.isSuccessful && body != null) {
                    onChanged(body)
                } else {
                    error = t(R.string.could_not_save, settingsFirstError(response))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: t(R.string.connection_error)
            } finally {
                busy = false
            }
        }
    }

    SettingsSubPage(title = t(R.string.privacy), onBack = onBack) {
        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SettingsToggle(
                    title = t(R.string.private_profile),
                    subtitle = t(R.string.private_profile_desc),
                    checked = p.isPrivate,
                    enabled = !busy
                ) { on -> change(p.toProfileUpdate().copy(isPrivate = on)) }
                HorizontalDivider()
                SettingsToggle(
                    title = t(R.string.let_contacts_find),
                    subtitle = t(R.string.let_contacts_find_desc),
                    checked = p.discoverableByContacts,
                    enabled = !busy
                ) { on -> change(p.toProfileUpdate().copy(discoverableByContacts = on)) }
            }
        }
        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SettingsToggle(
                    title = t(R.string.notif_preview_title),
                    subtitle = t(R.string.notif_preview_desc),
                    checked = showNotifPreview,
                    enabled = true
                ) { on ->
                    showNotifPreview = on
                    NotificationPreviewStore.setShowPreview(ctx, on)
                }
            }
        }
        SettingsGroup {
            TextButton(
                onClick = { showBlocked = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            ) { Text(t(R.string.blocked_contacts), color = appInk) }
        }
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
    }

    if (showBlocked) {
        BlockedPeopleDialog(onDismiss = { showBlocked = false })
    }
}

@Composable
private fun SettingsNotificationsPage(
    prefs: NotificationPreferences?,
    onBack: () -> Unit,
    onChanged: (NotificationPreferences) -> Unit
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    fun change(update: NotificationPreferences) {
        scope.launch {
            busy = true
            error = ""
            try {
                val response = ApiClient.service.updateNotificationPreferences(update)
                val body = response.body()
                if (response.isSuccessful && body != null) {
                    onChanged(body)
                } else {
                    error = t(R.string.could_not_save, t(R.string.http_error, response.code()))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: t(R.string.connection_error)
            } finally {
                busy = false
            }
        }
    }

    SettingsSubPage(title = t(R.string.notifications), onBack = onBack) {
        if (prefs == null) {
            Text(
                t(R.string.notif_load_failed),
                color = MutedColor
            )
            return@SettingsSubPage
        }

        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(t(R.string.settings_alerts), color = MutedColor, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                SettingsToggle(t(R.string.messages), t(R.string.notif_messages_desc), prefs.messagesEnabled, !busy) {
                    change(prefs.copy(messagesEnabled = it))
                }
                HorizontalDivider()
                SettingsToggle(t(R.string.notif_discussions), t(R.string.notif_discussions_desc), prefs.discussionsEnabled, !busy) {
                    change(prefs.copy(discussionsEnabled = it))
                }
                HorizontalDivider()
                SettingsToggle(t(R.string.notif_communities), t(R.string.notif_communities_desc), prefs.communitiesEnabled, !busy) {
                    change(prefs.copy(communitiesEnabled = it))
                }
                HorizontalDivider()
                SettingsToggle(t(R.string.notif_mentions), t(R.string.notif_mentions_desc), prefs.mentionsEnabled, !busy) {
                    change(prefs.copy(mentionsEnabled = it))
                }
                HorizontalDivider()
                SettingsToggle(t(R.string.notif_social), t(R.string.notif_social_desc), prefs.socialEnabled, !busy) {
                    change(prefs.copy(socialEnabled = it))
                }
                HorizontalDivider()
                SettingsToggle(t(R.string.notif_system), t(R.string.notif_system_desc), prefs.systemEnabled, !busy) {
                    change(prefs.copy(systemEnabled = it))
                }
            }
        }

        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(t(R.string.on_this_device), color = MutedColor, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                SettingsToggle(t(R.string.notif_sounds), t(R.string.notif_sounds_desc), prefs.soundEnabled, !busy) {
                    change(prefs.copy(soundEnabled = it))
                }
                HorizontalDivider()
                SettingsToggle(t(R.string.notif_popups), t(R.string.notif_popups_desc), prefs.popupEnabled, !busy) {
                    change(prefs.copy(popupEnabled = it))
                }
            }
        }

        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SettingsToggle(t(R.string.notif_digest), t(R.string.notif_digest_desc), prefs.emailDigestEnabled, !busy) {
                    change(prefs.copy(emailDigestEnabled = it))
                }
            }
        }

        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun SettingsAccountPage(
    p: UserProfile,
    twoFactor: TwoFactorStatus?,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    onAccountDeleted: () -> Unit,
    onTwoFactorChanged: (TwoFactorStatus) -> Unit
) {
    val scope = rememberCoroutineScope()
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var messageIsError by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var backupNotice by remember { mutableStateOf("") }
    var showDelete by remember { mutableStateOf(false) }

    fun changePassword() {
        when {
            currentPassword.isBlank() || newPassword.isBlank() || confirmPassword.isBlank() -> {
                message = t(R.string.fill_password)
                messageIsError = true
                return
            }
            newPassword != confirmPassword -> {
                message = t(R.string.new_password_mismatch)
                messageIsError = true
                return
            }
        }
        scope.launch {
            busy = true
            message = ""
            try {
                // The server checks a CSRF token on this request, so fetch a fresh one first.
                val csrf = ApiClient.service.getCsrfToken().csrfToken
                val response = ApiClient.service.changePassword(
                    csrf,
                    PasswordChangeRequest(currentPassword, newPassword, confirmPassword)
                )
                if (response.isSuccessful) {
                    currentPassword = ""
                    newPassword = ""
                    confirmPassword = ""
                    message = t(R.string.password_changed)
                    messageIsError = false
                } else {
                    message = settingsFirstError(response)
                    messageIsError = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: t(R.string.connection_error)
                messageIsError = true
            } finally {
                busy = false
            }
        }
    }

    SettingsSubPage(title = t(R.string.account), onBack = onBack) {
        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsInfo(t(R.string.username), "@${p.username}")
                var showMyQr by remember { mutableStateOf(false) }
                TextButton(onClick = { showMyQr = true }) { Text(t(R.string.my_qr_button)) }
                if (showMyQr) {
                    MyContactQrDialog(username = p.username, onDismiss = { showMyQr = false })
                }
                SettingsInfo(t(R.string.email), p.email.ifBlank { "—" })
                SettingsInfo(
                    t(R.string.two_step),
                    when {
                        twoFactor == null -> t(R.string.unavailable_now)
                        twoFactor.enabled -> t(R.string.two_step_on, twoFactor.recoveryCodesLeft)
                        else -> t(R.string.off)
                    }
                )
                TwoStepSection(status = twoFactor, onChanged = onTwoFactorChanged)
            }
        }

        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t(R.string.encryption), color = appInk, fontWeight = FontWeight.SemiBold)
                Text(
                    t(R.string.encryption_desc),
                    color = MutedColor,
                    fontSize = 12.sp
                )
                SettingsInfo(t(R.string.this_phone), if (E2ee.hasLocalIdentity()) t(R.string.keys_ready) else t(R.string.keys_not_set_up))
                if (backupNotice.isNotBlank()) {
                    Text(backupNotice, color = MaterialTheme.colorScheme.primary)
                }
                OutlinedButton(
                    onClick = {
                        showBackup = true
                        backupNotice = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(t(R.string.backup_keys_title), color = appInk) }
            }
        }

        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t(R.string.change_password), color = appInk, fontWeight = FontWeight.SemiBold)
                SettingsPasswordField(t(R.string.current_password), currentPassword) { currentPassword = it }
                SettingsPasswordField(t(R.string.new_password), newPassword) { newPassword = it }
                SettingsPasswordField(t(R.string.confirm_new_password), confirmPassword) { confirmPassword = it }
                if (message.isNotBlank()) {
                    Text(
                        message,
                        color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
                Button(
                    onClick = { changePassword() },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (busy) t(R.string.saving) else t(R.string.change_password))
                }
            }
        }

        SignOutOthersButton()

        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
            Text(t(R.string.sign_out), color = DangerColor)
        }

        TextButton(onClick = { showDelete = true }, modifier = Modifier.fillMaxWidth()) {
            Text(t(R.string.delete_account), color = DangerColor)
        }
    }

    if (showDelete) {
        DeleteAccountDialog(
            needsCode = twoFactor?.enabled == true,
            onDismiss = { showDelete = false },
            onDeleted = {
                showDelete = false
                // The account is gone: stop using its session before the sign-out clean-up runs.
                SessionManager.clearSession()
                onAccountDeleted()
            }
        )
    }

    if (showBackup) {
        E2eeBackupDialog(
            onDismiss = { showBackup = false },
            onSaved = {
                showBackup = false
                backupNotice = t(R.string.keys_backed_up)
            }
        )
    }
}

/**
 * Permanently deletes the account on the server. The server asks for the password,
 * a two-step code when that is on, and the word DELETE.
 */
@Composable
private fun DeleteAccountDialog(needsCode: Boolean, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(t(R.string.delete_account)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(t(R.string.delete_account_body))
                SettingsPasswordField(t(R.string.current_password), password) {
                    password = it
                    error = ""
                }
                if (needsCode) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = {
                            code = it.take(32)
                            error = ""
                        },
                        label = { Text(t(R.string.delete_account_code)) },
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = confirm,
                    onValueChange = {
                        confirm = it.take(10)
                        error = ""
                    },
                    label = { Text(t(R.string.delete_account_type)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && confirm.trim().equals("DELETE", ignoreCase = true) && (!needsCode || code.isNotBlank()),
                onClick = {
                    scope.launch {
                        busy = true
                        error = ""
                        try {
                            ApiClient.service.getCsrfToken()
                            val response = ApiClient.account.deleteAccount(
                                AccountDeleteRequest(password = password, code = code.trim(), confirm = "DELETE")
                            )
                            if (response.isSuccessful) {
                                onDeleted()
                            } else {
                                error = settingsFirstError(response)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.message ?: t(R.string.connection_error)
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(if (busy) t(R.string.deleting) else t(R.string.delete_account_button), color = DangerColor) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}

// ---------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------

private fun settingsFullName(p: UserProfile): String =
    listOf(p.firstName, p.lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { p.username }

private fun UserProfile.toProfileUpdate(): ProfileUpdate = ProfileUpdate(
    firstName = firstName,
    lastName = lastName,
    bio = bio,
    country = country,
    preferredLanguage = preferredLanguage,
    interests = interests,
    avatarUrl = avatarUrl,
    website = website,
    isPrivate = isPrivate,
    discoverableByContacts = discoverableByContacts
)

@Composable
private fun SettingsAvatar(p: UserProfile, photoUrl: String, size: Dp) {
    UserAvatar(
        initials = (p.firstName.ifBlank { p.username }).firstOrNull()?.uppercase() ?: "?",
        photoPath = photoUrl.takeIf { it.isNotBlank() },
        size = size
    )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(appSurface),
        content = content
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (danger) DangerColor else MutedColor,
            modifier = Modifier.width(40.dp).size(24.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 16.sp,
                color = if (danger) DangerColor else appInk
            )
            if (subtitle.isNotBlank()) {
                Text(subtitle, fontSize = 13.sp, color = MutedColor)
            }
        }
        if (!danger) {
            Text("›", fontSize = 22.sp, color = MutedColor)
        }
    }
}

@Composable
private fun SettingsInfo(label: String, value: String) {
    Column {
        Text(label, color = MutedColor, fontSize = 12.sp)
        Text(value, color = appInk)
    }
}

@Composable
private fun SettingsField(
    label: String,
    value: String,
    singleLine: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        colors = ProfileFieldColors,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Typed text on the profile form always reads dark, whichever colour scheme the phone uses. */
private val ProfileFieldColors
    @Composable get() = OutlinedTextFieldDefaults.colors(
        focusedTextColor = appInk,
        unfocusedTextColor = appInk,
        cursorColor = Color(0xFF6554D9)
    )

@Composable
private fun SettingsPasswordField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SettingsToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = appInk)
            Text(subtitle, color = MutedColor, fontSize = 12.sp)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

/** The first error from a 400 response ({"field": ["..."]}), or the HTTP code. */
private fun settingsFirstError(response: Response<*>): String {
    val raw = response.errorBody()?.string()
    return try {
        val obj = settingsGson.fromJson(raw, JsonObject::class.java)
        val value = obj?.entrySet()?.firstOrNull()?.value
        when {
            value == null -> t(R.string.http_error, response.code())
            value.isJsonArray -> value.asJsonArray.firstOrNull()?.asString ?: t(R.string.http_error, response.code())
            else -> value.asString
        }
    } catch (e: Exception) {
        Log.w(SETTINGS_TAG, "Unreadable error body", e)
        t(R.string.http_error, response.code())
    }
}
