package com.t9mini.browser.util

import android.content.Intent
import com.t9mini.browser.data.SearchEngine
import com.t9mini.browser.util.IncomingIntentParser.IncomingTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingIntentParserTest {

    @Test
    fun routesCustomTabWhenSessionExtraPresent() {
        val result = IncomingIntentParser.parse(
            action = Intent.ACTION_VIEW,
            dataUrl = "https://accounts.google.com/o/oauth2/v2/auth?client_id=abc",
            hasCustomTabSession = true,
            searchQuery = null,
            sharedText = null
        )
        assertEquals(
            IncomingTarget.CustomTab("https://accounts.google.com/o/oauth2/v2/auth?client_id=abc"),
            result
        )
    }

    @Test
    fun routesRegularViewToBrowserUrl() {
        val result = IncomingIntentParser.parse(
            action = Intent.ACTION_VIEW,
            dataUrl = "https://example.com/hello",
            hasCustomTabSession = false,
            searchQuery = null,
            sharedText = null
        )
        assertEquals(
            IncomingTarget.BrowserUrl("https://example.com/hello", isExternal = true),
            result
        )
    }

    @Test
    fun ignoresNonHttpViewIntents() {
        val result = IncomingIntentParser.parse(
            action = Intent.ACTION_VIEW,
            dataUrl = "file:///sdcard/test.html",
            hasCustomTabSession = true,
            searchQuery = null,
            sharedText = null
        )
        assertEquals(IncomingTarget.None, result)
    }

    @Test
    fun handlesWebSearchAndShareIntents() {
        val search = IncomingIntentParser.parse(
            action = Intent.ACTION_WEB_SEARCH,
            dataUrl = null,
            hasCustomTabSession = false,
            searchQuery = "kotlin oauth2",
            sharedText = null,
            searchEngine = SearchEngine.DDG_LITE
        )
        assertEquals(
            IncomingTarget.BrowserUrl("https://lite.duckduckgo.com/lite/?q=kotlin+oauth2", isExternal = true),
            search
        )

        val sharedWithUrl = IncomingIntentParser.parse(
            action = Intent.ACTION_SEND,
            dataUrl = null,
            hasCustomTabSession = false,
            searchQuery = null,
            sharedText = "Check this out: https://example.com/docs/guide).",
            searchEngine = SearchEngine.DDG_LITE
        )
        assertEquals(
            IncomingTarget.BrowserUrl("https://example.com/docs/guide", isExternal = true),
            sharedWithUrl
        )

        assertNull(IncomingIntentParser.extractFirstHttpUrl("no url here"))
    }
}
