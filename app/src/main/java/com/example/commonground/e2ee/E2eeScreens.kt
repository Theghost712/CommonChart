package com.example.commonground.e2ee

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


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
                    label = { Text(t(R.string.backup_pin)) },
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
        title = { Text(t(R.string.backup_keys_title)) },
        text = {
            Column {
                Text(t(R.string.backup_keys_body))
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text(t(R.string.backup_pin_min, E2ee.MIN_PIN_LENGTH)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(t(R.string.confirm_pin)) },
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
                        pin != confirm -> error = t(R.string.pins_mismatch)
                        else -> scope.launch {
                            busy = true
                            error = ""
                            val saved = E2ee.createBackup(pin)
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
