package com.example.commonground

import com.example.commonground.data.remote.model.MessageItem
import com.example.commonground.e2ee.E2ee
import com.example.commonground.e2ee.SealedPayload
import com.example.commonground.e2ee.downloadBytes
import com.example.commonground.e2ee.uploadEncryptedMedia
import kotlinx.coroutines.CancellationException
import android.util.Log

/**
 * Forwards a photo, voice note or file to another chat.
 *
 * The media is downloaded, decrypted on this phone if it was encrypted, then sent to the target
 * chat under a new key and a new message id. The server never sees a plain copy, and the
 * forwarded message carries no reply quote from the original.
 */
object MediaForward {
    private const val TAG = "MediaForward"

    /** Media kinds that can be forwarded. Text and structured messages are forwarded elsewhere. */
    fun canForward(message: MessageItem): Boolean {
        if (message.isDeleted) return false
        return forwardKind(message) != null
    }

    /** "photo", "voice" or "file" for a media message, or null. */
    private fun forwardKind(message: MessageItem): String? {
        val kind = message.decrypted?.type ?: message.kind
        return kind.takeIf { it == "photo" || it == "voice" || it == "file" }
    }

    /** Returns true when the media was sent to [targetId]. */
    suspend fun forward(message: MessageItem, targetId: Int): Boolean {
        return try {
            val kind = forwardKind(message) ?: return false
            val url = absoluteMediaUrl(message.mediaUrl) ?: return false
            val blob = downloadBytes(url) ?: return false

            val plain = if (message.encrypted) {
                val sealed = message.decrypted ?: return false
                if (sealed.key.isBlank()) return false
                E2ee.decryptBlob(blob, sealed.key)
            } else {
                blob
            }

            val epoch = E2ee.readyEpoch(targetId) ?: E2ee.prepareChat(targetId) ?: return false
            val (newBlob, newKey) = E2ee.encryptBlob(plain)

            // A new message: keep the type, name and length, drop the original's id and reply quote.
            val original = message.decrypted
            val payload = SealedPayload(
                type = kind,
                mime = original?.mime?.ifBlank { null } ?: defaultMime(kind),
                name = original?.name?.ifBlank { null } ?: message.fileName.orEmpty(),
                durationMs = original?.durationMs ?: message.durationMs,
                key = newKey,
                mid = ""
            )
            val sealed = E2ee.sealPayload(targetId, epoch, payload)
            val response = uploadEncryptedMedia(targetId, kind, sealed, epoch, newBlob)
            response.isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not forward media", e)
            false
        }
    }

    private fun defaultMime(kind: String): String = when (kind) {
        "photo" -> "image/jpeg"
        "voice" -> "audio/mp4"
        else -> "application/octet-stream"
    }
}
