package com.example.commonground

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.auth.SessionManager
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Posting a status in the background. The composer writes the media to a private file and hands
 * the post to [StoryUploadWorker], so it finishes even if the user closes the composer or the
 * app. Network failures and server errors are retried; a refused post is dropped.
 */
object StoryUpload {
    private const val TAG = "StoryUpload"
    private const val MAX_ATTEMPTS = 6

    data class Post(
        val mediaType: String,
        val text: String,
        val background: String,
        val audience: String,
        val audienceUserIds: String?,
        val font: String,
        val durationMs: Int?,
        val title: String,
        val fileBytes: ByteArray?,
        val fileName: String,
        val mime: String
    )

    fun enqueue(context: Context, post: Post) {
        val id = UUID.randomUUID().toString()
        val data = Data.Builder()
            .putString(KEY_MEDIA_TYPE, post.mediaType)
            .putString(KEY_TEXT, post.text)
            .putString(KEY_BACKGROUND, post.background)
            .putString(KEY_AUDIENCE, post.audience)
            .putString(KEY_FONT, post.font)
            .putString(KEY_TITLE, post.title)
            .putString(KEY_FILE_NAME, post.fileName)
            .putString(KEY_MIME, post.mime)
        post.audienceUserIds?.let { data.putString(KEY_AUDIENCE_IDS, it) }
        post.durationMs?.let { data.putInt(KEY_DURATION, it) }
        post.fileBytes?.let { bytes ->
            val file = File(pendingDir(context), "story_$id")
            file.writeBytes(bytes)
            data.putString(KEY_FILE_PATH, file.absolutePath)
        }
        val request = OneTimeWorkRequestBuilder<StoryUploadWorker>()
            .setInputData(data.build())
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    internal fun pendingDir(context: Context): File =
        File(context.filesDir, "pending_stories").apply { mkdirs() }

    internal const val KEY_MEDIA_TYPE = "media_type"
    internal const val KEY_TEXT = "text"
    internal const val KEY_BACKGROUND = "background"
    internal const val KEY_AUDIENCE = "audience"
    internal const val KEY_AUDIENCE_IDS = "audience_ids"
    internal const val KEY_FONT = "font"
    internal const val KEY_DURATION = "duration"
    internal const val KEY_TITLE = "title"
    internal const val KEY_FILE_PATH = "file_path"
    internal const val KEY_FILE_NAME = "file_name"
    internal const val KEY_MIME = "mime"

    /** Runs one post. Returned as a WorkManager result. */
    internal suspend fun send(context: Context, input: Data, attempt: Int): ListenableWorker.Result {
        val file = input.getString(KEY_FILE_PATH)?.let { File(it) }
        val plain = "text/plain".toMediaType()
        return try {
            val part = file?.takeIf { it.exists() }?.let { f ->
                MultipartBody.Part.createFormData(
                    name = "file",
                    filename = input.getString(KEY_FILE_NAME) ?: "story",
                    body = f.asRequestBody(input.getString(KEY_MIME)?.toMediaType())
                )
            }
            val audience = input.getString(KEY_AUDIENCE) ?: "followers"
            val response = ApiClient.service.createStory(
                mediaType = (input.getString(KEY_MEDIA_TYPE) ?: "text").toRequestBody(plain),
                text = (input.getString(KEY_TEXT) ?: "").toRequestBody(plain),
                background = (input.getString(KEY_BACKGROUND) ?: "violet").toRequestBody(plain),
                audience = audience.toRequestBody(plain),
                audienceUserIds = input.getString(KEY_AUDIENCE_IDS)?.toRequestBody(plain),
                font = (input.getString(KEY_FONT) ?: "sans").toRequestBody(plain),
                durationMs = input.getInt(KEY_DURATION, 0).takeIf { it > 0 }?.toString()?.toRequestBody(plain),
                title = (input.getString(KEY_TITLE) ?: "").toRequestBody(plain),
                file = part
            )
            when {
                response.isSuccessful -> {
                    file?.delete()
                    ListenableWorker.Result.success()
                }
                // Server trouble or rate limiting: try again later, a few times.
                response.code() == 429 || response.code() >= 500 ->
                    if (attempt < MAX_ATTEMPTS) ListenableWorker.Result.retry() else dropped(file, "gave up after $attempt tries")
                // The server refused the post itself (bad audience, too large, not allowed): do not retry.
                else -> dropped(file, "refused with HTTP ${response.code()}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // No network or a dropped connection: WorkManager retries when the network is back.
            if (attempt < MAX_ATTEMPTS) ListenableWorker.Result.retry() else dropped(file, "network: ${e.message}")
        } catch (e: Exception) {
            dropped(file, e.message ?: "unexpected error")
        }
    }

    private fun dropped(file: File?, why: String): ListenableWorker.Result {
        Log.w(TAG, "Story not posted: $why")
        file?.delete()
        return ListenableWorker.Result.failure()
    }
}

/** The background worker behind [StoryUpload]. */
class StoryUploadWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): ListenableWorker.Result {
        // A fresh process starts without the session: load it before the first request.
        SessionManager.init(applicationContext)
        return StoryUpload.send(applicationContext, inputData, runAttemptCount + 1)
    }
}
