package com.t9mini.browser.util

import com.t9mini.browser.data.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlNormalizerTest {

    @Test
    fun normalizesBareDomainsAndSchemes() {
        val bare = UrlNormalizer.normalizeDetailed("example.com")
        assertEquals("https://example.com", bare.url)
        assertTrue(bare.autoUpgradedHttps)

        assertEquals("https://en.m.wikipedia.org/wiki/T9", UrlNormalizer.normalize("en.m.wikipedia.org/wiki/T9"))
        assertEquals("https://example.com?q=1#top", UrlNormalizer.normalize("example.com?q=1#top"))

        val explicitHttp = UrlNormalizer.normalizeDetailed("http://frogfind.com/")
        assertEquals("http://frogfind.com/", explicitHttp.url)
        assertFalse(explicitHttp.autoUpgradedHttps)

        val explicitHttps = UrlNormalizer.normalizeDetailed("https://bank.example.com")
        assertEquals("https://bank.example.com", explicitHttps.url)
        assertFalse(explicitHttps.autoUpgradedHttps)

        assertEquals("http://192.168.1.1:8080/status", UrlNormalizer.normalize("192.168.1.1:8080/status"))
        assertEquals("http://localhost:3000", UrlNormalizer.normalize("localhost:3000"))
    }

    @Test
    fun cleansT9AutoInsertedSpacesAroundDotsInDomains() {
        val spaced = UrlNormalizer.normalizeDetailed("cn. bing. com")
        assertEquals("https://cn.bing.com", spaced.url)
        assertTrue(spaced.autoUpgradedHttps)

        val explicitSpaced = UrlNormalizer.normalizeDetailed("https://cn. bing.com/search?q=1")
        assertEquals("https://cn.bing.com/search?q=1", explicitSpaced.url)
        assertFalse(explicitSpaced.autoUpgradedHttps)

        // Normal sentence with dot + words must still route to search, not domain
        val sentence = UrlNormalizer.normalizeDetailed("v1. 2 release notes", SearchEngine.BING)
        assertTrue(sentence.url.startsWith("https://www.bing.com/search?q="))
        assertFalse(sentence.autoUpgradedHttps)
    }

    @Test
    fun routesSearchQueriesToSelectedSearchEngine() {
        val ddg = UrlNormalizer.normalize("t9 browser java", SearchEngine.DDG_LITE)
        assertTrue(ddg.startsWith("https://lite.duckduckgo.com/lite/?q="))

        val bing = UrlNormalizer.normalize("t9 browser", SearchEngine.BING)
        assertEquals("https://www.bing.com/search?q=t9+browser", bing)

        val baidu = UrlNormalizer.normalize("功能机浏览器", SearchEngine.BAIDU)
        assertTrue(baidu.startsWith("https://m.baidu.com/s?word="))
    }

    @Test
    fun emptyInputReturnsSpeedDial() {
        assertEquals(UrlNormalizer.SPEED_DIAL_URL, UrlNormalizer.normalize("   "))
        assertEquals("Speed Dial", UrlNormalizer.displayHost(UrlNormalizer.SPEED_DIAL_URL))
    }
}
