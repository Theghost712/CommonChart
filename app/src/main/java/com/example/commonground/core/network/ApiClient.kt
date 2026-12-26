
package com.example.commonground.core.network

import com.example.commonground.BuildConfig
import com.example.commonground.data.auth.CookieManager
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.ApiService
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private val BASE_URL: String = BuildConfig.BASE_URL.let { if (it.endsWith("/")) it else "$it/" }

    /** WebSocket root, e.g. wss://api.example.com/ws/ (derived from BASE_URL). */
    val WS_BASE_URL: String = BASE_URL
        .replaceFirst(Regex("^https://", RegexOption.IGNORE_CASE), "wss://")
        .replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "ws://")
        .trimEnd('/') + "/ws/"

    /**
     * Origin sent with WebSocket requests. The backend's Origin check rejects connections
     * without one (403), and OkHttp does not send one by default. Using the backend's own
     * origin satisfies that check; the connection is still authorised by the one-use ticket.
     */
    val ORIGIN: String = BASE_URL.trimEnd('/')

    /** Turns a server path such as /api/v1/chat-media/3/?t=… into a full URL. */
    fun absoluteUrl(path: String): String =
        if (path.startsWith("http")) path else ORIGIN + path

    private val cookieManager = CookieManager()

    /** Shared HTTP client (auth header + cookies). Also used to open WebSockets. */
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieManager)
        .addInterceptor { chain ->
            val original = chain.request()
            val token = SessionManager.accessToken

            val request = original.newBuilder().apply {
                if (!token.isNullOrBlank()) {
                    header("Authorization", "Bearer $token")
                }
            }.build()

            chain.proceed(request)
        }
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    val service: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(httpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}
