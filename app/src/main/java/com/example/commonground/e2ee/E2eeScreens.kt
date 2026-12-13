package com.example.commonground.e2ee

import androidx.compose.foundation.layout.Column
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
 * "Start new" skips the backup: old encrypted messages then can't be read on this phone.
 */
@Composable
fun E2eeRestoreDialog(onFinished: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Restore your encryption keys") },
        text = {
            Column {
                Text("Enter your backup PIN to open your encrypted messages on this phone. Without it, older encrypted messages can't be read here.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("Backup PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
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
                            E2ee.RestoreResult.WRONG_PIN -> error = "That PIN is wrong."
                            E2ee.RestoreResult.FAILED -> error = "Couldn't restore right now. Check your connection and try again."
                        }
                        busy = false
                    }
                }
            ) { Text(if (busy) "Restoring…" else "Restore") }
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
            ) { Text("Start new") }
        }
    )
}

/** Sets or replaces the backup PIN and uploads the current keys. */
@Composable
fun E2eeBackupDialog(onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Back up encryption keys") },
        text = {
            Column {
                Text("Your keys are sealed with this PIN before they leave the phone. The server can't read them, and we can't reset the PIN. If you forget it, the backup can't be opened.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("Backup PIN (at least ${E2ee.MIN_PIN_LENGTH} characters)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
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
                    when {
                        pin != confirm -> error = "The PINs don't match."
                        else -> scope.launch {
                            busy = true
                            error = ""
                            val saved = E2ee.createBackup(pin)
                            busy = false
                            if (saved) onSaved() else error = "Couldn't save the backup. Check your connection and try again."
                        }
                    }
                }
            ) { Text(if (busy) "Saving…" else "Save backup") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
        }
    )
}
