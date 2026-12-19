package com.example.commonground.data.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Seals small secrets (the sign-in session, cached messages) with an AES-256-GCM key that lives
 * in the Android Keystore and can't be copied off the phone. Each [alias] is its own key.
 *
 * Sealed text is "base64(iv || ciphertext)". [open] returns null when the text can't be opened,
 * for example after the app's data was restored onto another phone, so callers can start fresh.
 */
class SecureBox(private val alias: String) {

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun sealBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.iv + cipher.doFinal(plain)
    }

    fun openBytes(sealed: ByteArray): ByteArray? = try {
        if (sealed.size <= IV_BYTES) {
            null
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, sealed.copyOfRange(0, IV_BYTES)))
            cipher.doFinal(sealed.copyOfRange(IV_BYTES, sealed.size))
        }
    } catch (e: Exception) {
        null
    }

    fun seal(plain: String): String =
        Base64.encodeToString(sealBytes(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

    fun open(sealed: String): String? = try {
        openBytes(Base64.decode(sealed, Base64.NO_WRAP))?.toString(Charsets.UTF_8)
    } catch (e: IllegalArgumentException) {
        null
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
