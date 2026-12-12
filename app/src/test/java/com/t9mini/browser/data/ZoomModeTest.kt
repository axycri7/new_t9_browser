package com.t9mini.browser.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomModeTest {

    @Test
    fun parsesZoomModeWithTextDefault() {
        assertEquals(ZoomMode.TEXT, ZoomMode.fromCode("text"))
        assertEquals(ZoomMode.PAGE, ZoomMode.fromCode("page"))
        assertEquals(ZoomMode.TEXT, ZoomMode.fromCode(null))
        assertEquals(ZoomMode.TEXT, ZoomMode.fromCode("unknown"))
    }

    @Test
    fun cyclesZoomStepsCleanly() {
        assertEquals(85, ZoomMode.nextZoomPercent(75))
        assertEquals(100, ZoomMode.nextZoomPercent(85))
        assertEquals(120, ZoomMode.nextZoomPercent(100))
        assertEquals(140, ZoomMode.nextZoomPercent(120))
        assertEquals(75, ZoomMode.nextZoomPercent(140))
        // Non-step value advances to next higher preset or wraps
        assertEquals(100, ZoomMode.nextZoomPercent(90))
        assertEquals(75, ZoomMode.nextZoomPercent(150))
    }
}
