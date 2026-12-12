package com.t9mini.browser.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebTargetInfoTest {

    @Test
    fun parsesValidLinkAndImageMetadata() {
        val raw = """{"found":true,"kind":"link","href":"https://news.ycombinator.com/item?id=1","text":"Show HN","imgSrc":"https://example.com/a.png","left":10,"top":20,"right":120,"bottom":40,"cx":65,"cy":30}"""
        val info = WebTargetInfo.parseFromJs(raw)
        assertNotNull(info)
        assertEquals("link", info!!.kind)
        assertTrue(info.hasLink)
        assertTrue(info.hasImage)
        assertEquals("https://news.ycombinator.com/item?id=1", info.href)
        assertEquals("Show HN", info.text)
        assertEquals(65f, info.cxCss)
    }

    @Test
    fun returnsNullWhenNotFoundOrMalformed() {
        assertNull(WebTargetInfo.parseFromJs("""{"found":false,"kind":"none"}"""))
        assertNull(WebTargetInfo.parseFromJs("null"))
        assertNull(WebTargetInfo.parseFromJs("invalid json"))
    }

    @Test
    fun ignoresJavascriptAndEmptyHrefsForLinkActions() {
        val raw = """{"found":true,"kind":"button","href":"javascript:void(0)","text":"Submit","imgSrc":"","left":0,"top":0,"right":50,"bottom":20,"cx":25,"cy":10}"""
        val info = WebTargetInfo.parseFromJs(raw)
        assertNotNull(info)
        assertFalse(info!!.hasLink)
        assertFalse(info.hasImage)
    }
}
