package com.example.commonground.e2ee

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Shown on a new phone when the account has an encrypted key backup. The PIN opens it.
 * t(R.string.start_new) skips the backup: old encrypted messages then can't be read on this phone.
 */
@Composable
fun E2eeRestoreDialog(onFinished: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(t(R.string.restore_keys_title)) },
        text = {
            Column {
                Text(t(R.string.restore_keys_body))
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text(t(R.string.restore_secret_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && pin.length >= E2ee.MIN_PIN_LENGTH,
                onClick = {
                    scope.launch {
                        busy = true
                        error = ""
                        when (E2ee.restoreBackup(pin)) {
                            E2ee.RestoreResult.RESTORED, E2ee.RestoreResult.NO_BACKUP -> onFinished()
                            E2ee.RestoreResult.WRONG_PIN -> error = t(R.string.pin_wrong)
                            E2ee.RestoreResult.FAILED -> error = t(R.string.restore_failed)
                        }
                        busy = false
                    }
                }
            ) { Text(if (busy) t(R.string.restoring) else t(R.string.restore)) }
        },
        dismissButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        E2ee.registerDevice()
                        onFinished()
                    }
                }
            ) { Text(t(R.string.start_new)) }
        }
    )
}

/**
 * Sets or replaces the key backup. A generated recovery key is offered first (much stronger than a
 * PIN); a passphrase of at least [E2ee.MIN_NEW_SECRET_LENGTH] characters is the alternative.
 * After saving, the backup updates by itself when new chat keys arrive.
 */
@Composable
fun E2eeBackupDialog(onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val recoveryKey = remember { E2ee.newRecoveryKey() }
    var useRecoveryKey by remember { mutableStateOf(true) }
    var keySaved by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(t(R.string.backup_keys_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(t(R.string.backup_keys_body))
                Spacer(Modifier.height(12.dp))
                if (useRecoveryKey) {
                    Text(t(R.string.backup_recovery_key_body))
                    Spacer(Modifier.height(10.dp))
                    SelectionContainer {
                        Text(
                            text = recoveryKey,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(recoveryKey))
                        copied = true
                    }) { Text(if (copied) t(R.string.copied) else t(R.string.copy_button)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = keySaved, onCheckedChange = { keySaved = it })
                        Text(t(R.string.backup_recovery_key_saved))
                    }
                    TextButton(enabled = !busy, onClick = {
                        useRecoveryKey = false
                        error = ""
                    }) { Text(t(R.string.backup_use_passphrase)) }
                } else {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it },
                        label = { Text(t(R.string.backup_passphrase_min, E2ee.MIN_NEW_SECRET_LENGTH)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text(t(R.string.backup_confirm_passphrase)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(enabled = !busy, onClick = {
                        useRecoveryKey = true
                        error = ""
                    }) { Text(t(R.string.backup_use_recovery_key)) }
                }
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && (if (useRecoveryKey) keySaved else pin.length >= E2ee.MIN_NEW_SECRET_LENGTH),
                onClick = {
                    val secret = if (useRecoveryKey) recoveryKey else pin
                    when {
                        !useRecoveryKey && pin != confirm -> error = t(R.string.pins_mismatch)
                        else -> scope.launch {
                            busy = true
                            error = ""
                            val saved = E2ee.createBackup(secret)
                            busy = false
                            if (saved) onSaved() else error = t(R.string.backup_failed)
                        }
                    }
                }
            ) { Text(if (busy) t(R.string.saving) else t(R.string.save_backup)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(t(R.string.cancel)) }
        }
    )
}

/**
 * The security code of a chat: 60 digits both people compare. Matching codes prove the server
 * didn't add a device to read the chat. "Mark as verified" remembers this set of devices.
 */
@Composable
fun SafetyCodeDialog(conversationId: Int, name: String, onDismiss: () -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var verified by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(conversationId) {
        code = E2ee.safetyCode(conversationId)
        verified = E2ee.isVerified(conversationId)
        E2ee.acknowledgeSecurityChange(conversationId)
        loaded = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(R.string.safety_code_title)) },
        text = {
            Column {
                val current = code
                when {
                    !loaded -> Text(t(R.string.loading))
                    current == null -> Text(t(R.string.safety_code_unavailable))
                    else -> {
                        Text(t(R.string.safety_code_body, name))
                        Spacer(Modifier.height(12.dp))
                        SelectionContainer {
                            Text(
                                text = current.chunked(18).joinToString("\n"),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (verified) {
                            Spacer(Modifier.height(10.dp))
                            Text(t(R.string.safety_code_verified), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (loaded && code != null && !verified) {
                TextButton(onClick = {
                    scope.launch {
                        E2ee.markVerified(conversationId)
                        verified = true
                    }
                }) { Text(t(R.string.safety_code_mark_verified)) }
            } else {
                TextButton(onClick = onDismiss) { Text(t(R.string.close)) }
            }
        },
        dismissButton = {
            if (loaded && code != null && !verified) {
                TextButton(onClick = onDismiss) { Text(t(R.string.close)) }
            }
        }
    )
}
