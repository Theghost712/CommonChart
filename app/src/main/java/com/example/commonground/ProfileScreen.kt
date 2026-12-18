package com.example.commonground

import com.example.commonground.R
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.commonground.data.remote.model.NotificationPreferences
import com.example.commonground.e2ee.E2ee
import com.example.commonground.e2ee.E2eeBackupDialog
import com.example.commonground.data.remote.model.PasswordChangeRequest
import com.example.commonground.data.remote.model.ProfileUpdate
import com.example.commonground.data.remote.model.TwoFactorStatus
import com.example.commonground.data.remote.model.UserProfile
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.Response

private const val SETTINGS_TAG = "SettingsScreen"
private const val BIO_MAX = 300
private const val INTERESTS_MAX = 500
private const val DEFAULT_ABOUT = "Hey there! I am using CommonGround."

private val PageColor = Color(0xFFF7F7FB)
private val MutedColor = Color(0xFF85859A)
private val DangerColor = Color(0xFFD93025)

// Only fully translated languages are offered, so the whole app is always in one language.
// Names are shown in their own language, so they don't change with the app language.
private val SETTINGS_LANGUAGES = listOf(
    "en" to t(R.string.language_english),
    "sw" to t(R.string.language_kiswahili)
)

private val settingsGson = Gson()

/** The pages reachable from Settings. ROOT is the main list. */
private enum class SettingsPage { ROOT, EDIT_PROFILE, PRIVACY, NOTIFICATIONS, ACCOUNT }

/**
 * The Profile tab, laid out like WhatsApp's Settings: a profile card at the top, then
 * Account, Privacy and Notifications pages, and Sign out at the bottom.
 */
@Composable
fun ProfileScreen(onLogout: () -> Unit) {
    var profile by remember { mutableStateOf<UserProfile?>(null) }
    var prefs by remember { mutableStateOf<NotificationPreferences?>(null) }
    var twoFactor by remember { mutableStateOf<TwoFactorStatus?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf("") }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf(SettingsPage.ROOT) }
    var notice by remember { mutableStateOf("") }

    BackHandler(enabled = page != SettingsPage.ROOT) { page = SettingsPage.ROOT }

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
                onSignOut = onLogout
            )

            SettingsPage.EDIT_PROFILE -> SettingsEditProfilePage(
                p = current,
                onBack = { page = SettingsPage.ROOT },
                onSaved = { updated ->
                    profile = updated
                    notice = t(R.string.profile_saved)
                    page = SettingsPage.ROOT
                }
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

            SettingsPage.ACCOUNT -> SettingsAccountPage(
                p = current,
                twoFactor = twoFactor,
                onBack = { page = SettingsPage.ROOT },
                onSignOut = onLogout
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
    onSignOut: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageColor)
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            t(R.string.settings),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
        )

        // Profile card: tap to edit name, about and photo.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .clickable { onOpen(SettingsPage.EDIT_PROFILE) }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsAvatar(p = p, photoUrl = p.avatarUrl, size = 64.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(settingsFullName(p), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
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
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 10.dp)
            )
        }

        Spacer(Modifier.height(10.dp))
        SettingsGroup {
            SettingsRow("🔑", t(R.string.account), t(R.string.account_desc)) {
                onOpen(SettingsPage.ACCOUNT)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow("🔒", t(R.string.privacy), t(R.string.privacy_desc)) {
                onOpen(SettingsPage.PRIVACY)
            }
            HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
            SettingsRow("🔔", t(R.string.notifications), t(R.string.notifications_desc)) {
                onOpen(SettingsPage.NOTIFICATIONS)
            }
        }

        Spacer(Modifier.height(10.dp))
        SettingsGroup {
            SettingsRow("⏻", t(R.string.sign_out), "", danger = true, onClick = onSignOut)
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------------------
// Sub-pages
// ---------------------------------------------------------------------------

@Composable
private fun SettingsSubPage(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(PageColor)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ Back") }
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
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
    onSaved: (UserProfile) -> Unit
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

    fun validationError(): String? = when {
        bio.length > BIO_MAX -> t(R.string.bio_too_long, BIO_MAX)
        interests.length > INTERESTS_MAX -> t(R.string.interests_too_long, INTERESTS_MAX)
        website.isNotBlank() && !website.trim().startsWith("http") ->
            t(R.string.website_scheme)
        avatarUrl.isNotBlank() && !avatarUrl.trim().startsWith("http") ->
            t(R.string.photo_link_scheme)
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

    SettingsSubPage(title = t(R.string.edit_profile), onBack = onBack) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            SettingsAvatar(p = p, photoUrl = avatarUrl.trim(), size = 96.dp)
        }
        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsField(t(R.string.first_name), firstName) { firstName = it }
                SettingsField(t(R.string.last_name), lastName) { lastName = it }
                SettingsField(t(R.string.phone_number), phone, keyboard = KeyboardType.Phone) { phone = it }
                Text(t(R.string.phone_hint), color = Color(0xFF85859A), fontSize = 12.sp)
                SettingsField(t(R.string.about_count, bio.length, BIO_MAX), bio, singleLine = false) { bio = it }
                SettingsField(t(R.string.country), country) { country = it }
                SettingsField(t(R.string.interests), interests) { interests = it }
                SettingsField(t(R.string.website), website, keyboard = KeyboardType.Uri) { website = it }
                SettingsField(t(R.string.photo_link), avatarUrl, keyboard = KeyboardType.Uri) { avatarUrl = it }
                Text(t(R.string.language), fontWeight = FontWeight.SemiBold)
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
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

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
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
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
                Text("Alerts", color = MutedColor, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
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
    onSignOut: () -> Unit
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
                SettingsInfo("Username", "@${p.username}")
                SettingsInfo(t(R.string.email), p.email.ifBlank { "—" })
                SettingsInfo(
                    t(R.string.two_step),
                    when {
                        twoFactor == null -> t(R.string.unavailable_now)
                        twoFactor.enabled -> t(R.string.two_step_on, twoFactor.recoveryCodesLeft)
                        else -> t(R.string.off)
                    }
                )
                Text(
                    t(R.string.two_step_not_yet),
                    color = MutedColor,
                    fontSize = 12.sp
                )
            }
        }

        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t(R.string.encryption), fontWeight = FontWeight.SemiBold)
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
                ) { Text(t(R.string.backup_keys_title)) }
            }
        }

        SettingsGroup {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t(R.string.change_password), fontWeight = FontWeight.SemiBold)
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

        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
            Text(t(R.string.sign_out), color = DangerColor)
        }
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
    val image = rememberRemoteImage(photoUrl.takeIf { it.startsWith("http") })
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = t(R.string.profile_photo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = (p.firstName.ifBlank { p.username }).firstOrNull()?.uppercase() ?: "?",
                color = Color.White,
                fontSize = (size.value / 2.5f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White),
        content = content
    )
}

@Composable
private fun SettingsRow(
    icon: String,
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
        Text(icon, fontSize = 20.sp, modifier = Modifier.width(40.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 16.sp,
                color = if (danger) DangerColor else Color.Unspecified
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
        Text(value)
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
        modifier = Modifier.fillMaxWidth()
    )
}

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
            Text(title)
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
