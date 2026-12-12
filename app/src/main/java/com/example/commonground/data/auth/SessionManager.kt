package com.example.commonground.data.auth

object SessionManager {

    var accessToken: String? = null
        private set

    var currentUsername: String = ""
        private set

    fun saveSession(token: String, username: String) {
        accessToken = token
        currentUsername = username
    }

    fun clearSession() {
        accessToken = null
        currentUsername = ""
    }

    fun isLoggedIn(): Boolean {
        return !accessToken.isNullOrBlank()
    }
}
