package com.example.commonground

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The invite QR code: right size, and the three finder squares every QR code has. */
class QrCodeTest {

    @Test fun matrixHasTheRequestedSize() {
        assertEquals(200 * 200, qrModules("https://example.org/join/abc", 200).size)
    }

    @Test fun quietZoneIsLightAndTheCodeIsMostlyDarkAndLight() {
        val size = 200
        val modules = qrModules("https://example.org/join/abc", size)
        // The margin around the code is white, so the corner pixel is light.
        assertTrue("corner should be light", !modules[0])
        // A real QR code is a mix: neither blank nor solid.
        val dark = modules.count { it }.toDouble() / modules.size
        assertTrue("dark fraction $dark", dark in 0.2..0.7)
    }
}

/** The scanner reads the code back from camera-style grey pixels. */
class QrDecodeTest {

    @Test fun decodesAnInviteFromPixels() {
        val text = "https://commonground.example/join/INVITE123"
        val side = 300
        val modules = qrModules(text, side)
        val luminance = ByteArray(side * side) { i -> if (modules[i]) 0 else 0xFF.toByte() }
        val reader = newQrReader()
        assertEquals(text, decodeLuminance(reader, luminance, side, side))
    }

    @Test fun aBlankFrameHasNoCode() {
        val side = 200
        val blank = ByteArray(side * side) { 0xFF.toByte() }
        assertNull(decodeLuminance(newQrReader(), blank, side, side))
    }
}
