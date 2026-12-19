package com.example.commonground

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.model.BlockedPerson
import com.example.commonground.data.remote.model.PasswordAndCodeRequest
import com.example.commonground.data.remote.model.PasswordOnlyRequest
import com.example.commonground.data.remote.model.SignOutEverywhereRequest
import com.example.commonground.data.remote.model.TwoFactorCodeRequest
import com.example.commonground.data.remote.model.TwoFactorStatus
import com.example.commonground.i18n.Strings.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Two-step sign-in in Settings > Account: turn on (password, authenticator key, first code,
 * recovery codes), turn off, and replace recovery codes. Mirrors the backend's /auth/2fa/ views.
 */
@Composable
fun TwoStepSection(status: TwoFactorStatus?, onChanged: (TwoFactorStatus) -> Unit) {
    var setup by remember { mutableStateOf(false) }
    var disable by remember { mutableStateOf(false) }
    var newCodes by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.primary)
        if (status?.enabled == true) {
            OutlinedButton(onClick = { newCodes = true }, modifier = Modifier.fillMaxWidth()) {
                Text(t(R.string.two_step_new_codes))
            }
            OutlinedButton(onClick = { disable = true }, modifier = Modifier.fillMaxWidth()) {
                Text(t(R.string.two_step_turn_off))
            }
        } else if (status != null) {
            OutlinedButton(onClick = { setup = true }, modifier = Modifier.fillMaxWidth()) {
                Text(t(R.string.two_step_turn_on))
            }
        }
    }

    if (setup) {
        TwoStepSetupDialog(
            onDismiss = { setup = false },
            onEnabled = { codes ->
                setup = false
                onChanged(TwoFactorStatus(enabled = true, recoveryCodesLeft = codes))
            }
        )
    }
    if (disable) {
        PasswordAndCodeDialog(
            title = t(R.string.two_step_turn_off),
            onDismiss = { disable = false },
            submit = { password, code ->
                val response = ApiClient.account.disableTwoFactor(PasswordAndCodeRequest(password, code))
                if (response.isSuccessful) null else serverReason(response.errorBody(), t(R.string.try_again))
            },
            onDone = {
                disable = false
                notice = t(R.string.two_step_off_done)
                onChanged(TwoFactorStatus(enabled = false, recoveryCodesLeft = 0))
            }
        )
    }
    if (newCodes) {
        var codes by remember { mutableStateOf<List<String>?>(null) }
        val shown = codes
        if (shown == null) {
            PasswordAndCodeDialog(
                title = t(R.string.two_step_new_codes),
                onDismiss = { newCodes = false },
                submit = { password, code ->
                    val response = ApiClient.account.newRecoveryCodes(PasswordAndCodeRequest(password, code))
                    val body = response.body()
                    if (response.isSuccessful && body != null) {
                        codes = body.recoveryCodes
                        null
                    } else {
                        serverReason(response.errorBody(), t(R.string.try_again))
                    }
                },
                onDone = { }
            )
        } else {
            RecoveryCodesDialog(codes = shown, onDone = {
                newCodes = false
                onChanged(TwoFactorStatus(enabled = true, recoveryCodesLeft = shown.size))
            })
        }
    }
}

@Composable
private fun TwoStepSetupDialog(onDismiss: () -> Unit, onEnabled: (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var password by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf<String?>(null) }
    var otpauth by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codes by remember { mutableStateOf<List<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val shownCodes = codes
    if (shownCodes != null) {
        RecoveryCodesDialog(codes = shownCodes, onDone = { onEnabled(shownCodes.size) })
        return
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(t(R.string.two_step_setup_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val key = secret
                if (key == null) {
                    Text(t(R.string.two_step_setup_password))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = "" },
                        label = { Text(t(R.string.current_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(t(R.string.two_step_setup_scan))
                    SelectionContainer {
                        Text(key.chunked(4).joinToString(" "), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    }
                    Row {
                        TextButton(onClick = { clipboard.setText(AnnotatedString(key)) }) { Text(t(R.string.copy_button)) }
                        TextButton(onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(otpauth)))
                            } catch (e: ActivityNotFoundException) {
                                error = t(R.string.two_step_no_app)
                            }
                        }) { Text(t(R.string.two_step_open_app)) }
                    }
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter { c -> c.isDigit() }.take(6); error = "" },
                        label = { Text(t(R.string.two_step_code_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && (if (secret == null) password.isNotBlank() else code.length == 6),
                onClick = {
                    scope.launch {
                        busy = true
                        error = ""
                        try {
                            ApiClient.service.getCsrfToken()
                            if (secret == null) {
                                val response = ApiClient.account.startTwoFactorSetup(PasswordOnlyRequest(password))
                                val body = response.body()
                                if (response.isSuccessful && body != null && body.secret.isNotBlank()) {
                                    secret = body.secret
                                    otpauth = body.otpauthUri
                                    password = ""
                                } else {
                                    error = serverReason(response.errorBody(), t(R.string.try_again))
                                }
                            } else {
                                val response = ApiClient.account.confirmTwoFactor(TwoFactorCodeRequest(code))
                                val body = response.body()
                                if (response.isSuccessful && body != null) {
                                    codes = body.recoveryCodes
                                } else {
                                    error = serverReason(response.errorBody(), t(R.string.two_step_wrong_code))
                                }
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
            ) { Text(t(R.string.continue_button)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}

/** Asks for the password and a two-step code, then runs [submit]; it returns an error or null when done. */
@Composable
private fun PasswordAndCodeDialog(
    title: String,
    onDismiss: () -> Unit,
    submit: suspend (password: String, code: String) -> String?,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = "" },
                    label = { Text(t(R.string.current_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.take(32); error = "" },
                    label = { Text(t(R.string.two_step_code_prompt)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && password.isNotBlank() && code.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        error = ""
                        try {
                            ApiClient.service.getCsrfToken()
                            val problem = submit(password, code.trim())
                            if (problem == null) onDone() else error = problem
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = t(R.string.server_unreachable_short)
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(t(R.string.continue_button)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}

@Composable
private fun RecoveryCodesDialog(codes: List<String>, onDone: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = {},
        title = { Text(t(R.string.two_step_codes_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t(R.string.two_step_codes_body))
                SelectionContainer {
                    Text(codes.joinToString("\n"), fontFamily = FontFamily.Monospace)
                }
                TextButton(onClick = { clipboard.setText(AnnotatedString(codes.joinToString("\n"))) }) {
                    Text(t(R.string.copy_button))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text(t(R.string.done_button)) } }
    )
}

/** "Sign out of all other devices": the server revokes every other session and keeps this one. */
@Composable
fun SignOutOthersButton() {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            enabled = !busy,
            onClick = {
                scope.launch {
                    busy = true
                    message = ""
                    try {
                        ApiClient.service.getCsrfToken()
                        val response = ApiClient.account.signOutEverywhere(SignOutEverywhereRequest(keepCurrent = true))
                        val access = response.body()?.access
                        if (response.isSuccessful && !access.isNullOrBlank()) {
                            // The old tokens were revoked; the server issued new ones for this phone.
                            SessionManager.updateAccessToken(access)
                            message = t(R.string.sign_out_others_done)
                        } else {
                            message = serverReason(response.errorBody(), t(R.string.try_again))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = t(R.string.server_unreachable_short)
                    } finally {
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(t(R.string.sign_out_others)) }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary)
    }
}

/** The people this account has blocked, with Unblock. */
@Composable
fun BlockedPeopleDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf<List<BlockedPerson>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busyUser by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val response = ApiClient.account.blockedPeople()
            people = if (response.isSuccessful) response.body().orEmpty() else null
            failed = !response.isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.blocked_contacts)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                val list = people
                when {
                    failed -> Text(t(R.string.blocked_load_failed), color = MaterialTheme.colorScheme.error)
                    list == null -> Text(t(R.string.loading))
                    list.isEmpty() -> Text(t(R.string.blocked_none))
                    else -> list.forEach { person ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(person.shownName, fontWeight = FontWeight.SemiBold)
                                Text("@${person.username}")
                            }
                            TextButton(
                                enabled = busyUser == null,
                                onClick = {
                                    scope.launch {
                                        busyUser = person.username
                                        try {
                                            val response = ApiClient.account.unblock(person.username)
                                            if (response.isSuccessful) {
                                                people = people?.filterNot { it.username == person.username }
                                            }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            // Stays in the list; the user can try again.
                                        } finally {
                                            busyUser = null
                                        }
                                    }
                                }
                            ) { Text(t(R.string.unblock)) }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t(R.string.close)) } }
    )
}
