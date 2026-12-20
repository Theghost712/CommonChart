package com.example.commonground

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real on-device translation: needs the language model, which downloads over Wi-Fi the first time. */
@RunWith(AndroidJUnit4::class)
class TranslateDeviceTest {

    @Test
    fun swahiliSentenceComesBackInEnglish() = runBlocking {
        val result = MessageTranslator.translate("Habari yako, unaendeleaje leo?")
        assertTrue("expected a translation, got $result", result is MessageTranslator.Result.Done)
        val text = (result as MessageTranslator.Result.Done).text
        assertTrue("got: $text", text.isNotBlank() && text != "Habari yako, unaendeleaje leo?")
    }
}
