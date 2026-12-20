package com.example.commonground.core.network

import com.example.commonground.BuildConfig
import com.example.commonground.data.auth.CookieManager
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.AccountApi
import com.example.commonground.data.remote.ApiService
import com.example.commonground.data.remote.PagingApi
import okhttp3.Authenticator
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    /**
     * The backend's address, from `cg.apiBaseUrl` in gradle.properties (always ending in "/").
     * Debug builds may use http on the local network; release builds need https.
     */
    private val BASE_URL: String = BuildConfig.API_BASE_URL

    /** WebSocket root: http becomes ws and https becomes wss, e.g. ws://192.168.100.26:8000/ws/. */
    val WS_BASE_URL: String = when {
        BASE_URL.startsWith("https://") -> "wss://" + BASE_URL.removePrefix("https://")
        BASE_URL.startsWith("http://") -> "ws://" + BASE_URL.removePrefix("http://")
        else -> BASE_URL
    } + "ws/"

    /**
     * Origin sent with WebSocket and form-changing requests. The backend's Origin check rejects
     * WebSockets without one (403), and Django's CSRF check over https needs it to match the site.
     */
    val ORIGIN: String = BASE_URL.trimEnd('/')

    /** Turns a server path such as /api/v1/chat-media/3/?t=… into a full URL. */
    fun absoluteUrl(path: String): String =
        if (path.startsWith("http")) path else ORIGIN + path

    private val UNSAFE_METHODS = setOf("POST", "PUT", "PATCH", "DELETE")

    /**
     * Shared HTTP client: the access token, the cookie jar, the CSRF header Django wants on
     * changing requests, and a refresh when the access token has run out. Also opens WebSockets.
     */
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(CookieManager)
        .addInterceptor { chain ->
            val original = chain.request()
            val token = SessionManager.accessToken
            val request = original.newBuilder().apply {
                if (!token.isNullOrBlank() && original.header("Authorization") == null) {
                    header("Authorization", "Bearer $token")
                }
                if (original.method in UNSAFE_METHODS) {
                    if (original.header("Origin") == null) header("Origin", ORIGIN)
                    if (original.header("X-CSRFToken") == null) {
                        CookieManager.valueFor(original.url, "csrftoken")?.let { header("X-CSRFToken", it) }
                    }
                }
            }.build()
            chain.proceed(request)
        }
        .authenticator(object : Authenticator {
            override fun authenticate(route: Route?, response: Response): Request? {
                val request = response.request
                val path = request.url.encodedPath
                return when {
                    // Only retry once, and never for the sign-in calls themselves or for sockets.
                    response.priorResponse != null -> null
                    path.startsWith("/api/v1/auth/token") || path.startsWith("/api/v1/auth/logout") -> null
                    path.startsWith("/ws/") -> null
                    SessionManager.currentUsername.isBlank() -> null
                    else -> {
                        val used = request.header("Authorization")?.removePrefix("Bearer ")
                        SessionManager.refreshBlocking(used)?.let { fresh ->
                            request.newBuilder().header("Authorization", "Bearer $fresh").build()
                        }
                    }
                }
            }
        })
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(httpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val service: ApiService by lazy { retrofit.create(ApiService::class.java) }

    /** Account and security endpoints (session, two-step sign-in, blocks, account deletion). */
    val account: AccountApi by lazy { retrofit.create(AccountApi::class.java) }

    /** Next-page links of paged lists. */
    val paging: PagingApi by lazy { retrofit.create(PagingApi::class.java) }
}
