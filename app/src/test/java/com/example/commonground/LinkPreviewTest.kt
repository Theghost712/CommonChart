package com.example.commonground

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Link previews: finding the link, reading the page, and refusing private addresses. */
class LinkPreviewTest {

    @Test fun firstLinkTrimsTrailingPunctuation() {
        assertEquals("https://example.com/a", firstLinkIn("see https://example.com/a."))
        assertEquals("http://x.org", firstLinkIn("(http://x.org), and more https://y.org"))
        assertNull(firstLinkIn("no link here"))
    }

    @Test fun openGraphFieldsAreRead() {
        val html = """
            <html><head>
            <meta property="og:title" content="Fresh &amp; Co">
            <meta content="A shop &quot;nearby&quot;" name="description">
            <meta property="og:image" content="/img/cover.png">
            <meta property="og:site_name" content="Shop">
            <title>Ignored</title></head></html>
        """.trimIndent()
        val p = parsePreview("https://shop.example/home", html)
        assertEquals("Fresh & Co", p.title)
        assertEquals("A shop \"nearby\"", p.description)
        assertEquals("https://shop.example/img/cover.png", p.imageUrl)
        assertEquals("Shop", p.siteName)
    }

    @Test fun plainPagesFallBackToTitleAndHost() {
        val p = parsePreview("https://www.news.example/x", "<title> Morning  news </title>")
        assertEquals("Morning news", p.title)
        assertEquals("news.example", p.siteName)
        assertNull(p.description)
    }

    @Test fun localAddressesAreRefused() {
        assertTrue(isPrivateHost("localhost"))
        assertTrue(isPrivateHost("127.0.0.1"))
        assertTrue(isPrivateHost("192.168.1.1"))
        assertTrue(isPrivateHost("10.0.0.5"))
        assertTrue(isPrivateHost("router.local"))
        assertFalse(isPrivateHost("8.8.8.8"))
    }
}
