package com.example.commonground.data.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * The app's cookie jar. It holds the server's sign-in cookies: the refresh token (`cg_refresh`)
 * and the CSRF token (`csrftoken`).
 *
 * Cookies that the server marks as long-lived are kept on the phone, sealed with a Keystore key,
 * so the user stays signed in when Android closes the app. Session cookies stay in memory only.
 * Everything is wiped by [clear] on sign-out.
 */
object CookieManager : CookieJar {

    private const val TAG = "CookieManager"
    private const val PREFS = "cg_cookies"
    private const val KEY = "jar"

    private val box = SecureBox("cg_cookies_v1")
    private val gson = Gson()
    private val cookies = mutableListOf<Cookie>()
    private var prefs: SharedPreferences? = null

    private data class Stored(
        val name: String = "",
        val value: String = "",
        val expiresAt: Long = 0L,
        val domain: String = "",
        val path: String = "/",
        val secure: Boolean = false,
        val httpOnly: Boolean = false,
        val hostOnly: Boolean = true
    )

    /** Loads the saved cookies. Call once, before the first request. */
    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        val sealed = store.getString(KEY, null) ?: return
        val json = box.open(sealed)
        if (json == null) {
            // Saved on another phone or with a lost key: start signed out.
            store.edit().remove(KEY).apply()
            return
        }
        try {
            val type = object : TypeToken<List<Stored>>() {}.type
            val saved: List<Stored> = gson.fromJson(json, type) ?: emptyList()
            val now = System.currentTimeMillis()
            saved.filter { it.expiresAt > now && it.name.isNotBlank() && it.domain.isNotBlank() }
                .mapNotNullTo(cookies) { it.toCookie() }
        } catch (e: Exception) {
            Log.w(TAG, "Saved cookies could not be read", e)
            store.edit().remove(KEY).apply()
        }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val now = System.currentTimeMillis()
        for (cookie in cookies) {
            this.cookies.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            // An expired cookie is the server deleting it (for example the refresh cookie at sign-out).
            if (cookie.expiresAt > now) this.cookies.add(cookie)
        }
        persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        if (cookies.removeAll { it.expiresAt <= now }) persist()
        return cookies.filter { it.matches(url) }
    }

    /** The value of cookie [name] that would be sent to [url], or null. */
    @Synchronized
    fun valueFor(url: HttpUrl, name: String): String? {
        val now = System.currentTimeMillis()
        return cookies.firstOrNull { it.name == name && it.expiresAt > now && it.matches(url) }?.value
    }

    /** True when a cookie called [name] is held for [url] and hasn't expired. */
    fun has(url: HttpUrl, name: String): Boolean = valueFor(url, name) != null

    /** Forgets every cookie, in memory and on the phone. */
    @Synchronized
    fun clear() {
        cookies.clear()
        prefs?.edit()?.remove(KEY)?.apply()
    }

    private fun persist() {
        val store = prefs ?: return
        val keep = cookies.filter { it.persistent }.map {
            Stored(it.name, it.value, it.expiresAt, it.domain, it.path, it.secure, it.httpOnly, it.hostOnly)
        }
        if (keep.isEmpty()) {
            store.edit().remove(KEY).apply()
        } else {
            store.edit().putString(KEY, box.seal(gson.toJson(keep))).apply()
        }
    }

    private fun Stored.toCookie(): Cookie? = try {
        Cookie.Builder()
            .name(name)
            .value(value)
            .expiresAt(expiresAt)
            .path(path)
            .apply {
                if (hostOnly) hostOnlyDomain(domain) else domain(domain)
                if (secure) secure()
                if (httpOnly) httpOnly()
            }
            .build()
    } catch (e: IllegalArgumentException) {
        null
    }
}
