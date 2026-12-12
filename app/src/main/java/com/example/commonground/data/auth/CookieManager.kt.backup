package com.example.commonground.data.auth

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

class CookieManager : CookieJar {

    private val cookieStore =
        mutableMapOf<String, List<Cookie>>()

    @Synchronized
    override fun saveFromResponse(
        url: HttpUrl,
        cookies: List<Cookie>
    ) {
        val existing = cookieStore[url.host].orEmpty()

        cookieStore[url.host] =
            (existing + cookies)
                .distinctBy { it.name }
                .filter { it.expiresAt > System.currentTimeMillis() }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()

        val cookies = cookieStore[url.host].orEmpty()
            .filter {
                it.expiresAt > now &&
                it.matches(url)
            }

        cookieStore[url.host] = cookies

        return cookies
    }
}
