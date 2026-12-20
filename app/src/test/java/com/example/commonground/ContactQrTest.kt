package com.example.commonground

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactQrTest {

    @Test fun ownCodeReadsBackToTheSameUsername() {
        assertEquals("amina_k", usernameFromContactQr(contactQrText("amina_k")))
    }

    @Test fun invitesAreNotMistakenForContacts() {
        assertNull(usernameFromContactQr("https://commonground.example/join/INVITE123"))
    }

    @Test fun rejectsUsernamesThatWouldBreakTheLink() {
        assertNull(usernameFromContactQr("commonground://user/ami na"))
        assertNull(usernameFromContactQr("commonground://user/"))
    }
}
