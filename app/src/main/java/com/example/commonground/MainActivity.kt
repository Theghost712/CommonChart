package com.example.commonground

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import com.example.commonground.i18n.Strings
import androidx.activity.compose.setContent
import com.example.commonground.calls.CallHost
import com.example.commonground.calls.GroupCallHost
import com.example.commonground.calls.GroupCallAlerts
import com.example.commonground.calls.GroupCallManager
import com.example.commonground.calls.CallManager
import com.example.commonground.e2ee.E2ee
import com.example.commonground.e2ee.E2eeRestoreDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.alerts.MessageAlerts
import com.example.commonground.presence.PresenceTracker
import com.example.commonground.alerts.PendingOpen
import com.example.commonground.core.AppVisibility
import com.example.commonground.core.network.ApiClient
import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.local.LocalData
import com.example.commonground.data.remote.model.LoginRequest
import com.example.commonground.data.remote.model.PasswordResetRequest
import com.example.commonground.data.remote.model.TwoFactorLoginRequest
import com.example.commonground.ui.theme.CommonGroundTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DELIVERY_CHECK_MS = 30_000L

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        // Every screen takes its text from the language saved for this user.
        val wrapped = Strings.wrap(newBase)
        Strings.init(wrapped)
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The saved session (cookies and identity) must be loaded before any request is made.
        SessionManager.init(applicationContext)
        CallManager.init(applicationContext)
        E2ee.init(applicationContext)
        MessageAlerts.init(applicationContext)
        com.example.commonground.data.local.ThemeStore.load(applicationContext)
        com.example.commonground.data.local.TextSizeStore.load(applicationContext)
        GroupCallAlerts.init(applicationContext)
        // Old decrypted copies of voice notes and files don't stay on the phone.
        val appContext = applicationContext
        Thread { LocalData.trimDecryptedCache(appContext) }.start()
        com.example.commonground.core.ImageCache.init(appContext)
        handleOpenIntent(intent)

        setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density.density,
                    density.fontScale * com.example.commonground.data.local.TextSizeStore.scale()
                )
            ) {
                CommonGroundTheme {
                    LoginScreen()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.onStart()
    }

    override fun onStop() {
        AppVisibility.onStop()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpenIntent(intent)
    }

    /** A tapped message notification asks to open its chat once the user is signed in. */
    private fun handleOpenIntent(intent: Intent?) {
        val id = intent?.getIntExtra(PendingOpen.EXTRA_CONVERSATION_ID, -1) ?: -1
        if (id > 0) {
            MessageAlerts.requestOpen(id)
            // A group call pop-up's Join button also asks to start the call once signed in.
            if (intent?.getBooleanExtra(GroupCallAlerts.EXTRA_JOIN_GROUP_CALL, false) == true) {
                GroupCallAlerts.requestJoin(id)
            }
            intent?.removeExtra(PendingOpen.EXTRA_CONVERSATION_ID)
        }
        // A tapped invite link (commonground://join/CODE) joins that group once signed in.
        val invite = intent?.data?.let { inviteCodeFrom(it.toString()) }
        if (invite != null) {
            PendingInvite.code.value = invite
            intent?.data = null
        }
    }
}

@Composable
fun LoginScreen() {

    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var isAuthenticated by remember {
        mutableStateOf(SessionManager.isLoggedIn())
    }
    // A saved session is turned back into a signed-in one at launch, without the password.
    var restoring by remember {
        mutableStateOf(!SessionManager.isLoggedIn() && SessionManager.hasSavedSession())
    }
    var message by remember { mutableStateOf("") }
    var messageIsError by remember { mutableStateOf(true) }
    var signUpMode by remember { mutableStateOf(false) }
    // Set after a correct password when the account has two-step sign-in on.
    var twoFactorChallenge by remember { mutableStateOf<String?>(null) }
    var twoFactorCode by remember { mutableStateOf("") }
    var showReset by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    var selectedConversationId by rememberSaveable {
        mutableStateOf<Int?>(null)
    }
    var selectedConversationName by rememberSaveable {
        mutableStateOf("")
    }

    val scope = rememberCoroutineScope()
    val activity = androidx.activity.compose.LocalActivity.current
    val appContext = LocalContext.current.applicationContext

    // At launch: sign back in with the saved session.
    LaunchedEffect(Unit) {
        if (!restoring) return@LaunchedEffect
        when (SessionManager.restore()) {
            SessionManager.RestoreResult.RESTORED -> {
                // Refresh the saved identity, in case the username changed on the server.
                try {
                    val response = ApiClient.account.me()
                    val user = response.body()
                    val token = SessionManager.accessToken
                    if (response.isSuccessful && user != null && user.username.isNotBlank() && token != null) {
                        SessionManager.saveSession(token, user)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The saved identity is still right; it is refreshed next time.
                }
                isAuthenticated = true
            }
            // No connection: open with what is on the phone; requests refresh the token once online.
            SessionManager.RestoreResult.OFFLINE -> isAuthenticated = true
            SessionManager.RestoreResult.SIGNED_OUT -> Unit
        }
        restoring = false
    }

    // The server ended the session (refresh refused): back to sign-in.
    val expiredCount by SessionManager.expiredCount.collectAsState()
    var handledExpiry by remember { mutableIntStateOf(SessionManager.expiredCount.value) }
    LaunchedEffect(expiredCount) {
        if (expiredCount > handledExpiry) {
            handledExpiry = expiredCount
            if (isAuthenticated) {
                isAuthenticated = false
                selectedConversationId = null
                password = ""
                twoFactorChallenge = null
                message = t(R.string.session_expired)
                messageIsError = true
            }
        }
    }

    /** Finishes a sign-in once the server has issued an access token. */
    suspend fun completeSignIn(access: String, recoveryCodesLeft: Int?) {
        SessionManager.updateAccessToken(access)
        val user = try {
            ApiClient.account.me().takeIf { it.isSuccessful }?.body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (user == null || user.username.isBlank()) {
            SessionManager.clearSession()
            message = t(R.string.account_load_failed)
            messageIsError = true
            return
        }
        if (SessionManager.saveSession(access, user)) {
            // Another account used this phone before: its messages and keys must not carry over.
            LocalData.wipeAccountData(appContext)
        }
        password = ""
        twoFactorChallenge = null
        twoFactorCode = ""
        message = ""
        if (recoveryCodesLeft != null) {
            Toast.makeText(appContext, t(R.string.recovery_codes_left_notice, recoveryCodesLeft), Toast.LENGTH_LONG).show()
        }
        isAuthenticated = true
    }

    /** Ends the session on the server and removes this account's data from the phone. */
    fun signOut() {
        if (signingOut) return
        signingOut = true
        scope.launch {
            try {
                // The server stops sending chat keys to this phone, then forgets the session.
                try {
                    ApiClient.service.unlinkDevice(E2ee.deviceId())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Offline: the device entry is replaced the next time this phone signs in.
                }
                try {
                    ApiClient.account.logout()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Offline: the refresh token still expires on its own.
                }
            } finally {
                SessionManager.clearSession()
                LocalData.wipeAccountData(appContext)
                isAuthenticated = false
                selectedConversationId = null
                password = ""
                message = t(R.string.signed_out)
                messageIsError = false
                signingOut = false
            }
        }
    }

    // Tells the server this phone has received messages, so senders see two grey ticks,
    // including for messages sent while this user was offline. Runs while signed in.
    LaunchedEffect(isAuthenticated) {
        while (isAuthenticated) {
            try {
                ApiClient.service.markAllDelivered()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Try again on the next round.
            }
            delay(DELIVERY_CHECK_MS)
        }
    }

    // Ringing and calls work from any screen, so the call socket follows the sign-in state.
    var needsKeyRestore by remember { mutableStateOf(false) }
    LaunchedEffect(isAuthenticated) {
        if (isAuthenticated) {
            // Apply the language chosen on the profile, including on a new phone after sign-in.
            runCatching { ApiClient.service.getProfile().body() }.getOrNull()?.let { profile ->
                val chosen = profile.preferredLanguage
                if (activity != null && chosen in Strings.SUPPORTED && chosen != Strings.current(activity)) {
                    Strings.save(activity, chosen)
                    activity.recreate()
                }
            }
            CallManager.connect()
            // A new phone with an existing backup should restore it before it creates its own keys.
            if (!E2ee.hasUsableIdentity() && E2ee.serverHasBackup()) {
                needsKeyRestore = true
            } else {
                E2ee.registerDevice()
            }
        } else {
            CallManager.disconnect()
            needsKeyRestore = false
        }
    }
    CallHost()
    GroupCallHost()

    // Message alerts: a socket while signed in, the notification permission on Android 13+,
    // and opening the chat a notification pointed to.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(isAuthenticated) {
        if (isAuthenticated) {
            MessageAlerts.connect()
            val context = activity ?: return@LaunchedEffect
            if (!MessageAlerts.canNotify(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            MessageAlerts.disconnect()
        }
    }
    // "Online" only while the app is on screen: the presence socket closes in the background.
    val appVisible by AppVisibility.visible.collectAsState()
    LaunchedEffect(isAuthenticated, appVisible) {
        if (isAuthenticated && appVisible) PresenceTracker.connect() else PresenceTracker.disconnect()
    }
    val pendingChat by PendingOpen.conversationId.collectAsState()
    LaunchedEffect(pendingChat, isAuthenticated) {
        val id = pendingChat ?: return@LaunchedEffect
        if (!isAuthenticated) return@LaunchedEffect
        val conversation = runCatching { ApiClient.service.getConversation(id).body() }.getOrNull()
        selectedConversationName = conversation?.displayTitle.orEmpty()
        selectedConversationId = id
        PendingOpen.conversationId.value = null
    }
    val pendingJoin by GroupCallAlerts.pendingJoin.collectAsState()
    LaunchedEffect(pendingJoin, isAuthenticated) {
        val id = pendingJoin ?: return@LaunchedEffect
        if (!isAuthenticated) return@LaunchedEffect
        GroupCallAlerts.takePendingJoin()
        GroupCallManager.requestJoin(id)
    }
    // A tapped invite link: join the group, then open it.
    val pendingInvite by PendingInvite.code.collectAsState()
    LaunchedEffect(pendingInvite, isAuthenticated) {
        val code = pendingInvite ?: return@LaunchedEffect
        if (!isAuthenticated) return@LaunchedEffect
        PendingInvite.code.value = null
        val joinedId = joinWithInvite(code)
        if (joinedId != null) {
            val conversation = runCatching { ApiClient.service.getConversation(joinedId).body() }.getOrNull()
            selectedConversationName = conversation?.displayTitle.orEmpty()
            selectedConversationId = joinedId
        }
    }
    if (isAuthenticated && needsKeyRestore) {
        E2eeRestoreDialog(onFinished = { needsKeyRestore = false })
    }

    if (restoring || signingOut) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    if (signingOut) t(R.string.signing_out) else t(R.string.signing_you_in),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    if (isAuthenticated) {
        val conversationId = selectedConversationId

        if (conversationId != null) {
            ChatScreen(conversationId = conversationId,
                contactName = selectedConversationName,
                currentUsername = SessionManager.currentUsername,
                onBack = {
                    selectedConversationId = null
                },
                onOpenConversation = { id, name ->
                    selectedConversationName = name
                    selectedConversationId = id
                }
            )

        }else{
            HomeScreen(
                onLogout = { signOut() },
                onOpenConversation = {id, name ->
                    selectedConversationId = id
                    selectedConversationName = name
                }
            )
        }
        return
    }

    if (showReset) {
        PasswordResetDialog(
            initialLogin = username,
            onDismiss = { showReset = false },
            onSent = {
                showReset = false
                message = t(R.string.reset_password_sent)
                messageIsError = false
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                // A soft purple wash at the top settling into the page colour — a calm hero.
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {

            // Brand mark: a rounded purple badge with a chat glyph.
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .background(
                        MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(22.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Forum,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "CommonGround",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = t(R.string.connection_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(34.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                elevation = CardDefaults.cardElevation(
                    defaultElevation = 4.dp
                )
            ) {

                Column(
                    modifier = Modifier.padding(24.dp)
                ) {

                    val challenge = twoFactorChallenge

                    when {
                        signUpMode -> {
                            SignUpSection(
                                onCreated = { createdUsername ->
                                    username = createdUsername
                                    password = ""
                                    signUpMode = false
                                    message = t(R.string.account_created)
                                    messageIsError = false
                                },
                                onBackToSignIn = {
                                    signUpMode = false
                                    message = ""
                                }
                            )
                        }

                        challenge != null -> {
                            Text(
                                text = t(R.string.two_step_title),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = t(R.string.two_step_prompt),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            OutlinedTextField(
                                value = twoFactorCode,
                                onValueChange = {
                                    twoFactorCode = it.take(32)
                                    message = ""
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(t(R.string.two_step_code_label)) },
                                singleLine = true,
                                enabled = !isLoading,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    keyboardType = KeyboardType.Ascii
                                ),
                                shape = RoundedCornerShape(14.dp)
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Button(
                                onClick = {
                                    scope.launch {
                                        isLoading = true
                                        message = ""
                                        try {
                                            val response = ApiClient.account.twoFactorLogin(
                                                TwoFactorLoginRequest(challenge = challenge, code = twoFactorCode.trim())
                                            )
                                            val body = response.body()
                                            val access = body?.access
                                            if (response.isSuccessful && !access.isNullOrBlank()) {
                                                completeSignIn(access, body?.recoveryCodesLeft)
                                            } else {
                                                messageIsError = true
                                                when (response.code()) {
                                                    401 -> {
                                                        twoFactorChallenge = null
                                                        password = ""
                                                        message = t(R.string.two_step_expired)
                                                    }
                                                    429 -> message = t(R.string.two_step_locked)
                                                    else -> message = t(R.string.two_step_wrong_code)
                                                }
                                            }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            message = t(R.string.server_unreachable_short)
                                            messageIsError = true
                                        } finally {
                                            isLoading = false
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                                enabled = !isLoading && twoFactorCode.isNotBlank(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(if (isLoading) t(R.string.verifying) else t(R.string.verify_button))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(
                                onClick = {
                                    twoFactorChallenge = null
                                    twoFactorCode = ""
                                    password = ""
                                    message = ""
                                },
                                enabled = !isLoading,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text(t(R.string.use_another_account))
                            }
                        }

                        else -> {
                            Text(
                                text = t(R.string.sign_in),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = t(R.string.sign_in_subtitle),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(28.dp))

                            OutlinedTextField(
                                value = username,
                                onValueChange = {
                                    username = it
                                    message = ""
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(t(R.string.username_or_email)) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Person, contentDescription = null)
                                },
                                singleLine = true,
                                enabled = !isLoading,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None,
                                    keyboardType = KeyboardType.Email
                                ),
                                shape = RoundedCornerShape(14.dp)
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            OutlinedTextField(
                                value = password,
                                onValueChange = {
                                    password = it
                                    message = ""
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(t(R.string.password)) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Lock, contentDescription = null)
                                },
                                singleLine = true,
                                enabled = !isLoading,
                                visualTransformation = if (showPassword) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = if (showPassword) t(R.string.hide) else t(R.string.show)
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password
                                ),
                                shape = RoundedCornerShape(14.dp)
                            )

                            TextButton(
                                onClick = { showReset = true },
                                enabled = !isLoading,
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text(t(R.string.forgot_password))
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Button(
                                onClick = {
                                    scope.launch {

                                        isLoading = true
                                        message = ""

                                        try {
                                            val csrfResponse =
                                                ApiClient.service.getCsrfToken()

                                            val response =
                                                ApiClient.service.login(
                                                    csrfToken = csrfResponse.csrfToken,
                                                    request = LoginRequest(
                                                        username = username.trim(),
                                                        password = password
                                                    )
                                                )

                                            val result = response.body()
                                            val access = result?.access
                                            val newChallenge = result?.challenge

                                            if (response.isSuccessful && result?.twoFactorRequired == true && !newChallenge.isNullOrBlank()) {
                                                twoFactorChallenge = newChallenge
                                                twoFactorCode = ""
                                            } else if (response.isSuccessful && !access.isNullOrBlank()) {
                                                completeSignIn(access, null)
                                            } else {
                                                messageIsError = true
                                                message = if (response.code() == 401) {
                                                    t(R.string.login_wrong_credentials)
                                                } else {
                                                    serverReason(response.errorBody(), t(R.string.login_failed, response.code()))
                                                }
                                            }

                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            message = t(R.string.server_unreachable_short)
                                            messageIsError = true
                                        } finally {
                                            isLoading = false
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                                enabled = !isLoading &&
                                    username.isNotBlank() &&
                                    password.isNotBlank(),
                                shape = RoundedCornerShape(14.dp)
                            ) {

                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(t(R.string.signing_in))
                                } else {
                                    Text(
                                        text = t(R.string.sign_in_button),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    t(R.string.new_to_commonground),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = {
                                    signUpMode = true
                                    message = ""
                                }) {
                                    Text(t(R.string.create_account))
                                }
                            }
                        }
                    }

                    if (message.isNotBlank()) {

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = message,
                            color = if (messageIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            // A quiet trust cue: the app really is end-to-end encrypted.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = t(R.string.encrypted_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

/** "Forgot password?": the server emails a reset link. The answer never says whether the account exists. */
@Composable
private fun PasswordResetDialog(initialLogin: String, onDismiss: () -> Unit, onSent: () -> Unit) {
    var login by remember { mutableStateOf(initialLogin.trim()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(t(R.string.reset_password_title)) },
        text = {
            Column {
                Text(t(R.string.reset_password_body))
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = login,
                    onValueChange = {
                        login = it
                        error = ""
                    },
                    label = { Text(t(R.string.username_or_email)) },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
                if (error.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && login.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        error = ""
                        try {
                            // The CSRF cookie must exist before this form-style request.
                            ApiClient.service.getCsrfToken()
                            val response = ApiClient.account.requestPasswordReset(PasswordResetRequest(login.trim()))
                            if (response.isSuccessful) {
                                onSent()
                            } else {
                                error = serverReason(response.errorBody(), t(R.string.try_again))
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = t(R.string.server_unreachable_short)
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(t(R.string.send_link)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}
