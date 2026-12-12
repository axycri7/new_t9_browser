package com.t9mini.browser.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlNormalizerTest {

    @Test
    fun normalizesBareDomainsAndSchemes() {
        assertEquals("https://example.com", UrlNormalizer.normalize("example.com"))
        assertEquals("https://en.m.wikipedia.org/wiki/T9", UrlNormalizer.normalize("en.m.wikipedia.org/wiki/T9"))
        assertEquals("http://frogfind.com/", UrlNormalizer.normalize("http://frogfind.com/"))
        assertEquals("http://192.168.1.1:8080/status", UrlNormalizer.normalize("192.168.1.1:8080/status"))
        assertEquals("http://localhost:3000", UrlNormalizer.normalize("localhost:3000"))
    }

    @Test
    fun routesSearchQueriesToDuckDuckGoLite() {
        val result = UrlNormalizer.normalize("opera mini 8 java")
        assertTrue(result.startsWith("https://lite.duckduckgo.com/lite/?q="))
        assertTrue(result.contains("opera+mini+8+java"))
    }

    @Test
    fun emptyInputReturnsSpeedDial() {
        assertEquals(UrlNormalizer.SPEED_DIAL_URL, UrlNormalizer.normalize("   "))
        assertEquals("Speed Dial", UrlNormalizer.displayHost(UrlNormalizer.SPEED_DIAL_URL))
    }
}
