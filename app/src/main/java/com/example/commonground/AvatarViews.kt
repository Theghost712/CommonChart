package com.example.commonground

import android.content.Context
import android.util.Log
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.AvatarResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Response

private val AvatarTint = Color(0xFF6554D9)
private const val AVATAR_TAG = "Avatar"

/** The signed-in user's photo path (or link). Every screen that shows "me" reads it from here. */
object MyProfilePhoto {
    private val current = MutableStateFlow<String?>(null)
    val url: StateFlow<String?> = current.asStateFlow()

    fun set(path: String?) {
        current.value = path?.takeIf { it.isNotBlank() }
    }

    suspend fun refresh() {
        try {
            val response = ApiClient.service.getProfile()
            if (response.isSuccessful) set(response.body()?.avatarUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(AVATAR_TAG, "Could not refresh profile photo", e)
            // Keep whatever photo was shown before.
        }
    }
}

/** Decoded photos kept in memory, so a list does not download the same face again on every scroll. */
private val avatarCache = LruCache<String, ImageBitmap>(64)

/** Loads a photo from a path such as /api/v1/accounts/avatar/bob/?v=… or a full link. Null while loading. */
@Composable
fun rememberAvatarImage(path: String?): ImageBitmap? {
    val full = absoluteMediaUrl(path)
    val image by produceState<ImageBitmap?>(initialValue = full?.let { avatarCache.get(it) }, full) {
        if (full == null) {
            value = null
            return@produceState
        }
        val cached = avatarCache.get(full)
        if (cached != null) {
            value = cached
            return@produceState
        }
        val loaded = withContext(Dispatchers.IO) { downloadImage(full) }
        if (loaded != null) avatarCache.put(full, loaded)
        value = loaded
    }
    return image
}

/**
 * A round profile picture, like WhatsApp. Shows the photo when there is one,
 * otherwise the initials on a light circle.
 */
@Composable
fun UserAvatar(initials: String, photoPath: String?, size: Dp, modifier: Modifier = Modifier) {
    val image = rememberAvatarImage(photoPath)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(AvatarTint.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = initials.ifBlank { "?" },
                color = AvatarTint,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value / 2.4f).sp
            )
        }
    }
}

/** Sends a picked picture to the server, which resizes and checks it. Null if the file can't be read. */
suspend fun uploadProfilePhoto(context: Context, uri: Uri): Response<AvatarResponse>? {
    val bytes = withContext(Dispatchers.IO) { readUriBytes(context, uri) } ?: return null
    val mime = context.contentResolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
    val file = MultipartBody.Part.createFormData(
        name = "file",
        filename = "photo",
        body = bytes.toRequestBody(mime.toMediaType())
    )
    return ApiClient.service.uploadAvatar(file)
}
