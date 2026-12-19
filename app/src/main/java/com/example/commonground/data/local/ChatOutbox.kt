package com.example.commonground.data.local

import android.content.Context
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.remote.model.MessageItem
import com.example.commonground.data.remote.model.SendMessageRequest
import com.example.commonground.e2ee.E2ee
import com.example.commonground.e2ee.ReplyRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Text messages on their way to the server. A message shows in the chat at once with a clock;
 * it keeps sending after the user leaves the chat, and a failed one can be retried (also
 * automatically when the chat's connection comes back) or deleted.
 */
object ChatOutbox {

    data class PendingText(
        val localId: String,
        val conversationId: Int,
        val text: String,
        val replyTo: ReplyRef?,
        val failed: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _items = MutableStateFlow<List<PendingText>>(emptyList())
    val items: StateFlow<List<PendingText>> = _items.asStateFlow()

    private val _sent = MutableSharedFlow<MessageItem>(extraBufferCapacity = 64)

    /** Messages the server accepted, for the chat screen to show in place of their pending copy. */
    val sent: SharedFlow<MessageItem> = _sent.asSharedFlow()

    fun send(context: Context, conversationId: Int, text: String, replyTo: ReplyRef?) {
        val item = PendingText(UUID.randomUUID().toString(), conversationId, text, replyTo)
        _items.update { it + item }
        attempt(context.applicationContext, item)
    }

    fun retry(context: Context, localId: String) {
        val item = _items.value.firstOrNull { it.localId == localId && it.failed } ?: return
        attempt(context.applicationContext, item)
    }

    /** Tries every failed message of one chat again, e.g. when its connection is back. */
    fun retryFailed(context: Context, conversationId: Int) {
        _items.value.filter { it.conversationId == conversationId && it.failed }
            .forEach { retry(context, it.localId) }
    }

    fun discard(localId: String) {
        _items.update { list -> list.filterNot { it.localId == localId } }
    }

    /** Forgets everything waiting (sign-out). */
    fun clear() {
        _items.value = emptyList()
    }

    private fun attempt(app: Context, item: PendingText) {
        mark(item.localId, failed = false)
        scope.launch {
            val sent: MessageItem? = try {
                val epoch = E2ee.readyEpoch(item.conversationId) ?: E2ee.prepareChat(item.conversationId)
                if (epoch == null) {
                    null
                } else {
                    val ciphertext = E2ee.sealText(item.conversationId, epoch, item.text, item.replyTo)
                    val response = ApiClient.service.sendMessage(
                        item.conversationId,
                        SendMessageRequest(body = "", encrypted = true, ciphertext = ciphertext, keyEpoch = epoch)
                    )
                    if (response.isSuccessful) response.body() else null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (sent != null) {
                _items.update { list -> list.filterNot { it.localId == item.localId } }
                MessageLocalStore.appendMessage(app, item.conversationId, sent)
                _sent.tryEmit(sent)
            } else {
                mark(item.localId, failed = true)
            }
        }
    }

    private fun mark(localId: String, failed: Boolean) {
        _items.update { list -> list.map { if (it.localId == localId) it.copy(failed = failed) else it } }
    }
}
