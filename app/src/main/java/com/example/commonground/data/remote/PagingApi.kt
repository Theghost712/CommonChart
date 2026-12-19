package com.example.commonground.data.remote

import com.example.commonground.data.remote.model.CommunityPage
import com.example.commonground.data.remote.model.ConversationPage
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Url

/** Follows the server's "next" links, so lists show every page instead of only the first. */
interface PagingApi {

    @GET
    suspend fun conversationsPage(@Url next: String): Response<ConversationPage>

    @GET
    suspend fun communitiesPage(@Url next: String): Response<CommunityPage>
}

/** The most pages any list follows, so a very long list can't keep the phone busy forever. */
const val MAX_LIST_PAGES = 25
