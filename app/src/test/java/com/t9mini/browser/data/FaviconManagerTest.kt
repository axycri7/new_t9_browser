package com.t9mini.browser.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FaviconManagerTest {

    @Test
    fun deduplicatesUrlsToNormalizedHostKey() {
        assertEquals("github.com", FaviconManager.normalizeHost("https://www.github.com/user/repo"))
        assertEquals("github.com", FaviconManager.normalizeHost("https://github.com/issues?q=1"))
        assertEquals("en.m.wikipedia.org", FaviconManager.normalizeHost("https://en.m.wikipedia.org/wiki/Opera_Mini"))
        assertNull(FaviconManager.normalizeHost("t9mini://speeddial"))
        assertNull(FaviconManager.normalizeHost("about:blank"))
        assertNull(FaviconManager.normalizeHost("data:image/png;base64,AAAA"))
    }

    @Test
    fun calculatesPowerOfTwoDownsampleFactor() {
        assertEquals(1, FaviconManager.calculateInSampleSize(16, 16, 32))
        assertEquals(1, FaviconManager.calculateInSampleSize(32, 32, 32))
        assertEquals(2, FaviconManager.calculateInSampleSize(64, 64, 32))
        assertEquals(4, FaviconManager.calculateInSampleSize(192, 192, 32))
        assertEquals(16, FaviconManager.calculateInSampleSize(512, 512, 32))
    }

    @Test
    fun hashesHostsDeterministicallyForDiskFilenames() {
        val h1 = FaviconManager.hashKey("github.com")
        val h2 = FaviconManager.hashKey("github.com")
        val h3 = FaviconManager.hashKey("bing.com")
        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
        assertEquals(24, h1.length)
    }
}
