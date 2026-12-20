package com.example.commonground

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.commonground.core.ImageCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Link previews, fetched on this phone.
 *
 * The page is requested with a plain HTTP client: no session cookie, no account header. Private
 * and local addresses are refused, so a link cannot make the phone probe the user's own network.
 * Only the first link of a message is previewed.
 */

data class LinkPreviewData(
    val url: String,
    val siteName: String?,
    val title: String?,
    val description: String?,
    val imageUrl: String?
)

private const val PREVIEW_TAG = "LinkPreview"
private const val MAX_PAGE_BYTES = 256 * 1024
private val urlInText = Regex("https?://[^\\s<>\"']+")
private val metaTag = Regex("<meta\\s[^>]*>", RegexOption.IGNORE_CASE)
private val metaKey = Regex("(?:property|name)\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
private val metaContent = Regex("content\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
private val pageTitle = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

private val previewClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(8, TimeUnit.SECONDS)
    .callTimeout(12, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

/** The first web link in [text], or null. */
fun firstLinkIn(text: String): String? = urlInText.find(text)?.value?.trimEnd('.', ',', ')', '!', '?')

/** True for hosts on this phone's own network or on the device itself. */
internal fun isPrivateHost(host: String): Boolean {
    val lower = host.lowercase()
    if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".internal")) return true
    return try {
        InetAddress.getAllByName(host).any { addr ->
            addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress || (addr.address.size == 16 && (addr.address[0].toInt() and 0xFE) == 0xFC)
        }
    } catch (e: Exception) {
        true // Unresolvable: no preview.
    }
}

private fun decodeEntities(s: String): String = s
    .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
    .replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">")
    .replace(Regex("\\s+"), " ").trim()

/** Pulls the Open Graph (or plain HTML) fields out of a page. Pure, so it is unit-tested. */
internal fun parsePreview(url: String, html: String): LinkPreviewData {
    val meta = mutableMapOf<String, String>()
    for (tag in metaTag.findAll(html)) {
        val key = metaKey.find(tag.value)?.groupValues?.get(1)?.lowercase() ?: continue
        val content = metaContent.find(tag.value)?.groupValues?.get(1) ?: continue
        meta.putIfAbsent(key, decodeEntities(content))
    }
    val title = meta["og:title"]?.takeIf { it.isNotBlank() }
        ?: meta["twitter:title"]?.takeIf { it.isNotBlank() }
        ?: pageTitle.find(html)?.groupValues?.get(1)?.let { decodeEntities(it) }?.takeIf { it.isNotBlank() }
    val description = (meta["og:description"] ?: meta["description"] ?: meta["twitter:description"])
        ?.takeIf { it.isNotBlank() }
    val image = (meta["og:image"] ?: meta["twitter:image"])?.takeIf { it.isNotBlank() }?.let { resolveAgainst(url, it) }
    val site = meta["og:site_name"]?.takeIf { it.isNotBlank() } ?: runCatching { URI(url).host?.removePrefix("www.") }.getOrNull()
    return LinkPreviewData(url, site, title, description, image)
}

private fun resolveAgainst(base: String, ref: String): String? = try {
    URI(base).resolve(ref).toString().takeIf { it.startsWith("https://") || it.startsWith("http://") }
} catch (e: Exception) {
    null
}

/** Fetches a preview for [url]. Null when the link is not a public web page or cannot be read. */
internal suspend fun fetchLinkPreview(url: String): LinkPreviewData? = withContext(Dispatchers.IO) {
    try {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase()
        val host = uri.host ?: return@withContext null
        if (scheme != "https" && scheme != "http") return@withContext null
        if (isPrivateHost(host)) return@withContext null

        val request = Request.Builder().url(url).header("User-Agent", "CommonGround-LinkPreview").build()
        previewClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val type = response.header("Content-Type").orEmpty()
            if (!type.contains("text/html", ignoreCase = true)) return@use null
            val bytes = response.body?.byteStream()?.use { readCapped(it, MAX_PAGE_BYTES) } ?: return@use null
            parsePreview(response.request.url.toString(), String(bytes, Charsets.UTF_8))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(PREVIEW_TAG, "No preview for a link", e)
        null
    }
}

/** Reads at most [limit] bytes, so a huge page cannot fill memory. */
private fun readCapped(input: java.io.InputStream, limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < limit) {
        val n = input.read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

/** Downloads the preview picture (cached like chat photos). Null on any failure. */
private suspend fun fetchPreviewImage(url: String) = withContext(Dispatchers.IO) {
    try {
        ImageCache.get(url)?.asImageBitmap() ?: previewClient.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) null else r.body?.bytes()?.let { ImageCache.put(url, it) }?.asImageBitmap()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

// Previews already fetched this session, so scrolling a chat does not refetch them.
private val previewMemo = object : LinkedHashMap<String, LinkPreviewData?>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LinkPreviewData?>?): Boolean = size > 128
}

/** A card under a text message that contains a web link. Tapping it opens the link. */
@Composable
fun LinkPreviewCard(url: String, contentColor: Color) {
    val context = LocalContext.current
    val preview by produceState<LinkPreviewData?>(initialValue = previewMemo[url], key1 = url) {
        if (!previewMemo.containsKey(url)) {
            value = fetchLinkPreview(url)
            previewMemo[url] = value
        }
    }
    val data = preview ?: return
    if (data.title == null && data.description == null) return

    val image by produceState<ImageBitmap?>(initialValue = null, key1 = data.imageUrl) {
        value = data.imageUrl?.let { fetchPreviewImage(it) }
    }

    Column(
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .clickable {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(data.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
    ) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp)
            )
        }
        Column(modifier = Modifier.padding(8.dp)) {
            data.siteName?.let { Text(text = it, fontSize = 11.sp, color = contentColor.copy(alpha = 0.7f), maxLines = 1) }
            data.title?.let {
                Text(text = it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = contentColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            data.description?.let {
                Text(text = it, fontSize = 12.sp, color = contentColor.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
