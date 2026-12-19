package com.example.commonground.data.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.commonground.BuildConfig
import com.example.commonground.data.remote.model.AccessResponse
import com.example.commonground.data.remote.model.CurrentUser
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Who is signed in, and the tokens that prove it.
 *
 * - The access token (10 minutes on the server) is kept in memory only.
 * - The refresh token is an httpOnly cookie (`cg_refresh`) kept by [CookieManager], sealed on the phone.
 * - The username and user id come from the server (`/auth/me/`), never from what was typed,
 *   so "is this my message?" checks match the server exactly.
 *
 * When the access token runs out, [refreshBlocking] gets a new one. If the server refuses the
 * refresh token, [expire] signs the phone out and [expiredCount] tells the UI to show sign-in.
 */
object SessionManager {

    private const val TAG = "SessionManager"
    private const val PREFS = "cg_session"
    private const val KEY_IDENTITY = "identity"
    private const val KEY_LAST_USER = "last_user_id"
    private const val REFRESH_COOKIE = "cg_refresh"
    private const val CSRF_COOKIE = "csrftoken"

    private val box = SecureBox("cg_session_v1")
    private val gson = Gson()
    private var prefs: SharedPreferences? = null

    @Volatile
    var accessToken: String? = null
        private set

    @Volatile
    var currentUsername: String = ""
        private set

    @Volatile
    var currentUserId: Int = 0
        private set

    private val _expiredCount = MutableStateFlow(0)

    /** Goes up by one each time the server ends the session (the refresh token was refused). */
    val expiredCount: StateFlow<Int> = _expiredCount.asStateFlow()

    enum class RestoreResult { RESTORED, OFFLINE, SIGNED_OUT }

    private data class Identity(val id: Int = 0, val username: String = "")

    private val origin: String = BuildConfig.API_BASE_URL.trimEnd('/')
    private val refreshUrl = (BuildConfig.API_BASE_URL + "api/v1/auth/token/refresh/").toHttpUrl()
    private val csrfUrl = (BuildConfig.API_BASE_URL + "api/v1/auth/csrf/").toHttpUrl()

    /** A plain client for refreshing: cookies only, no auth header, no authenticator (no loops). */
    private val refreshClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(CookieManager)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /** Loads the saved cookies and identity. Call once from the activity, before any request. */
    @Synchronized
    fun init(context: Context) {
        CookieManager.init(context)
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        val identity = store.getString(KEY_IDENTITY, null)?.let { box.open(it) }?.let {
            try {
                gson.fromJson(it, Identity::class.java)
            } catch (e: Exception) {
                null
            }
        }
        if (identity != null && identity.id > 0 && identity.username.isNotBlank()) {
            currentUserId = identity.id
            currentUsername = identity.username
        }
    }

    /** True when this phone holds a refresh cookie, so the user can be signed back in without a password. */
    fun hasSavedSession(): Boolean =
        CookieManager.has(refreshUrl, REFRESH_COOKIE) && currentUsername.isNotBlank()

    fun isLoggedIn(): Boolean = !accessToken.isNullOrBlank()

    /**
     * Starts a session after a successful sign-in. Returns true when a different account was
     * signed in on this phone before, so the caller can clear that account's local data first.
     */
    @Synchronized
    fun saveSession(token: String, user: CurrentUser): Boolean {
        val previous = prefs?.getInt(KEY_LAST_USER, 0) ?: 0
        accessToken = token
        currentUsername = user.username
        currentUserId = user.id
        prefs?.edit()
            ?.putString(KEY_IDENTITY, box.seal(gson.toJson(Identity(user.id, user.username))))
            ?.putInt(KEY_LAST_USER, user.id)
            ?.apply()
        return previous != 0 && previous != user.id
    }

    /** A new access token from the server (refresh, password change, "sign out other devices"). */
    fun updateAccessToken(token: String) {
        if (token.isNotBlank()) accessToken = token
    }

    /** Forgets the session on this phone: token, cookies and identity. Local data is cleared separately. */
    @Synchronized
    fun clearSession() {
        accessToken = null
        currentUsername = ""
        currentUserId = 0
        CookieManager.clear()
        prefs?.edit()?.remove(KEY_IDENTITY)?.apply()
    }

    /** The server refused the refresh token: sign out on this phone and tell the UI. */
    fun expire() {
        val wasSignedIn = currentUsername.isNotBlank() || accessToken != null
        clearSession()
        if (wasSignedIn) _expiredCount.value = _expiredCount.value + 1
    }

    /**
     * At launch: turns the saved refresh cookie into a fresh access token.
     * OFFLINE means the server couldn't be reached; the app opens with what it has and retries later.
     */
    suspend fun restore(): RestoreResult = withContext(Dispatchers.IO) {
        if (!hasSavedSession()) return@withContext RestoreResult.SIGNED_OUT
        when (refreshNow()) {
            RefreshOutcome.OK -> RestoreResult.RESTORED
            RefreshOutcome.REFUSED -> {
                clearSession()
                RestoreResult.SIGNED_OUT
            }
            RefreshOutcome.UNREACHABLE -> RestoreResult.OFFLINE
        }
    }

    /**
     * Called by the HTTP client when a request comes back 401. Gets a new access token, unless
     * another thread already did ([failedToken] is the token the failed request used).
     * Returns the token to retry with, or null when the user must sign in again.
     */
    @Synchronized
    fun refreshBlocking(failedToken: String?): String? {
        val current = accessToken
        if (current != null && current != failedToken) return current
        return when (refreshNow()) {
            RefreshOutcome.OK -> accessToken
            RefreshOutcome.REFUSED -> {
                expire()
                null
            }
            RefreshOutcome.UNREACHABLE -> null
        }
    }

    private enum class RefreshOutcome { OK, REFUSED, UNREACHABLE }

    @Synchronized
    private fun refreshNow(): RefreshOutcome {
        if (!CookieManager.has(refreshUrl, REFRESH_COOKIE)) return RefreshOutcome.REFUSED
        return try {
            val csrf = csrfToken() ?: return RefreshOutcome.UNREACHABLE
            val request = Request.Builder()
                .url(refreshUrl)
                .header("X-CSRFToken", csrf)
                .header("Origin", origin)
                .header("Referer", "$origin/")
                .post(ByteArray(0).toRequestBody(null))
                .build()
            refreshClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val body = response.body?.string().orEmpty()
                        val token = try {
                            gson.fromJson(body, AccessResponse::class.java)?.access
                        } catch (e: Exception) {
                            null
                        }
                        if (token.isNullOrBlank()) {
                            RefreshOutcome.UNREACHABLE
                        } else {
                            accessToken = token
                            RefreshOutcome.OK
                        }
                    }
                    response.code == 401 -> RefreshOutcome.REFUSED
                    // 403 here is a CSRF failure, not a dead session: get a fresh CSRF cookie next time.
                    else -> RefreshOutcome.UNREACHABLE
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Refresh failed: server unreachable", e)
            RefreshOutcome.UNREACHABLE
        }
    }

    /** The CSRF cookie's value, asking the server for one first when the jar has none. */
    private fun csrfToken(): String? {
        CookieManager.valueFor(refreshUrl, CSRF_COOKIE)?.let { return it }
        val request = Request.Builder().url(csrfUrl).get().build()
        refreshClient.newCall(request).execute().use { /* the jar keeps the cookie */ }
        return CookieManager.valueFor(refreshUrl, CSRF_COOKIE)
    }
}
