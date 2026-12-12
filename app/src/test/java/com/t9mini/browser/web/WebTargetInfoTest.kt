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
        assertEquals(1, info.rectsCss.size)
    }

    @Test
    fun parsesMultiLineClientRectsForWrappedLinks() {
        val raw = """{"found":true,"kind":"link","href":"https://en.wikipedia.org/wiki/Help","text":"anyone can edit","imgSrc":"","left":10,"top":50,"right":200,"bottom":90,"cx":45,"cy":80,"rects":[[140,50,200,68],[10,72,80,90]]}"""
        val info = WebTargetInfo.parseFromJs(raw)
        assertNotNull(info)
        assertEquals(2, info!!.rectsCss.size)
        assertEquals(CssRect(140f, 50f, 200f, 68f), info.rectsCss[0])
        assertEquals(CssRect(10f, 72f, 80f, 90f), info.rectsCss[1])
    }
}
