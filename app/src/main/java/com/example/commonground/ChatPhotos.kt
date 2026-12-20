package com.example.commonground

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.commonground.e2ee.rememberEncryptedImage

/**
 * A photo shown full screen. Tap anywhere to close. The full picture is loaded here, so a chat
 * only ever shows the smaller preview [PhotoBubble] got from the server.
 * Encrypted photos are decrypted with [keyB64]; plain ones come straight from [url].
 */
@Composable
fun FullPhotoDialog(url: String?, keyB64: String?, onDismiss: () -> Unit) {
    val image = if (keyB64 != null) rememberEncryptedImage(url, keyB64) else rememberRemoteImage(url)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(color = Color.White)
            }
        }
    }
}
