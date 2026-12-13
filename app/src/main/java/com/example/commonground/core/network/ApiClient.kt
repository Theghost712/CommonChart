
package com.example.commonground.core.network

import com.example.commonground.data.auth.CookieManager
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.ApiService
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private const val BASE_URL = "http://192.168.100.26:8000/"

    /** WebSocket root, e.g. ws://192.168.100.26:8000/ws/ (https becomes wss). */
    const val WS_BASE_URL = "ws://192.168.100.26:8000/ws/"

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
