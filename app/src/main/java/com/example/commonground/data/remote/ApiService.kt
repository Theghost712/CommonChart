package com.example.commonground.data.remote

import com.example.commonground.data.remote.model.MessageItem
import com.example.commonground.data.remote.model.SendMessageRequest
import retrofit2.http.Path
import com.example.commonground.data.remote.model.ConversationPage
import com.example.commonground.data.remote.model.CsrfResponse
import com.example.commonground.data.remote.model.LoginRequest
import com.example.commonground.data.remote.model.LoginResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

interface ApiService {

    @GET("api/v1/auth/csrf/")
    suspend fun getCsrfToken(): CsrfResponse

    @POST("api/v1/auth/token/")
    suspend fun login(
        @Header("X-CSRFToken") csrfToken: String,
        @Body request: LoginRequest
    ): Response<LoginResponse>

    @GET("api/v1/conversations/")
    suspend fun getConversations(): Response<ConversationPage>

    @GET("api/v1/conversations/{conversationId}/messages/")
    suspend fun getMessages(
        @Path("conversationId") conversationId: Int
    ): Response<List<MessageItem>>  // the backend returns a plain list (latest 100, oldest first)

    @POST("api/v1/conversations/{conversationId}/messages/")
    suspend fun sendMessage(
        @Path("conversationId") conversationId: Int,
        @Body request: SendMessageRequest
    ): Response<MessageItem>
}
