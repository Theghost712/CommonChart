package com.example.commonground.e2ee

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.example.commonground.core.network.ApiClient
import com.example.commonground.data.auth.SessionManager
import com.example.commonground.data.remote.model.E2eeBackupUpload
import com.example.commonground.data.remote.model.E2eeDeviceRequest
import com.example.commonground.data.remote.model.E2eeKeyEnvelope
import com.example.commonground.data.remote.model.E2eeKeyUpload
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.CancellationException
import com.example.commonground.data.remote.model.E2eeDevice
import java.security.MessageDigest
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encryption for chat text.
 *
 * - Each phone has an X25519 key pair. The private key never leaves the phone.
 * - Each chat has a 256-bit chat key, versioned by an epoch number.
 * - The chat key is wrapped for every member device: an ephemeral X25519 key agrees a secret with
 *   the device's public key, HKDF turns that into a wrapping key, and AES-256-GCM seals the chat key.
 * - Messages are sealed with the chat key using AES-256-GCM. The server only stores ciphertext.
 * - Secrets on the phone are sealed with a non-exportable Android Keystore key.
 * - The key backup is sealed with a key derived from the user's backup PIN (PBKDF2-HMAC-SHA256).
 *
 * Text, photos, voice notes, files, locations, events and polls are all sent encrypted.
 */
object E2ee {

    private const val TAG = "E2ee"
    private const val PREFS = "cg_e2ee"
    private const val MASTER_ALIAS = "cg_e2ee_master_v1"
    private const val WRAP_INFO = "commonground-e2ee-wrap-v1"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BYTES = 32
    private const val SALT_BYTES = 16
    private const val PBKDF2_ITERATIONS = 600_000
    const val MIN_PIN_LENGTH = 6

    /** The backup secret (PIN or recovery key), sealed, kept so new chat keys are backed up automatically. */
    private const val BACKUP_SECRET = "backup_secret"
    private const val AUTO_BACKUP_DELAY_MS = 10_000L

    /** New backups need a recovery key or a passphrase at least this long; old 6-character PINs still restore. */
    const val MIN_NEW_SECRET_LENGTH = 10

    /** Marks a v2 text message: a control character no keyboard can type, then the JSON payload. */
    private const val TEXT_V2 = "\u0001"
    private val BLOB_AAD = "blob|v1".toByteArray(Charsets.UTF_8)

    private val secureRandom = SecureRandom()
    private val gson = Gson()

    @Volatile
    private var appContext: Context? = null

    enum class RestoreResult { RESTORED, WRONG_PIN, NO_BACKUP, FAILED }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun prefs() = (appContext ?: error("E2ee.init was not called"))
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ local storage

    private fun masterKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(MASTER_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(MASTER_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun sealLocal(plain: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        return b64(cipher.iv + cipher.doFinal(plain))
    }

    private fun openLocal(sealed: String): ByteArray {
        val raw = unb64(sealed)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(TAG_BITS, raw.copyOfRange(0, IV_BYTES)))
        return cipher.doFinal(raw.copyOfRange(IV_BYTES, raw.size))
    }

    /** This phone's device id, sent to the server with its public key. */
    fun deviceId(): String {
        prefs().getString("device_id", null)?.let { return it }
        val created = "cg-" + UUID.randomUUID()
        prefs().edit().putString("device_id", created).apply()
        return created
    }

    fun hasLocalIdentity(): Boolean = prefs().contains("identity")

    /**
     * True when this phone holds an identity key it can actually open. A key copied from another
     * phone (or left after the Keystore was reset) can't be opened: it is cleared here, so the
     * app offers the key backup instead of failing silently later.
     */
    fun hasUsableIdentity(): Boolean {
        val sealed = prefs().getString("identity", null) ?: return false
        return try {
            openLocal(sealed)
            true
        } catch (e: Exception) {
            Log.w(TAG, "This phone's encryption keys can't be opened; clearing them", e)
            wipeLocal()
            false
        }
    }

    /** Deletes every key and chat key on this phone (sign-out, or a different account signing in). */
    @Synchronized
    fun wipeLocal() {
        keyCache.clear()
        prefs().edit().clear().commit()
    }

    @Synchronized
    private fun ensureIdentity(): ByteArray {
        prefs().getString("identity", null)?.let { return openLocal(it) }
        val privateKey = X25519.generatePrivateKey()
        prefs().edit().putString("identity", sealLocal(privateKey)).apply()
        return privateKey
    }

    private fun chatKeyName(conversationId: Int, epoch: Int) = "chat_${conversationId}_$epoch"

    private fun latestLocalEpoch(conversationId: Int): Int = prefs().getInt("latest_$conversationId", 0)

    private fun storeChatKey(conversationId: Int, epoch: Int, key: ByteArray) {
        keyCache[chatKeyName(conversationId, epoch)] = key
        val index = prefs().getStringSet("chat_index", emptySet()).orEmpty().toMutableSet()
        index.add("$conversationId:$epoch")
        val editor = prefs().edit()
            .putString(chatKeyName(conversationId, epoch), sealLocal(key))
            .putStringSet("chat_index", index)
        if (epoch > latestLocalEpoch(conversationId)) {
            editor.putInt("latest_$conversationId", epoch)
        }
        editor.apply()
        scheduleAutoBackup()
    }

    /** Opened chat keys, so showing a chat doesn't ask the Keystore once per message. */
    private val keyCache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    private fun loadChatKey(conversationId: Int, epoch: Int): ByteArray? {
        val name = chatKeyName(conversationId, epoch)
        keyCache[name]?.let { return it }
        val key = prefs().getString(name, null)?.let { openLocal(it) } ?: return null
        keyCache[name] = key
        return key
    }

    // ------------------------------------------------------------------ devices

    /** Registers (or refreshes) this phone's public key on the server. Safe to call on every login. */
    suspend fun registerDevice(): Boolean {
        return try {
            val publicKey = X25519.publicFromPrivate(ensureIdentity())
            val response = ApiClient.service.registerE2eeDevice(E2eeDeviceRequest(deviceId(), b64(publicKey)))
            if (!response.isSuccessful) Log.w(TAG, "Device key not registered: HTTP ${response.code()}")
            response.isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Device key registration failed", e)
            false
        }
    }

    // ------------------------------------------------------------------ chat keys

    /** The newest chat key this phone holds, or null if it can't read or send in this chat yet. */
    fun readyEpoch(conversationId: Int): Int? = latestLocalEpoch(conversationId).takeIf { it > 0 }

    /**
     * Makes sure this phone holds the chat's key and that every member device has a copy.
     * The first device to open a chat with no key creates it. Returns the epoch to send with, or null.
     */
    suspend fun prepareChat(conversationId: Int): Int? {
        return try {
            registerDevice()
            val state = ApiClient.service.getChatKeys(conversationId, deviceId()).body()
                ?: return readyEpoch(conversationId)

            val myPrivateKey = ensureIdentity()
            for (envelope in state.envelopes) {
                if (loadChatKey(conversationId, envelope.epoch) != null) continue
                try {
                    val key = unwrapChatKey(envelope.wrappedKey, myPrivateKey, conversationId, envelope.epoch)
                    storeChatKey(conversationId, envelope.epoch, key)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not open chat key epoch ${envelope.epoch}", e)
                }
            }

            if (latestLocalEpoch(conversationId) == 0 && state.latestEpoch == 0) {
                storeChatKey(conversationId, 1, random(KEY_BYTES))
            }
            val epoch = latestLocalEpoch(conversationId)
            if (epoch == 0) return null
            distributeKey(conversationId, epoch, loadChatKey(conversationId, epoch) ?: return null)
            epoch
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not prepare chat $conversationId", e)
            readyEpoch(conversationId)
        }
    }

    /**
     * Starts a new key for this chat, for when no device holding the current key can be reached.
     * Messages sent before this stay readable only where the old key is. Returns the new epoch, or null.
     */
    suspend fun startNewChatKey(conversationId: Int): Int? {
        return try {
            registerDevice()
            val state = ApiClient.service.getChatKeys(conversationId, deviceId()).body() ?: return null
            val epoch = maxOf(state.latestEpoch, latestLocalEpoch(conversationId)) + 1
            val key = random(KEY_BYTES)
            storeChatKey(conversationId, epoch, key)
            distributeKey(conversationId, epoch, key)
            epoch
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not start a new chat key for $conversationId", e)
            null
        }
    }

    /** Wraps the chat key for every registered member device. The server ignores copies it already has. */
    private suspend fun distributeKey(conversationId: Int, epoch: Int, chatKey: ByteArray) {
        val devices = ApiClient.service.getConversationDevices(conversationId).body().orEmpty()
        if (devices.isEmpty()) return
        noteDeviceSet(conversationId, devices)
        // Only devices that haven't had this key yet (a re-registered device has a new public key).
        val doneKey = "dist_${conversationId}_$epoch"
        val done = prefs().getStringSet(doneKey, emptySet()).orEmpty()
        val missing = devices.filter { "${it.id}:${it.publicKey}" !in done }
        if (missing.isEmpty()) return
        val envelopes = missing.map {
            E2eeKeyEnvelope(
                deviceId = it.id,
                epoch = epoch,
                wrappedKey = wrapChatKey(chatKey, unb64(it.publicKey), conversationId, epoch)
            )
        }
        val response = ApiClient.service.uploadChatKeys(conversationId, E2eeKeyUpload(envelopes))
        if (response.isSuccessful) {
            prefs().edit().putStringSet(doneKey, done + missing.map { "${it.id}:${it.publicKey}" }).apply()
        } else {
            Log.w(TAG, "Chat key upload failed: HTTP ${response.code()}")
        }
    }

    // ------------------------------------------------------------------ safety codes

    /**
     * A fingerprint of every device key in a chat. Both people in a direct chat compute the same
     * value when the server shows them the same keys, so comparing the codes in person (or on a
     * call) proves nobody was slipped in between.
     */
    private fun fingerprint(devices: List<E2eeDevice>): ByteArray {
        val canonical = devices
            .map { "${it.userId}:${it.publicKey}" }
            .sorted()
            .joinToString("\n", prefix = "cg-safety-v1\n")
        return MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
    }

    /** 60 digits in 12 groups of 5, like Signal's safety numbers. */
    private fun formatCode(digest: ByteArray): String {
        val groups = ArrayList<String>(12)
        for (chunk in 0 until 6) {
            var value = 0L
            for (i in 0 until 5) value = (value shl 8) or (digest[chunk * 5 + i].toLong() and 0xFF)
            val ten = (value % 10_000_000_000L).toString().padStart(10, '0')
            groups += ten.substring(0, 5)
            groups += ten.substring(5)
        }
        return groups.joinToString(" ")
    }

    /** Remembers the chat's current device set and flags a change since last time. */
    private fun noteDeviceSet(conversationId: Int, devices: List<E2eeDevice>) {
        val current = b64(fingerprint(devices))
        val seenKey = "seen_fp_$conversationId"
        val previous = prefs().getString(seenKey, null)
        val editor = prefs().edit().putString(seenKey, current)
        if (previous != null && previous != current) editor.putBoolean("fp_changed_$conversationId", true)
        editor.apply()
    }

    /** The chat's safety code from the server's current device list, or null when offline. */
    suspend fun safetyCode(conversationId: Int): String? = try {
        val devices = ApiClient.service.getConversationDevices(conversationId).body()
        if (devices.isNullOrEmpty()) {
            null
        } else {
            noteDeviceSet(conversationId, devices)
            formatCode(fingerprint(devices))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not load devices for chat $conversationId", e)
        null
    }

    /** True when the chat's devices changed since this phone last saw them (a new phone, or someone added). */
    fun securityCodeChanged(conversationId: Int): Boolean = prefs().getBoolean("fp_changed_$conversationId", false)

    /** The user compared the codes and they matched: remember this device set as verified. */
    fun markVerified(conversationId: Int) {
        val seen = prefs().getString("seen_fp_$conversationId", null) ?: return
        prefs().edit()
            .putString("verified_fp_$conversationId", seen)
            .remove("fp_changed_$conversationId")
            .apply()
    }

    /** The user has seen the change notice. */
    fun acknowledgeSecurityChange(conversationId: Int) {
        prefs().edit().remove("fp_changed_$conversationId").apply()
    }

    /** True when the current device set is the one the user verified. */
    fun isVerified(conversationId: Int): Boolean {
        val verified = prefs().getString("verified_fp_$conversationId", null) ?: return false
        return verified == prefs().getString("seen_fp_$conversationId", null)
    }

    // ------------------------------------------------------------------ members leaving

    /** Records who is in the chat now, so a later departure can be noticed. */
    fun rememberMembers(conversationId: Int, memberIds: Set<Int>) {
        prefs().edit().putStringSet("members_$conversationId", memberIds.map { it.toString() }.toSet()).apply()
    }

    /**
     * Starts a new chat key when someone left the chat, so they can't read what comes next even if
     * they kept the old key. Only the remaining member with the lowest user id does it, so two
     * phones never create two different keys for the same epoch.
     */
    suspend fun rotateIfMembersLeft(conversationId: Int, memberIds: Set<Int>) {
        if (memberIds.isEmpty()) return
        val key = "members_$conversationId"
        val previous = prefs().getStringSet(key, null)?.mapNotNull { it.toIntOrNull() }?.toSet()
        rememberMembers(conversationId, memberIds)
        if (previous == null || (previous - memberIds).isEmpty()) return
        val me = SessionManager.currentUserId
        if (me == 0 || me != memberIds.minOrNull()) return
        startNewChatKey(conversationId)
    }

    private fun wrapAad(conversationId: Int, epoch: Int) = "wrap|$conversationId|$epoch".toByteArray(Charsets.UTF_8)

    private fun messageAad(conversationId: Int, epoch: Int) = "msg|$conversationId|$epoch".toByteArray(Charsets.UTF_8)

    private fun wrappingKey(sharedSecret: ByteArray, ephemeralPublic: ByteArray, recipientPublic: ByteArray): ByteArray =
        Hkdf.computeHkdf("HmacSha256", sharedSecret, ephemeralPublic + recipientPublic, WRAP_INFO.toByteArray(Charsets.UTF_8), KEY_BYTES)

    /** Layout: ephemeral public key (32) || IV (12) || AES-GCM(chat key) (32 + 16 tag). */
    private fun wrapChatKey(chatKey: ByteArray, recipientPublic: ByteArray, conversationId: Int, epoch: Int): String {
        val ephemeralPrivate = X25519.generatePrivateKey()
        val ephemeralPublic = X25519.publicFromPrivate(ephemeralPrivate)
        val kek = wrappingKey(X25519.computeSharedSecret(ephemeralPrivate, recipientPublic), ephemeralPublic, recipientPublic)
        val iv = random(IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(wrapAad(conversationId, epoch))
        return b64(ephemeralPublic + iv + cipher.doFinal(chatKey))
    }

    private fun unwrapChatKey(wrapped: String, myPrivateKey: ByteArray, conversationId: Int, epoch: Int): ByteArray {
        val raw = unb64(wrapped)
        require(raw.size >= KEY_BYTES + IV_BYTES + KEY_BYTES) { "Wrapped key is too short" }
        val ephemeralPublic = raw.copyOfRange(0, KEY_BYTES)
        val iv = raw.copyOfRange(KEY_BYTES, KEY_BYTES + IV_BYTES)
        val sealed = raw.copyOfRange(KEY_BYTES + IV_BYTES, raw.size)
        val myPublic = X25519.publicFromPrivate(myPrivateKey)
        val kek = wrappingKey(X25519.computeSharedSecret(myPrivateKey, ephemeralPublic), ephemeralPublic, myPublic)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(wrapAad(conversationId, epoch))
        return cipher.doFinal(sealed)
    }

    // ------------------------------------------------------------------ messages

    /** Encrypts a text message with the chat key for [epoch]. Layout: IV (12) || AES-GCM ciphertext. */
    fun encryptText(conversationId: Int, epoch: Int, plaintext: String): String {
        val key = loadChatKey(conversationId, epoch) ?: error("No chat key for epoch $epoch")
        val iv = random(IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(messageAad(conversationId, epoch))
        return b64(iv + cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)))
    }

    /** Seals a structured message payload with the chat key, stamped with the sender and a message id. */
    fun sealPayload(conversationId: Int, epoch: Int, payload: SealedPayload): String =
        encryptText(conversationId, epoch, gson.toJson(stamp(payload)))

    /**
     * Seals a text message. New text messages are a payload too (marked by [TEXT_V2]), so they carry
     * the sender, a message id and the message they reply to. Older text messages are plain text.
     */
    fun sealText(conversationId: Int, epoch: Int, text: String, replyTo: ReplyRef? = null): String =
        encryptText(
            conversationId,
            epoch,
            TEXT_V2 + gson.toJson(stamp(SealedPayload(type = "text", text = text, replyTo = replyTo)))
        )

    /** Opens a text message: a v2 payload, or a plain-text message from before v2 (payload is null then). */
    fun openText(conversationId: Int, epoch: Int, sealed: String): Pair<String, SealedPayload?>? {
        val plain = decryptText(conversationId, epoch, sealed) ?: return null
        if (!plain.startsWith(TEXT_V2)) return plain to null
        return try {
            val payload = gson.fromJson(plain.substring(TEXT_V2.length), SealedPayload::class.java)
            if (payload == null) null else payload.text to payload
        } catch (e: Exception) {
            Log.w(TAG, "Unreadable text payload in chat $conversationId", e)
            null
        }
    }

    private fun stamp(payload: SealedPayload): SealedPayload = payload.copy(
        senderId = SessionManager.currentUserId,
        mid = payload.mid.ifBlank { UUID.randomUUID().toString() }
    )

    /** Opens a sealed payload, or returns null if it can't be read on this phone. */
    fun openPayload(conversationId: Int, epoch: Int, sealed: String): SealedPayload? =
        decryptText(conversationId, epoch, sealed)?.let {
            try {
                gson.fromJson(it, SealedPayload::class.java)
            } catch (e: Exception) {
                Log.w(TAG, "Unreadable payload in chat $conversationId", e)
                null
            }
        }

    /**
     * Encrypts a file (photo, voice note, document) with a fresh key of its own.
     * Returns the ciphertext to upload and the base64 key, which travels inside the sealed payload.
     */
    fun encryptBlob(plain: ByteArray): Pair<ByteArray, String> {
        val key = random(KEY_BYTES)
        val iv = random(IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(BLOB_AAD)
        return (iv + cipher.doFinal(plain)) to b64(key)
    }

    /** Reverses [encryptBlob]. Throws if the file was altered or the key is wrong. */
    fun decryptBlob(blob: ByteArray, keyB64: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(unb64(keyB64), "AES"), GCMParameterSpec(TAG_BITS, blob.copyOfRange(0, IV_BYTES)))
        cipher.updateAAD(BLOB_AAD)
        return cipher.doFinal(blob.copyOfRange(IV_BYTES, blob.size))
    }

    /** Decrypts a message, or returns null if this phone doesn't hold the key or the message was altered. */
    fun decryptText(conversationId: Int, epoch: Int, ciphertext: String): String? {
        return try {
            val key = loadChatKey(conversationId, epoch) ?: return null
            val raw = unb64(ciphertext)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, raw.copyOfRange(0, IV_BYTES)))
            cipher.updateAAD(messageAad(conversationId, epoch))
            String(cipher.doFinal(raw.copyOfRange(IV_BYTES, raw.size)), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Could not decrypt a message in chat $conversationId", e)
            null
        }
    }

    // ------------------------------------------------------------------ key backup

    private data class BackupKey(
        @SerializedName("conversation_id") val conversationId: Int,
        val epoch: Int,
        val key: String
    )

    private data class BackupBundle(
        val v: Int = 1,
        @SerializedName("device_id") val deviceId: String = "",
        val identity: String = "",
        val keys: List<BackupKey> = emptyList()
    )

    /** Whether the server holds a key backup for this account. */
    suspend fun serverHasBackup(): Boolean {
        return try {
            ApiClient.service.getKeyBackup().isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not check for a key backup", e)
            false
        }
    }

    /** Uploads the keys, sealed with a key derived from [pin]. The server cannot open the backup. */
    suspend fun createBackup(pin: String): Boolean {
        require(pin.length >= MIN_PIN_LENGTH) { "PIN must be at least $MIN_PIN_LENGTH characters" }
        val bundle = BackupBundle(
            deviceId = deviceId(),
            identity = b64(ensureIdentity()),
            keys = prefs().getStringSet("chat_index", emptySet()).orEmpty().mapNotNull { entry ->
                val (conversation, epoch) = entry.split(":").let { it[0].toInt() to it[1].toInt() }
                loadChatKey(conversation, epoch)?.let { BackupKey(conversation, epoch, b64(it)) }
            }
        )
        val plain = gson.toJson(bundle).toByteArray(Charsets.UTF_8)
        val (salt, blob) = withContext(Dispatchers.Default) {
            val salt = random(SALT_BYTES)
            val kek = pbkdf2(pin, salt, PBKDF2_ITERATIONS)
            val iv = random(IV_BYTES)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD("backup|v1".toByteArray(Charsets.UTF_8))
            salt to b64(iv + cipher.doFinal(plain))
        }
        return try {
            val response = ApiClient.service.putKeyBackup(E2eeBackupUpload(b64(salt), PBKDF2_ITERATIONS, blob))
            if (response.isSuccessful) {
                // Kept sealed on this phone, so chats started later are added to the backup by themselves.
                prefs().edit().putString(BACKUP_SECRET, sealLocal(pin.toByteArray(Charsets.UTF_8))).apply()
            }
            response.isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Key backup upload failed", e)
            false
        }
    }

    /** True when this phone keeps its key backup up to date by itself. */
    fun hasAutoBackup(): Boolean = prefs().contains(BACKUP_SECRET)

    private val backupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var backupJob: Job? = null

    /** Updates the server backup a little after new chat keys arrive (several keys, one upload). */
    private fun scheduleAutoBackup() {
        if (!prefs().contains(BACKUP_SECRET)) return
        synchronized(this) {
            backupJob?.cancel()
            backupJob = backupScope.launch {
                delay(AUTO_BACKUP_DELAY_MS)
                val secret = prefs().getString(BACKUP_SECRET, null)?.let {
                    try {
                        String(openLocal(it), Charsets.UTF_8)
                    } catch (e: Exception) {
                        null
                    }
                } ?: return@launch
                if (!createBackup(secret)) Log.w(TAG, "Automatic key backup failed; it is tried again with the next key")
            }
        }
    }

    /**
     * A new recovery key: 32 random bytes written as 52 letters and digits in groups of 4.
     * It is far stronger than a PIN; the user writes it down or saves it in a password manager.
     */
    fun newRecoveryKey(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val bytes = random(32)
        val out = StringBuilder()
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                out.append(alphabet[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) out.append(alphabet[(buffer shl (5 - bits)) and 31])
        return out.chunked(4).joinToString("-")
    }

    /** How a recovery key is compared: capitals, no spaces or dashes. */
    fun normaliseRecoveryKey(text: String): String = text.uppercase().filter { it.isLetterOrDigit() }

    /** Restores the identity and chat keys from the server backup. A wrong PIN is reported, not guessed around. */
    suspend fun restoreBackup(pin: String): RestoreResult {
        val backup = try {
            ApiClient.service.getKeyBackup().body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not fetch the key backup", e)
            return RestoreResult.FAILED
        } ?: return RestoreResult.NO_BACKUP

        val candidates = listOf(pin, normaliseRecoveryKey(pin).chunked(4).joinToString("-")).distinct()
        var bundle: BackupBundle? = null
        var usedSecret = pin
        for (candidate in candidates) {
            bundle = openBackup(backup, candidate)
            if (bundle != null) {
                usedSecret = candidate
                break
            }
        }
        val opened = bundle ?: return RestoreResult.WRONG_PIN

        if (opened.identity.isBlank() || opened.deviceId.isBlank()) return RestoreResult.FAILED
        prefs().edit()
            .putString("device_id", opened.deviceId)
            .putString("identity", sealLocal(unb64(opened.identity)))
            .putString(BACKUP_SECRET, sealLocal(usedSecret.toByteArray(Charsets.UTF_8)))
            .apply()
        opened.keys.forEach { storeChatKey(it.conversationId, it.epoch, unb64(it.key)) }
        registerDevice()
        return RestoreResult.RESTORED
    }

    private suspend fun openBackup(backup: com.example.commonground.data.remote.model.E2eeBackup, pin: String): BackupBundle? {
        return withContext(Dispatchers.Default) {
            try {
                val raw = unb64(backup.blob)
                val kek = pbkdf2(pin, unb64(backup.salt), backup.iterations)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(TAG_BITS, raw.copyOfRange(0, IV_BYTES)))
                cipher.updateAAD("backup|v1".toByteArray(Charsets.UTF_8))
                gson.fromJson(String(cipher.doFinal(raw.copyOfRange(IV_BYTES, raw.size)), Charsets.UTF_8), BackupBundle::class.java)
            } catch (e: javax.crypto.AEADBadTagException) {
                null
            } catch (e: Exception) {
                Log.w(TAG, "Key backup could not be read", e)
                null
            }
        }
    }

    /** PBKDF2-HMAC-SHA256 for one 32-byte block. */
    private fun pbkdf2(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(pin.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        var block = mac.doFinal()
        val result = block.copyOf()
        repeat(iterations - 1) {
            block = mac.doFinal(block)
            for (i in result.indices) result[i] = (result[i].toInt() xor block[i].toInt()).toByte()
        }
        return result
    }

    // ------------------------------------------------------------------ helpers

    private fun random(size: Int) = ByteArray(size).also { secureRandom.nextBytes(it) }

    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun unb64(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)
}
