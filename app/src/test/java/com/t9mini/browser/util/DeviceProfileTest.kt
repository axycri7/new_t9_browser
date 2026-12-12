package com.t9mini.browser.util

import com.t9mini.browser.data.BottomBarMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {

    @Test
    fun detectsSonimDevicesCaseInsensitively() {
        assertTrue(DeviceProfile.isSonimDevice("Sonimtech", "SONIM"))
        assertTrue(DeviceProfile.isSonimDevice("Sonim", "Sonim"))
        assertTrue(DeviceProfile.isSonimDevice("unknown", "sonim_xp3"))
        assertFalse(DeviceProfile.isSonimDevice("KYOCERA", "KYOCERA"))
        assertFalse(DeviceProfile.isSonimDevice("Google", "google"))
    }

    @Test
    fun parsesBottomBarModeWithFallback() {
        assertEquals(BottomBarMode.SONIM_NATIVE, BottomBarMode.fromCode("sonim_native", BottomBarMode.STANDARD))
        assertEquals(BottomBarMode.COMPACT_IMMERSIVE, BottomBarMode.fromCode("compact_immersive", BottomBarMode.STANDARD))
        assertEquals(BottomBarMode.SONIM_NATIVE, BottomBarMode.fromCode(null, BottomBarMode.SONIM_NATIVE))
    }
}
