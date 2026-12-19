package com.example.commonground

import com.example.commonground.e2ee.ProgressRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The upload progress wrapper reports fractions that rise to exactly 1 and keep the bytes intact. */
class ProgressRequestBodyTest {

    @Test fun reportsProgressAndWritesEveryByte() {
        val data = ByteArray(10_000) { (it % 251).toByte() }
        val seen = mutableListOf<Float>()
        val body = ProgressRequestBody(data.toRequestBody("application/octet-stream".toMediaType())) { seen += it }

        val out = Buffer()
        body.writeTo(out)

        assertTrue("several updates, got ${seen.size}", seen.size > 1)
        assertTrue(seen.zipWithNext().all { (a, b) -> a <= b })
        assertEquals(1f, seen.last(), 0f)
        assertEquals(data.toList(), out.readByteArray().toList())
    }
}
