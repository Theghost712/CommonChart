package com.example.commonground

import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.common.model.DownloadConditions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device translation between Swahili and English. The text never leaves the phone: ML Kit
 * identifies the language, then translates with a model that is downloaded once (Wi-Fi only).
 */
object MessageTranslator {

    sealed interface Result {
        data class Done(val text: String) : Result
        /** The language is neither Swahili nor English, or could not be told apart. */
        data object Unsupported : Result
        data object Failed : Result
    }

    private const val MEMO_SIZE = 200

    /** Translations already done this session, keyed by the original text. */
    private val memo = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MEMO_SIZE
    }

    private val translators = HashMap<Pair<String, String>, Translator>()
    private val identifier: LanguageIdentifier by lazy { LanguageIdentification.getClient() }

    /** Swahili to English and English to Swahili. Anything else is not offered. */
    internal fun targetFor(sourceCode: String): String? = when (sourceCode) {
        "sw" -> TranslateLanguage.ENGLISH
        "en" -> TranslateLanguage.SWAHILI
        else -> null
    }

    suspend fun translate(text: String): Result {
        memo[text]?.let { return Result.Done(it) }
        return try {
            val source = identifier.identifyLanguage(text).await()
            val target = targetFor(source) ?: return Result.Unsupported
            val translator = translatorFor(source, target)
            translator.downloadModelIfNeeded(DownloadConditions.Builder().requireWifi().build()).await()
            val translated = translator.translate(text).await()
            memo[text] = translated
            Result.Done(translated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Failed
        }
    }

    private fun translatorFor(source: String, target: String): Translator = synchronized(translators) {
        translators.getOrPut(source to target) {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(source)
                    .setTargetLanguage(target)
                    .build()
            )
        }
    }
}

/** Waits for a Google Play Services task without adding the kotlinx play-services artifact. */
private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
}
