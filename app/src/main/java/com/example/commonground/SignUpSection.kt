package com.example.commonground

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.RegisterRequest
import com.example.commonground.i18n.Strings.t
import com.google.gson.JsonParser
import kotlinx.coroutines.launch
import retrofit2.Response

/**
 * Create-account form: first name, last name, username, email, phone number and password.
 * Calls [onCreated] with the new username once the server accepts the account.
 */
@Composable
fun SignUpSection(
    onCreated: (username: String) -> Unit,
    onBackToSignIn: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val filled = listOf(firstName, lastName, username, email, phone, password, confirm).all { it.isNotBlank() }

    fun submit() {
        if (password != confirm) {
            error = t(R.string.passwords_differ)
            return
        }
        scope.launch {
            loading = true
            error = ""
            try {
                val csrf = ApiClient.service.getCsrfToken().csrfToken
                val response = ApiClient.service.register(
                    csrfToken = csrf,
                    request = RegisterRequest(
                        firstName = firstName.trim(),
                        lastName = lastName.trim(),
                        username = username.trim(),
                        email = email.trim(),
                        phoneNumber = phone.trim(),
                        password = password,
                        passwordConfirm = confirm
                    )
                )
                if (response.isSuccessful) {
                    onCreated(username.trim())
                } else {
                    error = t(R.string.sign_up_failed, firstServerError(response))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = t(R.string.sign_up_failed, e.localizedMessage ?: t(R.string.try_again))
            } finally {
                loading = false
            }
        }
    }

    Text(
        text = t(R.string.create_account),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = t(R.string.sign_up_subtitle),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(22.dp))

    SignUpField(t(R.string.first_name), firstName, enabled = !loading) { firstName = it; error = "" }
    Spacer(modifier = Modifier.height(12.dp))
    SignUpField(t(R.string.last_name), lastName, enabled = !loading) { lastName = it; error = "" }
    Spacer(modifier = Modifier.height(12.dp))
    SignUpField(
        t(R.string.username), username, enabled = !loading,
        keyboard = KeyboardType.Ascii, capitalization = KeyboardCapitalization.None
    ) { username = it; error = "" }
    Spacer(modifier = Modifier.height(12.dp))
    SignUpField(
        t(R.string.email), email, enabled = !loading,
        keyboard = KeyboardType.Email, capitalization = KeyboardCapitalization.None
    ) { email = it; error = "" }
    Spacer(modifier = Modifier.height(12.dp))
    SignUpField(t(R.string.phone_number), phone, enabled = !loading, keyboard = KeyboardType.Phone) {
        phone = it
        error = ""
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text(t(R.string.phone_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    Spacer(modifier = Modifier.height(12.dp))
    SignUpField(
        t(R.string.password), password, enabled = !loading,
        keyboard = KeyboardType.Password, secret = true
    ) { password = it; error = "" }
    Spacer(modifier = Modifier.height(12.dp))
    SignUpField(
        t(R.string.confirm_password), confirm, enabled = !loading,
        keyboard = KeyboardType.Password, secret = true, last = true,
        onDone = { if (filled) submit() }
    ) { confirm = it; error = "" }

    if (error.isNotBlank()) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }

    Spacer(modifier = Modifier.height(20.dp))

    Button(
        onClick = { submit() },
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        enabled = !loading && filled,
        shape = RoundedCornerShape(14.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(t(R.string.signing_up))
        } else {
            Text(t(R.string.sign_up_button), fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(t(R.string.already_have_account), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onBackToSignIn, enabled = !loading) {
            Text(t(R.string.sign_in))
        }
    }
}

@Composable
private fun SignUpField(
    label: String,
    value: String,
    enabled: Boolean,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    secret: Boolean = false,
    last: Boolean = false,
    onDone: () -> Unit = {},
    onChange: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val softKeyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization,
            keyboardType = keyboard,
            imeAction = if (last) ImeAction.Done else ImeAction.Next
        ),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
            onDone = {
                softKeyboard?.hide()
                onDone()
            }
        ),
        shape = RoundedCornerShape(14.dp)
    )
}

/** First message from a DRF error body, e.g. {"phone_number":["..."]} or {"detail":"..."}. */
private fun firstServerError(response: Response<*>): String {
    val raw = response.errorBody()?.string()
    return try {
        val obj = JsonParser.parseString(raw).asJsonObject
        val value = obj.entrySet().firstOrNull()?.value
        when {
            value == null -> t(R.string.try_again)
            value.isJsonArray -> value.asJsonArray.firstOrNull()?.asString ?: t(R.string.try_again)
            else -> value.asString
        }
    } catch (e: Exception) {
        t(R.string.try_again)
    }
}
