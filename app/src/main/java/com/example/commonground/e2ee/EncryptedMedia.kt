package com.example.commonground.e2ee

import com.example.commonground.R
import com.example.commonground.i18n.Strings.t


import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.MessageItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import retrofit2.Response
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest

private const val MEDIA_TAG = "EncryptedMedia"
private const val MAX_PHOTO_SIDE = 1280
private const val PHOTO_QUALITY = 85

/** Downloads the raw bytes behind a media link. Null on any failure. */
suspend fun downloadBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
    try {
        ApiClient.httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.isSuccessful) response.body?.bytes() else null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(MEDIA_TAG, "Could not download $url", e)
        null
    }
}

/** A decrypted photo, or null while it loads or if it can't be opened. */
@Composable
fun rememberEncryptedImage(url: String?, keyB64: String): ImageBitmap? {
    val image by produceState<ImageBitmap?>(initialValue = null, url, keyB64) {
        value = if (url == null) null else withContext(Dispatchers.IO) {
            downloadBytes(url)?.let { blob ->
                try {
                    val plain = E2ee.decryptBlob(blob, keyB64)
                    BitmapFactory.decodeByteArray(plain, 0, plain.size)?.asImageBitmap()
                } catch (e: Exception) {
                    Log.w(MEDIA_TAG, "Could not open photo", e)
                    null
                }
            }
        }
    }
    return image
}

/**
 * Decrypts a voice note into the app's cache and returns its path, so the player can read it.
 * Null while it loads or if it can't be opened.
 */
@Composable
fun rememberDecryptedFile(context: Context, url: String?, keyB64: String, extension: String): String? {
    val path by produceState<String?>(initialValue = null, url, keyB64) {
        value = if (url == null) null else withContext(Dispatchers.IO) {
            val target = cacheTarget(context, url, extension)
            if (target.exists() && target.length() > 0) return@withContext target.absolutePath
            val blob = downloadBytes(url) ?: return@withContext null
            try {
                target.parentFile?.mkdirs()
                target.writeBytes(E2ee.decryptBlob(blob, keyB64))
                target.absolutePath
            } catch (e: Exception) {
                Log.w(MEDIA_TAG, "Could not open file", e)
                null
            }
        }
    }
    return path
}

private fun cacheTarget(context: Context, url: String, extension: String): File {
    val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
    val name = digest.joinToString("") { "%02x".format(it) }.take(32)
    return File(File(context.cacheDir, "chat-media"), "$name.$extension")
}

/** A file in a chat. Tapping it decrypts the file and opens it with an app that can read it. */
@Composable
fun EncryptedFileBubble(name: String, url: String?, keyB64: String, mime: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Column {
        TextButton(
            enabled = url != null && !busy,
            onClick = {
                if (url == null) return@TextButton
                scope.launch {
                    busy = true
                    val opened = openEncryptedFile(context, url, keyB64, name, mime)
                    busy = false
                    if (!opened) Log.w(MEDIA_TAG, "Could not open $name")
                }
            }
        ) {
            Text("📎 ${name.ifBlank { t(R.string.file) }}${if (busy) " …" else ""}")
        }
    }
}

private suspend fun openEncryptedFile(context: Context, url: String, keyB64: String, name: String, mime: String): Boolean {
    return withContext(Dispatchers.IO) {
        try {
            val blob = downloadBytes(url) ?: return@withContext false
            val plain = E2ee.decryptBlob(blob, keyB64)
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }
            val file = File(dir, safeName)
            file.writeBytes(plain)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                .setDataAndType(uri, mime.ifBlank { "application/octet-stream" })
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(android.content.Intent.createChooser(intent, name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(MEDIA_TAG, "Could not open $name", e)
            false
        }
    }
}

/**
 * Prepares a photo to send: turns it upright (using its camera orientation) and makes it at most
 * [MAX_PHOTO_SIDE] pixels on its longest side, as JPEG. Encrypted photos skip the server's resizing.
 */
fun preparePhotoForChat(bytes: ByteArray): ByteArray {
    val orientation = try {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (e: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= MAX_PHOTO_SIDE && bounds.outHeight / (sample * 2) >= MAX_PHOTO_SIDE) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return bytes

    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
    }
    val longest = maxOf(decoded.width, decoded.height)
    if (longest > MAX_PHOTO_SIDE) {
        val scale = MAX_PHOTO_SIDE.toFloat() / longest
        matrix.postScale(scale, scale)
    }
    val oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    val out = java.io.ByteArrayOutputStream()
    oriented.compress(Bitmap.CompressFormat.JPEG, PHOTO_QUALITY, out)
    return out.toByteArray()
}

/** Uploads an encrypted photo, voice note or file. The server gets the ciphertext and the sealed details. */
suspend fun uploadEncryptedMedia(
    conversationId: Int,
    kind: String,
    sealedDetails: String,
    keyEpoch: Int,
    blob: ByteArray,
    /** Called with 0..1 as the file goes up, for a progress bar. */
    onProgress: ((Float) -> Unit)? = null
): Response<MessageItem> {
    val text = "text/plain".toMediaType()
    val raw = blob.toRequestBody("application/octet-stream".toMediaType())
    val file = MultipartBody.Part.createFormData(
        name = "file",
        filename = "blob.bin",
        body = if (onProgress != null) ProgressRequestBody(raw, onProgress) else raw
    )
    return ApiClient.service.uploadEncryptedChatMedia(
        conversationId = conversationId,
        kind = kind.toRequestBody(text),
        encrypted = "true".toRequestBody(text),
        keyEpoch = keyEpoch.toString().toRequestBody(text),
        ciphertext = sealedDetails.toRequestBody(text),
        file = file
    )
}

/** An encrypted photo. Shows a placeholder while it downloads and decrypts. */
@Composable
fun EncryptedPhotoBubble(url: String?, keyB64: String) {
    val image = rememberEncryptedImage(url, keyB64)
    if (image != null) {
        androidx.compose.foundation.Image(
            bitmap = image,
            contentDescription = t(R.string.photo),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = androidx.compose.ui.Modifier
                .widthIn(max = 240.dp)
                .heightIn(max = 320.dp)
        )
    } else {
        androidx.compose.foundation.layout.Box(
            modifier = androidx.compose.ui.Modifier.size(200.dp),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            androidx.compose.material3.CircularProgressIndicator()
        }
    }
}

/** An encrypted voice note. It is decrypted to the cache once, then plays like any other voice note. */
@Composable
fun EncryptedVoiceBubble(url: String?, keyB64: String, durationMs: Int?) {
    val context = LocalContext.current
    val path = rememberDecryptedFile(context, url, keyB64, "m4a")
    if (path == null) {
        Text(t(R.string.loading_voice))
    } else {
        com.example.commonground.VoiceBubble(url = path, durationMs = durationMs)
    }
}

/** Wraps a request body and reports how much of it has been written, as a fraction. */
internal class ProgressRequestBody(
    private val delegate: RequestBody,
    private val onProgress: (Float) -> Unit
) : RequestBody() {
    override fun contentType() = delegate.contentType()

    override fun contentLength(): Long = delegate.contentLength()

    override fun writeTo(sink: BufferedSink) {
        val total = contentLength().coerceAtLeast(1L)
        var written = 0L
        val counting = object : ForwardingSink(sink) {
            override fun write(source: Buffer, byteCount: Long) {
                super.write(source, byteCount)
                written += byteCount
                onProgress((written.toFloat() / total).coerceIn(0f, 1f))
            }
        }.buffer()
        delegate.writeTo(counting)
        counting.flush()
    }
}
