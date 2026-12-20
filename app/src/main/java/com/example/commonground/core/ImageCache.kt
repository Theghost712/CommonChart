package com.example.commonground.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import java.security.MessageDigest
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Photos and profile pictures downloaded from the server, kept on disk (and the last few in memory)
 * so scrolling a chat doesn't download the same picture again. Pictures are decoded at most
 * [MAX_SIDE] pixels on their longest side, which avoids running out of memory on large photos.
 *
 * Only pictures the server can already see are cached here (encrypted chat photos are cached
 * separately, after decryption, and trimmed daily). The folder is emptied on sign-out.
 */
object ImageCache {

    private const val MAX_SIDE = 1440
    private const val MAX_DISK_BYTES = 80L * 1024 * 1024
    private const val TRIM_TO_BYTES = 60L * 1024 * 1024

    @Volatile
    private var dir: File? = null
    private val memory = LruCache<String, Bitmap>(32)

    /** Sets the cache folder and trims it. Call once at launch, off the main thread is fine. */
    fun init(context: Context) {
        if (dir != null) return
        dir = File(context.applicationContext.cacheDir, "images")
        Thread { trim() }.start()
    }

    /** Signed media links carry a short-lived "t" token; the cache key leaves it out. */
    private fun keyFor(url: String): String {
        val stable = url.toHttpUrlOrNull()?.newBuilder()?.removeAllQueryParameters("t")?.build()?.toString() ?: url
        val digest = MessageDigest.getInstance("SHA-256").digest(stable.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** The cached picture for [url], from memory or disk, or null. */
    fun get(url: String): Bitmap? {
        val key = keyFor(url)
        memory.get(key)?.let { return it }
        val file = dir?.let { File(it, key) } ?: return null
        if (!file.exists()) return null
        val bitmap = decode(file) ?: return null
        file.setLastModified(System.currentTimeMillis())
        memory.put(key, bitmap)
        return bitmap
    }

    /** Stores downloaded [bytes] for [url] and returns the decoded picture. */
    fun put(url: String, bytes: ByteArray): Bitmap? {
        val key = keyFor(url)
        val folder = dir
        val bitmap = if (folder != null) {
            folder.mkdirs()
            val target = File(folder, key)
            val temp = File(folder, "$key.tmp")
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
            decode(target)
        } else {
            decodeBytes(bytes)
        }
        if (bitmap != null) memory.put(key, bitmap)
        return bitmap
    }

    private fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= MAX_SIDE || height / (sample * 2) >= MAX_SIDE) sample *= 2
        return sample
    }

    private fun decode(file: File): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
            )
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun decodeBytes(bytes: ByteArray): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
        )
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    /** Keeps the folder under [MAX_DISK_BYTES], removing the least recently used pictures first. */
    private fun trim() {
        val files = dir?.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_DISK_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= TRIM_TO_BYTES) break
            total -= file.length()
            file.delete()
        }
    }
}
