package com.example.commonground

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.commonground.calls.CallHost
import com.example.commonground.calls.CallManager
import com.example.commonground.e2ee.E2ee
import com.example.commonground.e2ee.E2eeRestoreDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.model.LoginRequest
import com.example.commonground.ui.theme.CommonGroundTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CallManager.init(applicationContext)
        E2ee.init(applicationContext)

        setContent {
            CommonGroundTheme {
                LoginScreen()
            }
        }
    }
}

@Composable
fun LoginScreen() {

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var isAuthenticated by remember {
        mutableStateOf(SessionManager.isLoggedIn())
    }
    var message by remember { mutableStateOf("") }
    var selectedConversationId by remember {
        mutableStateOf<Int?>(null)
    }
    var selectedConversationName by remember {
        mutableStateOf("")
    }

    val scope = rememberCoroutineScope()

    // Ringing and calls work from any screen, so the call socket follows the sign-in state.
    var needsKeyRestore by remember { mutableStateOf(false) }
    LaunchedEffect(isAuthenticated) {
        if (isAuthenticated) {
            CallManager.connect()
            // A new phone with an existing backup should restore it before it creates its own keys.
            if (!E2ee.hasLocalIdentity() && E2ee.serverHasBackup()) {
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
    if (isAuthenticated && needsKeyRestore) {
        E2eeRestoreDialog(onFinished = { needsKeyRestore = false })
    }

    if (isAuthenticated) {
        val conversationId = selectedConversationId

        if (conversationId != null) {
            ChatScreen(conversationId = conversationId,
                contactName = selectedConversationName,
                currentUsername = SessionManager.currentUsername,
                onBack = {
                    selectedConversationId = null
                }
            )

        }else{
            HomeScreen(
                onLogout = {
                    SessionManager.clearSession()
                    isAuthenticated = false
                    selectedConversationId = null
                    password = ""
                    message = "You have signed out."
                },
                onOpenConversation = {id, name ->
                    selectedConversationId = id
                    selectedConversationName = name
                }
            )
        }
        return
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {

            Text(
                text = "CommonGround",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Connect. Communicate. Belong.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(38.dp))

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

                    Text(
                        text = if (isAuthenticated) {
                            "Welcome back!"
                        } else {
                            "Sign in"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = if (isAuthenticated) {
                            "You are connected to CommonGround."
                        } else {
                            "Sign in to continue to your community."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!isAuthenticated) {

                        Spacer(modifier = Modifier.height(28.dp))

                        OutlinedTextField(
                            value = username,
                            onValueChange = {
                                username = it
                                message = ""
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Username or email") },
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
                            label = { Text("Password") },
                            singleLine = true,
                            enabled = !isLoading,
                            visualTransformation = if (showPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                TextButton(
                                    onClick = {
                                        showPassword = !showPassword
                                    }
                                ) {
                                    Text(
                                        if (showPassword) "Hide" else "Show"
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password
                            ),
                            shape = RoundedCornerShape(14.dp)
                        )

                        Spacer(modifier = Modifier.height(22.dp))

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

                                        when {
                                            response.isSuccessful &&
                                                result?.twoFactorRequired == true -> {
                                                message =
                                                    "Two-factor authentication is required. We will add the verification screen next."
                                            }

                                            response.isSuccessful &&
                                                !result?.access.isNullOrBlank() -> {

                                                SessionManager.saveSession(
                                                    token = result.access,
                                                    username = username.trim()
                                                )

                                                isAuthenticated = true
                                                message = "Login successful."
                                            }

                                            else -> {
                                                message =
                                                    result?.detail
                                                        ?: "Login failed. HTTP ${response.code()}"
                                            }
                                        }

                                    } catch (e: Exception) {
                                        message =
                                            "Connection error: ${
                                                e.localizedMessage
                                                    ?: "Please try again."
                                            }"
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
                                Text("Signing in...")
                            } else {
                                Text(
                                    text = "Sign In",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (message.isNotBlank()) {

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = message,
                            color = if (
                                message.contains("successful", true)
                            ) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    if (isAuthenticated) {

                        Spacer(modifier = Modifier.height(24.dp))

                        Button(
                            onClick = {
                                SessionManager.clearSession()
                                isAuthenticated = false
                                password = ""
                                message = "You have signed out."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sign Out")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "A place where everyone belongs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
