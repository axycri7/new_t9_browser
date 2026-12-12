package com.t9mini.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UiMetricsTest {

    @Test
    fun dpToPx_preservesMinimumOnePixelOnLdpi() {
        // 120dpi -> density 0.75: 1dp must not truncate to 0px
        assertEquals(1, UiMetrics.dpToPx(1, 0.75f))
        assertEquals(2, UiMetrics.dpToPx(2, 0.75f))
        assertEquals(0, UiMetrics.dpToPx(0, 0.75f))
        assertEquals(-1, UiMetrics.dpToPx(-1, 0.75f))
    }

    @Test
    fun dpToPx_roundsAccuratelyOnMdpiAndHighDpi() {
        assertEquals(1, UiMetrics.dpToPx(1, 1.0f))
        assertEquals(28, UiMetrics.dpToPx(28, 1.0f))
        assertEquals(2, UiMetrics.dpToPx(1, 2.13f))
        assertEquals(60, UiMetrics.dpToPx(28, 2.13f))
        assertEquals(4, UiMetrics.dpToPx(2.5f, 1.5f))
    }
}
