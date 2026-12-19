package com.example.commonground.data.local

import com.example.commonground.data.remote.model.MessageItem

/**
 * A message being forwarded to another chat. Its text waits in that chat's composer,
 * and nothing is sent until the user taps Send.
 */
object ForwardDraft {
    private var targetId: Int? = null
    private var text: String = ""

    /** The text to forward. Encrypted messages forward the text this phone has already opened. */
    fun textOf(message: MessageItem): String =
        if (message.encrypted) message.decrypted?.text.orEmpty() else message.body

    fun set(conversationId: Int, body: String) {
        targetId = conversationId
        text = body
    }

    /** Hands over the waiting text once, to the chat it was sent to. */
    fun take(conversationId: Int): String? {
        if (targetId != conversationId) return null
        val out = text
        targetId = null
        text = ""
        return out
    }
}
