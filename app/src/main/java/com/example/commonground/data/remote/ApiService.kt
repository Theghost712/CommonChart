package com.example.commonground.data.remote

import com.example.commonground.data.remote.model.ReactionRequest
import com.example.commonground.data.remote.model.MessageReactions
import com.example.commonground.data.remote.model.RegisterRequest
import com.example.commonground.data.remote.model.AddMembersRequest
import com.example.commonground.data.remote.model.InviteLinkResponse
import com.example.commonground.data.remote.model.JoinGroupResponse
import com.example.commonground.data.remote.model.MuteRequest
import com.example.commonground.data.remote.model.MuteResponse
import com.example.commonground.data.remote.model.ReportRequest
import com.example.commonground.data.remote.model.CreateGroupRequest
import com.example.commonground.data.remote.model.LinkedDevice
import com.example.commonground.data.remote.model.Conversation
import com.example.commonground.data.remote.model.CommunityPage
import com.example.commonground.data.remote.model.NotificationPage
import com.example.commonground.data.remote.model.AvatarResponse
import com.example.commonground.data.remote.model.PersonSearchItem
import com.example.commonground.data.remote.model.AiPictureRequest
import com.example.commonground.data.remote.model.StoryItem
import com.example.commonground.data.remote.model.StoryReactionRequest
import com.example.commonground.data.remote.model.StoryReactionResponse
import com.example.commonground.data.remote.model.StoryPreferences
import com.example.commonground.data.remote.model.StoryPrivacySummary
import com.example.commonground.data.remote.model.StoryReplyRequest
import com.example.commonground.data.remote.model.StoryTrayEntry
import com.example.commonground.data.remote.model.PeoplePage
import com.example.commonground.data.remote.model.UnreadNotificationCount
import com.example.commonground.data.remote.model.Community
import com.example.commonground.data.remote.model.CommunityChatInfo
import com.example.commonground.data.remote.model.CommunityMemberItem
import com.example.commonground.data.remote.model.ChatGroup
import com.example.commonground.data.remote.model.CreateCommunityRequest
import com.example.commonground.data.remote.model.MessageItem
import com.example.commonground.data.remote.model.SendMessageRequest
import com.example.commonground.data.remote.model.StartCallRequest
import com.example.commonground.data.remote.model.AcceptCallRequest
import com.example.commonground.data.remote.model.EndCallRequest
import com.example.commonground.data.remote.model.CallStateResponse
import com.example.commonground.data.remote.model.ActiveCallResponse
import com.example.commonground.data.remote.model.GroupCallActiveResponse
import com.example.commonground.data.remote.model.GroupCallDeviceRequest
import com.example.commonground.data.remote.model.GroupCallResponse
import com.example.commonground.data.remote.model.GroupCallStartRequest
import retrofit2.http.Path
import retrofit2.http.PATCH
import com.example.commonground.data.remote.model.UserProfile
import com.example.commonground.data.remote.model.E2eeBackup
import com.example.commonground.data.remote.model.E2eeBackupUpload
import com.example.commonground.data.remote.model.E2eeDevice
import com.example.commonground.data.remote.model.E2eeDeviceRequest
import com.example.commonground.data.remote.model.E2eeKeyState
import com.example.commonground.data.remote.model.E2eeKeyUpload
import retrofit2.http.PUT
import com.example.commonground.data.remote.model.NotificationPreferences
import com.example.commonground.data.remote.model.TwoFactorStatus
import com.example.commonground.data.remote.model.PasswordChangeRequest
import com.example.commonground.data.remote.model.ProfileUpdate
import com.example.commonground.data.remote.model.ConversationPage
import com.example.commonground.data.remote.model.ChatUserSearchResponse
import com.example.commonground.data.remote.model.StartDirectRequest
import com.example.commonground.data.remote.model.BulkDeleteRequest
import com.example.commonground.data.remote.model.BulkDeleteResponse
import com.example.commonground.data.remote.model.DeleteChatRequest
import com.example.commonground.data.remote.model.DisappearingRequest
import com.example.commonground.data.remote.model.DisappearingResponse
import com.example.commonground.data.remote.model.ContactMatchRequest
import com.example.commonground.data.remote.model.ContactMatchResponse
import com.example.commonground.data.remote.model.CsrfResponse
import com.example.commonground.data.remote.model.LoginRequest
import com.example.commonground.data.remote.model.LoginResponse
import com.example.commonground.data.remote.model.MarkReadResponse
import com.example.commonground.data.remote.model.WebSocketTicketResponse
import com.example.commonground.data.remote.model.ChatPoll
import com.example.commonground.data.remote.model.CreatePollRequest
import com.example.commonground.data.remote.model.EventPage
import com.example.commonground.data.remote.model.LocationRequest
import com.example.commonground.data.remote.model.PollVoteRequest
import com.example.commonground.data.remote.model.ShareEventRequest
import retrofit2.http.Query
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Multipart
import retrofit2.http.Part
import retrofit2.http.DELETE
import retrofit2.http.Streaming
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody

interface ApiService {

    @GET("api/v1/auth/csrf/")
    suspend fun getCsrfToken(): CsrfResponse

    @POST("api/v1/auth/register/")
    suspend fun register(
        @Header("X-CSRFToken") csrfToken: String,
        @Body request: RegisterRequest
    ): Response<Map<String, Any>>

    @POST("api/v1/auth/token/")
    suspend fun login(
        @Header("X-CSRFToken") csrfToken: String,
        @Body request: LoginRequest
    ): Response<LoginResponse>

    @GET("api/v1/conversations/")
    suspend fun getConversations(@Query("search") search: String? = null): Response<ConversationPage>

    @GET("api/v1/messaging/users/")
    suspend fun searchChatUsers(@Query("q") query: String): Response<ChatUserSearchResponse>

    /** Creates a group chat with the given members. The creator becomes its owner. */
    @POST("api/v1/conversations/")
    suspend fun createGroup(@Body request: CreateGroupRequest): Response<Conversation>

    @GET("api/v1/conversations/{conversationId}/contact/")
    suspend fun getContactCard(@Path("conversationId") conversationId: Int): Response<com.example.commonground.data.remote.model.ContactCard>

    @POST("api/v1/conversations/start-direct/")
    suspend fun startDirectConversation(@Body request: StartDirectRequest): Response<Conversation>

    @POST("api/v1/conversations/{conversationId}/clear/")
    suspend fun clearConversation(@Path("conversationId") conversationId: Int): Response<Map<String, @JvmSuppressWildcards Any>>

    @POST("api/v1/conversations/{conversationId}/messages/bulk-delete/")
    suspend fun bulkDeleteMessages(
        @Path("conversationId") conversationId: Int,
        @Body request: BulkDeleteRequest
    ): Response<BulkDeleteResponse>

    @POST("api/v1/conversations/{conversationId}/delete/")
    suspend fun deleteConversation(
        @Path("conversationId") conversationId: Int,
        @Body request: DeleteChatRequest
    ): Response<Map<String, @JvmSuppressWildcards Any>>

    @POST("api/v1/conversations/{conversationId}/disappearing/")
    suspend fun setDisappearing(
        @Path("conversationId") conversationId: Int,
        @Body request: DisappearingRequest
    ): Response<DisappearingResponse>

    @POST("api/v1/people/contacts/match/")
    suspend fun matchContacts(@Body request: ContactMatchRequest): Response<ContactMatchResponse>

    @PUT("api/v1/safety/blocks/{username}/")
    suspend fun blockUser(@Path("username") username: String): Response<Map<String, @JvmSuppressWildcards Any>>

    @GET("api/v1/conversations/{conversationId}/")
    suspend fun getConversation(@Path("conversationId") conversationId: Int): Response<Conversation>

    /** The group's invite link, for any member. */
    @GET("api/v1/conversations/{conversationId}/invite-link/")
    suspend fun getInviteLink(@Path("conversationId") conversationId: Int): Response<InviteLinkResponse>

    /** Creates a new invite link for the group, replacing the old one (owners and admins). */
    @POST("api/v1/conversations/{conversationId}/invite-link/")
    suspend fun createInviteLink(@Path("conversationId") conversationId: Int): Response<InviteLinkResponse>

    /** Joins the group that an invite code belongs to. */
    @POST("api/v1/conversations/join/{code}/")
    suspend fun joinGroupByLink(@Path("code") code: String): Response<JoinGroupResponse>

    @POST("api/v1/conversations/{conversationId}/add-members/")
    suspend fun addGroupMembers(
        @Path("conversationId") conversationId: Int,
        @Body request: AddMembersRequest
    ): Response<Map<String, @JvmSuppressWildcards Any>>

    /** Mutes this chat's notifications for this member: 1h, 8h, 1w, forever, or off. */
    @POST("api/v1/conversations/{conversationId}/mute/")
    suspend fun setChatMute(@Path("conversationId") conversationId: Int, @Body request: MuteRequest): Response<MuteResponse>

    @POST("api/v1/safety/reports/")
    suspend fun reportTarget(@Body request: ReportRequest): Response<Map<String, @JvmSuppressWildcards Any>>

    @GET("api/v1/communities/")
    suspend fun getCommunities(@Query("search") search: String? = null): Response<CommunityPage>

    @POST("api/v1/communities/")
    suspend fun createCommunity(@Body request: CreateCommunityRequest): Response<Community>

    @GET("api/v1/communities/{communityId}/")
    suspend fun getCommunity(@Path("communityId") communityId: Int): Response<Community>

    @POST("api/v1/communities/{communityId}/join/")
    suspend fun joinCommunity(@Path("communityId") communityId: Int): Response<Map<String, @JvmSuppressWildcards Any>>

    @POST("api/v1/communities/{communityId}/leave/")
    suspend fun leaveCommunity(@Path("communityId") communityId: Int): Response<Map<String, @JvmSuppressWildcards Any>>

    @GET("api/v1/communities/{communityId}/members/")
    suspend fun getCommunityMembers(@Path("communityId") communityId: Int): Response<List<CommunityMemberItem>>

    @GET("api/v1/communities/{communityId}/chat/")
    suspend fun getCommunityChat(@Path("communityId") communityId: Int): Response<CommunityChatInfo>

    @POST("api/v1/communities/{communityId}/chat/groups/")
    suspend fun createCommunityGroup(
        @Path("communityId") communityId: Int,
        @Body request: CreateGroupRequest
    ): Response<ChatGroup>

    @POST("api/v1/communities/{communityId}/chat/groups/{conversationId}/join/")
    suspend fun joinCommunityGroup(
        @Path("communityId") communityId: Int,
        @Path("conversationId") conversationId: Int
    ): Response<Map<String, @JvmSuppressWildcards Any>>

    @GET("api/v1/conversations/{conversationId}/messages/")
    suspend fun getMessages(
        @Path("conversationId") conversationId: Int
    ): Response<List<MessageItem>>  // the backend returns a plain list (latest 100, oldest first)

    /** One-use ticket that authorises a single WebSocket connection. */
    @POST("api/v1/auth/ws-ticket/")
    suspend fun getWebSocketTicket(): Response<WebSocketTicketResponse>

    /** Uploads a photo or voice note. [kind] is "photo" or "voice". */
    @Multipart
    @POST("api/v1/conversations/{conversationId}/media/")
    suspend fun uploadChatMedia(
        @Path("conversationId") conversationId: Int,
        @Part("kind") kind: RequestBody,
        @Part file: MultipartBody.Part
    ): Response<MessageItem>

    @Multipart
    @POST("api/v1/conversations/{conversationId}/media/")
    suspend fun uploadEncryptedChatMedia(
        @Path("conversationId") conversationId: Int,
        @Part("kind") kind: RequestBody,
        @Part("encrypted") encrypted: RequestBody,
        @Part("key_epoch") keyEpoch: RequestBody,
        @Part("ciphertext") ciphertext: RequestBody,
        @Part file: MultipartBody.Part
    ): Response<MessageItem>

    @POST("api/v1/conversations/{conversationId}/messages/")
    suspend fun sendMessage(
        @Path("conversationId") conversationId: Int,
        @Body request: SendMessageRequest
    ): Response<MessageItem>

    /** Marks everything sent to this user in one chat as delivered (received on this device). */
    @POST("api/v1/conversations/{conversationId}/mark-delivered/")
    suspend fun markConversationDelivered(
        @Path("conversationId") conversationId: Int
    ): Response<Map<String, Any>>

    /** Marks everything sent to this user, in all chats, as delivered. Called when the app is signed in. */
    @POST("api/v1/conversations/mark-delivered/")
    suspend fun markAllDelivered(): Response<Map<String, Any>>

    @POST("api/v1/conversations/{conversationId}/mark-read/")
    suspend fun markConversationRead(
        @Path("conversationId") conversationId: Int
    ): Response<MarkReadResponse>

    @POST("api/v1/conversations/{conversationId}/location/")
    suspend fun sendLocation(
        @Path("conversationId") conversationId: Int,
        @Body request: LocationRequest
    ): Response<MessageItem>

    @POST("api/v1/conversations/{conversationId}/share-event/")
    suspend fun shareEvent(
        @Path("conversationId") conversationId: Int,
        @Body request: ShareEventRequest
    ): Response<MessageItem>

    @POST("api/v1/conversations/{conversationId}/poll/")
    suspend fun createPoll(
        @Path("conversationId") conversationId: Int,
        @Body request: CreatePollRequest
    ): Response<MessageItem>

    /** Replaces the signed-in user's votes on a poll. Returns the updated poll. */
    @POST("api/v1/conversations/{conversationId}/messages/{messageId}/poll-vote/")
    suspend fun votePoll(
        @Path("conversationId") conversationId: Int,
        @Path("messageId") messageId: Int,
        @Body request: PollVoteRequest
    ): Response<ChatPoll>

    /** Sets or clears (empty emoji) the viewer's reaction on a chat message. */
    @POST("api/v1/conversations/{conversationId}/messages/{messageId}/reaction/")
    suspend fun reactToMessage(
        @Path("conversationId") conversationId: Int,
        @Path("messageId") messageId: Int,
        @Body request: ReactionRequest
    ): Response<MessageReactions>

    /** Upcoming community events the user can see, for sharing into a chat. */
    @GET("api/v1/events/")
    suspend fun getEvents(
        @Query("status") status: String,
        @Query("ordering") ordering: String
    ): Response<EventPage>

    @POST("api/v1/calls/")
    suspend fun startCall(@Body body: StartCallRequest): Response<CallStateResponse>

    @POST("api/v1/calls/{callId}/accept/")
    suspend fun acceptCall(
        @Path("callId") callId: Int,
        @Body body: AcceptCallRequest
    ): Response<CallStateResponse>

    @POST("api/v1/calls/{callId}/decline/")
    suspend fun declineCall(@Path("callId") callId: Int): Response<CallStateResponse>

    @POST("api/v1/calls/{callId}/end/")
    suspend fun endCall(
        @Path("callId") callId: Int,
        @Body body: EndCallRequest
    ): Response<CallStateResponse>

    @GET("api/v1/calls/active/")
    suspend fun getActiveCall(): Response<ActiveCallResponse>

    /** Starts a group call in a chat, or joins the one already running. */
    @POST("api/v1/calls/group/")
    suspend fun startGroupCall(@Body body: GroupCallStartRequest): Response<GroupCallResponse>

    @POST("api/v1/calls/group/{callId}/heartbeat/")
    suspend fun groupCallHeartbeat(
        @Path("callId") callId: Int,
        @Body body: GroupCallDeviceRequest
    ): Response<GroupCallResponse>

    @POST("api/v1/calls/group/{callId}/leave/")
    suspend fun leaveGroupCall(
        @Path("callId") callId: Int,
        @Body body: GroupCallDeviceRequest
    ): Response<GroupCallResponse>

    /** Live group calls in the chats you belong to. */
    @GET("api/v1/calls/group/active/")
    suspend fun getActiveGroupCalls(): Response<GroupCallActiveResponse>

    @GET("api/v1/auth/profile/")
    suspend fun getProfile(): Response<UserProfile>

    @PATCH("api/v1/auth/profile/")
    suspend fun updateProfile(@Body body: ProfileUpdate): Response<UserProfile>

    @GET("api/v1/notifications/preferences/")
    suspend fun getNotificationPreferences(): Response<NotificationPreferences>

    @PATCH("api/v1/notifications/preferences/")
    suspend fun updateNotificationPreferences(@Body body: NotificationPreferences): Response<NotificationPreferences>

    /** Uploads a profile photo; the server resizes it and returns the new photo path. */
    @Multipart
    @POST("api/v1/accounts/avatar/")
    suspend fun uploadAvatar(@Part file: MultipartBody.Part): Response<AvatarResponse>

    @DELETE("api/v1/accounts/avatar/")
    suspend fun removeAvatar(): Response<Unit>

    /** Active stories grouped by person: your own first, then unseen, then seen. */
    @GET("api/v1/stories/tray/")
    suspend fun getStoryTray(): Response<List<StoryTrayEntry>>

    /** People search, used to pick viewers for the "except" and "only" story audiences. */
    @GET("api/v1/people/")
    suspend fun searchPeople(@Query("search") search: String): Response<PeoplePage>

    /** Shares a photo or video (multipart `file`) or a text story. */
    @Multipart
    @POST("api/v1/stories/")
    suspend fun createStory(
        @Part("media_type") mediaType: RequestBody,
        @Part("text") text: RequestBody,
        @Part("background") background: RequestBody,
        @Part("audience") audience: RequestBody,
        @Part("audience_user_ids") audienceUserIds: RequestBody? = null,
        @Part("font") font: RequestBody? = null,
        @Part("duration_ms") durationMs: RequestBody? = null,
        @Part("allow_reshare") allowReshare: RequestBody? = null,
        @Part("title") title: RequestBody? = null,
        @Part file: MultipartBody.Part?
    ): Response<StoryItem>

    /** Sets your emoji reaction to a status. */
    @PUT("api/v1/stories/{id}/react/")
    suspend fun reactToStory(@Path("id") id: Int, @Body body: StoryReactionRequest): Response<StoryReactionResponse>

    /** Removes your reaction. */
    @DELETE("api/v1/stories/{id}/react/")
    suspend fun removeStoryReaction(@Path("id") id: Int): Response<StoryReactionResponse>

    /** Shares someone's status to your own contacts. */
    @POST("api/v1/stories/{id}/reshare/")
    suspend fun reshareStory(@Path("id") id: Int): Response<StoryItem>

    /** Makes a picture from a prompt; the body is PNG bytes. */
    @Streaming
    @POST("api/v1/stories/ai-image/")
    suspend fun makeAiPicture(@Body body: AiPictureRequest): Response<ResponseBody>

    /** Status privacy: how many people each audience reaches. */
    @GET("api/v1/stories/privacy/")
    suspend fun getStoryPrivacy(): Response<StoryPrivacySummary>

    @GET("api/v1/stories/preferences/")
    suspend fun getStoryPreferences(): Response<StoryPreferences>

    @PUT("api/v1/stories/preferences/")
    suspend fun setStoryPreferences(@Body body: StoryPreferences): Response<StoryPreferences>

    /** The "My contacts except…" list: people who never see your stories. */
    @GET("api/v1/stories/hidden-from/")
    suspend fun getHiddenFrom(): Response<List<PersonSearchItem>>

    @PUT("api/v1/stories/hidden-from/{username}/")
    suspend fun addHiddenFrom(@Path("username") username: String): Response<okhttp3.ResponseBody>

    @DELETE("api/v1/stories/hidden-from/{username}/")
    suspend fun removeHiddenFrom(@Path("username") username: String): Response<okhttp3.ResponseBody>

    /** The "Close friends" list. */
    @GET("api/v1/stories/close-friends/")
    suspend fun getCloseFriends(): Response<List<PersonSearchItem>>

    @PUT("api/v1/stories/close-friends/{username}/")
    suspend fun addCloseFriend(@Path("username") username: String): Response<okhttp3.ResponseBody>

    @DELETE("api/v1/stories/close-friends/{username}/")
    suspend fun removeCloseFriend(@Path("username") username: String): Response<okhttp3.ResponseBody>

    @POST("api/v1/stories/{id}/view/")
    suspend fun markStoryViewed(@Path("id") id: Int): Response<okhttp3.ResponseBody>

    @POST("api/v1/stories/{id}/reply/")
    suspend fun replyToStory(@Path("id") id: Int, @Body body: StoryReplyRequest): Response<okhttp3.ResponseBody>

    @DELETE("api/v1/stories/{id}/")
    suspend fun deleteStory(@Path("id") id: Int): Response<Unit>

    @GET("api/v1/notifications/")
    suspend fun getNotifications(@Query("page") page: Int = 1): Response<NotificationPage>

    @GET("api/v1/notifications/unread-count/")
    suspend fun getUnreadNotificationCount(): Response<UnreadNotificationCount>

    @POST("api/v1/notifications/{id}/mark-read/")
    suspend fun markNotificationRead(@Path("id") id: Int): Response<Map<String, Any>>

    @POST("api/v1/notifications/mark-all-read/")
    suspend fun markAllNotificationsRead(): Response<Map<String, Any>>

    @DELETE("api/v1/notifications/{id}/")
    suspend fun deleteNotification(@Path("id") id: Int): Response<Unit>

    @GET("api/v1/auth/2fa/")
    suspend fun getTwoFactorStatus(): Response<TwoFactorStatus>

    @POST("api/v1/auth/password/change/")
    suspend fun changePassword(
        @Header("X-CSRFToken") csrfToken: String,
        @Body body: PasswordChangeRequest
    ): Response<Map<String, Any>>

    @GET("api/v1/e2ee/devices/")
    suspend fun getMyDevices(): Response<List<LinkedDevice>>

    /** Unlinks one of my devices so it stops receiving chat keys. */
    @DELETE("api/v1/e2ee/devices/")
    suspend fun unlinkDevice(@Query("device_id") deviceId: String): Response<Unit>

    @PUT("api/v1/e2ee/devices/")
    suspend fun registerE2eeDevice(@Body body: E2eeDeviceRequest): Response<Map<String, Any>>

    @GET("api/v1/conversations/{conversationId}/devices/")
    suspend fun getConversationDevices(@Path("conversationId") conversationId: Int): Response<List<E2eeDevice>>

    @GET("api/v1/conversations/{conversationId}/keys/")
    suspend fun getChatKeys(
        @Path("conversationId") conversationId: Int,
        @Query("device_id") deviceId: String
    ): Response<E2eeKeyState>

    @POST("api/v1/conversations/{conversationId}/keys/")
    suspend fun uploadChatKeys(
        @Path("conversationId") conversationId: Int,
        @Body body: E2eeKeyUpload
    ): Response<Map<String, Any>>

    @GET("api/v1/e2ee/backup/")
    suspend fun getKeyBackup(): Response<E2eeBackup>

    @PUT("api/v1/e2ee/backup/")
    suspend fun putKeyBackup(@Body body: E2eeBackupUpload): Response<Map<String, Any>>
}
