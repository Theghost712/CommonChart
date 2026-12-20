package com.example.commonground

import com.google.mlkit.nl.translate.TranslateLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranslateTest {

    @Test fun swahiliIsTranslatedIntoEnglish() {
        assertEquals(TranslateLanguage.ENGLISH, MessageTranslator.targetFor("sw"))
    }

    @Test fun englishIsTranslatedIntoSwahili() {
        assertEquals(TranslateLanguage.SWAHILI, MessageTranslator.targetFor("en"))
    }

    @Test fun otherLanguagesAreNotOffered() {
        assertNull(MessageTranslator.targetFor("fr"))
        assertNull(MessageTranslator.targetFor("und"))
    }
}
