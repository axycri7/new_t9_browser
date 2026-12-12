package com.t9mini.browser.data

import com.t9mini.browser.ui.UiTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadAndTypographyTest {

    @Test
    fun sanitizesFilenamesAndAppendsFallbackExtension() {
        assertEquals("photo_1.jpg", DownloadHelper.sanitizeFileName("photo 1.jpg", "jpg"))
        assertEquals("report_2026.pdf", DownloadHelper.sanitizeFileName("a/b:report*2026.pdf", "bin").substringAfter("a_b_"))
        assertEquals("image_no_ext.png", DownloadHelper.sanitizeFileName("image_no_ext", "png"))
        assertTrue(DownloadHelper.sanitizeFileName("   ", "jpg").endsWith(".jpg"))
    }

    @Test
    fun detectsCjkScriptsAccurately() {
        assertTrue(UiTypography.containsCjk("微软必应"))
        assertTrue(UiTypography.containsCjk("日本語テスト"))
        assertTrue(UiTypography.containsCjk("한국어"))
        assertFalse(UiTypography.containsCjk("Hacker News"))
        assertFalse(UiTypography.containsCjk("Speed Dial"))
    }
}
