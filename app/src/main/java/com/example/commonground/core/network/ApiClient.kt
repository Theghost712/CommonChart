
package com.example.commonground.core.network

import com.example.commonground.data.auth.CookieManager
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.ApiService
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private const val BASE_URL = "http://192.168.100.6:8000/"

    private val cookieManager = CookieManager()

    private val client = OkHttpClient.Builder()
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
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}
