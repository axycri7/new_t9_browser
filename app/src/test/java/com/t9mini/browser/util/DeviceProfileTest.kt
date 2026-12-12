package com.t9mini.browser.util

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
}
