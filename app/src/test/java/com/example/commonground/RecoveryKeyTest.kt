package com.example.commonground

import com.example.commonground.e2ee.E2ee
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The written-down recovery key: its shape, randomness, and how it is normalised for comparison. */
class RecoveryKeyTest {

    // Thirteen groups of four from the no-ambiguous-characters alphabet, dash-separated.
    private val shape = Regex("^[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){12}$")

    @Test fun newKeyHasTheExpectedShape() {
        repeat(100) {
            val key = E2ee.newRecoveryKey()
            assertTrue("key=$key", shape.matches(key))
        }
    }

    @Test fun keysAreDifferentEachTime() {
        val keys = (1..100).map { E2ee.newRecoveryKey() }.toSet()
        // Random 256-bit keys should essentially never collide.
        assertEquals(100, keys.size)
    }

    @Test fun normalisingDropsDashesAndUppercases() {
        val key = E2ee.newRecoveryKey()
        val normalised = E2ee.normaliseRecoveryKey(key.lowercase())
        assertEquals(52, normalised.length)
        assertTrue(normalised.none { it == '-' })
        assertEquals(key.replace("-", ""), normalised)
    }

    @Test fun normalisingIsForgivingOfSpacingAndCase() {
        val key = E2ee.newRecoveryKey()
        val messy = " " + key.lowercase().replace("-", "   ") + " "
        assertEquals(E2ee.normaliseRecoveryKey(key), E2ee.normaliseRecoveryKey(messy))
    }

    @Test fun differentKeysNormaliseDifferently() {
        assertNotEquals(
            E2ee.normaliseRecoveryKey(E2ee.newRecoveryKey()),
            E2ee.normaliseRecoveryKey(E2ee.newRecoveryKey())
        )
    }
}
