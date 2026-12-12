package com.t9mini.browser.device

import com.t9mini.browser.data.BottomBarMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {

    @Test
    fun detectsOemProfiles() {
        assertEquals(DeviceProfile.OemProfile.SONIM, DeviceProfile.detect("Sonimtech", "SONIM"))
        assertEquals(DeviceProfile.OemProfile.SONIM, DeviceProfile.detect("Sonim", "Sonim"))
        assertEquals(DeviceProfile.OemProfile.GENERIC, DeviceProfile.detect("KYOCERA", "KYOCERA"))
        assertEquals(DeviceProfile.OemProfile.GENERIC, DeviceProfile.detect("Google", "google"))
    }

    @Test
    fun exposesSonimNativeModeOnlyOnSonimHardware() {
        val sonimModes = SoftkeyBarAdapterFactory.availableModes(DeviceProfile.OemProfile.SONIM)
        assertTrue(sonimModes.contains(BottomBarMode.SONIM_NATIVE))
        assertEquals(BottomBarMode.SONIM_NATIVE, SoftkeyBarAdapterFactory.defaultMode(DeviceProfile.OemProfile.SONIM))

        val genericModes = SoftkeyBarAdapterFactory.availableModes(DeviceProfile.OemProfile.GENERIC)
        assertFalse(genericModes.contains(BottomBarMode.SONIM_NATIVE))
        assertEquals(BottomBarMode.STANDARD, SoftkeyBarAdapterFactory.defaultMode(DeviceProfile.OemProfile.GENERIC))
    }

    @Test
    fun reportsDedicatedCenterSoftkeyCapabilityOnlyForThreeSoftkeyOems() {
        assertTrue(DeviceProfile.hasDedicatedCenterSoftkey(DeviceProfile.OemProfile.SONIM))
        assertFalse(DeviceProfile.hasDedicatedCenterSoftkey(DeviceProfile.OemProfile.GENERIC))
    }
}
