package com.t9mini.browser.web

import org.junit.Assert.assertEquals
import org.junit.Test

class UserAgentSanitizerTest {

    @Test
    fun stripsWvAndVersionTokensFromAndroidWebViewUa() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Pixel 7 Build/UP1A.231005.007; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/124.0.6367.82 Mobile Safari/537.36"
        val expected = "Mozilla/5.0 (Linux; Android 14; Pixel 7 Build/UP1A.231005.007) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.6367.82 Mobile Safari/537.36"
        assertEquals(expected, T9WebView.sanitizeMobileUserAgent(raw))
    }

    @Test
    fun keepsCleanChromeUaUnchanged() {
        val chrome = "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        assertEquals(chrome, T9WebView.sanitizeMobileUserAgent(chrome))
    }

    @Test
    fun handlesBlankUaSafely() {
        assertEquals("", T9WebView.sanitizeMobileUserAgent(""))
    }
}
