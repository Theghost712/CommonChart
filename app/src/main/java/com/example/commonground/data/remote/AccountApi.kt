package com.example.commonground.data.remote

import com.example.commonground.data.remote.model.AccessResponse
import com.example.commonground.data.remote.model.AccountDeleteRequest
import com.example.commonground.data.remote.model.BlockedPerson
import com.example.commonground.data.remote.model.CurrentUser
import com.example.commonground.data.remote.model.DetailResponse
import com.example.commonground.data.remote.model.PasswordAndCodeRequest
import com.example.commonground.data.remote.model.PasswordOnlyRequest
import com.example.commonground.data.remote.model.PasswordResetRequest
import com.example.commonground.data.remote.model.RemoveMemberRequest
import com.example.commonground.data.remote.model.SignOutEverywhereRequest
import com.example.commonground.data.remote.model.TwoFactorCodeRequest
import com.example.commonground.data.remote.model.TwoFactorCodesResponse
import com.example.commonground.data.remote.model.TwoFactorLoginRequest
import com.example.commonground.data.remote.model.TwoFactorSetupResponse
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * Account and security endpoints of the CommonGround backend (apps/accounts and apps/safety).
 * The CSRF header these views need is added by [com.example.commonground.core.network.ApiClient].
 */
interface AccountApi {

    @GET("api/v1/auth/me/")
    suspend fun me(): Response<CurrentUser>

    /** Second sign-in step. Sets the refresh cookie like the password step does. */
    @POST("api/v1/auth/token/2fa/")
    suspend fun twoFactorLogin(@Body body: TwoFactorLoginRequest): Response<AccessResponse>

    /** Ends this session on the server and clears the refresh cookie. */
    @POST("api/v1/auth/logout/")
    suspend fun logout(): Response<ResponseBody>

    @POST("api/v1/auth/password/reset/")
    suspend fun requestPasswordReset(@Body body: PasswordResetRequest): Response<DetailResponse>

    @POST("api/v1/auth/sessions/revoke/")
    suspend fun signOutEverywhere(@Body body: SignOutEverywhereRequest): Response<AccessResponse>

    @POST("api/v1/auth/account/delete/")
    suspend fun deleteAccount(@Body body: AccountDeleteRequest): Response<DetailResponse>

    @POST("api/v1/auth/2fa/setup/")
    suspend fun startTwoFactorSetup(@Body body: PasswordOnlyRequest): Response<TwoFactorSetupResponse>

    @POST("api/v1/auth/2fa/confirm/")
    suspend fun confirmTwoFactor(@Body body: TwoFactorCodeRequest): Response<TwoFactorCodesResponse>

    @POST("api/v1/auth/2fa/disable/")
    suspend fun disableTwoFactor(@Body body: PasswordAndCodeRequest): Response<ResponseBody>

    @POST("api/v1/auth/2fa/recovery-codes/")
    suspend fun newRecoveryCodes(@Body body: PasswordAndCodeRequest): Response<TwoFactorCodesResponse>

    @GET("api/v1/safety/blocks/")
    suspend fun blockedPeople(): Response<List<BlockedPerson>>

    @DELETE("api/v1/safety/blocks/{username}/")
    suspend fun unblock(@Path("username") username: String): Response<ResponseBody>

    /** Owners and admins remove someone from a group. */
    @POST("api/v1/conversations/{conversationId}/remove-member/")
    suspend fun removeGroupMember(
        @Path("conversationId") conversationId: Int,
        @Body body: RemoveMemberRequest
    ): Response<ResponseBody>
}
