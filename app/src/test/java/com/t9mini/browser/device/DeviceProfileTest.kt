package com.t9mini.browser.device

import com.t9mini.browser.data.BottomBarMode
import com.t9mini.browser.data.NightMode
import com.t9mini.browser.ui.navigation.SoftkeySpec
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
    fun exposesOnlySingleBrandNativeOptionAlongsideHideAndStandard() {
        val sonimModes = SoftkeyBarAdapterFactory.availableModes(DeviceProfile.OemProfile.SONIM)
        assertEquals(
            listOf(BottomBarMode.OEM_NATIVE, BottomBarMode.COMPACT_IMMERSIVE, BottomBarMode.STANDARD),
            sonimModes
        )
        assertEquals(BottomBarMode.OEM_NATIVE, SoftkeyBarAdapterFactory.defaultMode(DeviceProfile.OemProfile.SONIM))
        assertEquals("Sonim Native", SoftkeyBarAdapterFactory.labelFor(BottomBarMode.OEM_NATIVE, DeviceProfile.OemProfile.SONIM))

        val genericModes = SoftkeyBarAdapterFactory.availableModes(DeviceProfile.OemProfile.GENERIC)
        assertEquals(listOf(BottomBarMode.COMPACT_IMMERSIVE, BottomBarMode.STANDARD), genericModes)
        assertFalse(genericModes.contains(BottomBarMode.OEM_NATIVE))
        assertEquals(BottomBarMode.STANDARD, SoftkeyBarAdapterFactory.defaultMode(DeviceProfile.OemProfile.GENERIC))

        // Legacy preference code migrates cleanly to OEM_NATIVE
        assertEquals(BottomBarMode.OEM_NATIVE, BottomBarMode.fromCode("sonim_native", BottomBarMode.STANDARD))
    }

    @Test
    fun reportsDedicatedCenterSoftkeyCapabilityOnlyForThreeSoftkeyOems() {
        assertTrue(DeviceProfile.hasDedicatedCenterSoftkey(DeviceProfile.OemProfile.SONIM))
        assertFalse(DeviceProfile.hasDedicatedCenterSoftkey(DeviceProfile.OemProfile.GENERIC))
    }

    @Test
    fun mapsSemanticSoftkeySpecToHardwareCenterSlotRole() {
        val tabsSpec = SoftkeySpec(left = "Close", okHint = "Open", centerShortcut = "New Tab", right = "Back")
        val settingsSpec = SoftkeySpec(okHint = "Toggle", right = "Done")

        assertEquals("Open", resolveCenterLabel(tabsSpec, DeviceProfile.CenterSlotRole.DPAD_OK_HINT))
        assertEquals("New Tab", resolveCenterLabel(tabsSpec, DeviceProfile.CenterSlotRole.DEDICATED_SHORTCUT))

        assertEquals("Toggle", resolveCenterLabel(settingsSpec, DeviceProfile.CenterSlotRole.DPAD_OK_HINT))
        assertEquals("", resolveCenterLabel(settingsSpec, DeviceProfile.CenterSlotRole.DEDICATED_SHORTCUT))
    }

    @Test
    fun cyclesNightModeThroughSystemOnOff() {
        assertEquals(NightMode.SYSTEM, NightMode.fromCode(null))
        assertEquals(NightMode.ON, NightMode.next(NightMode.SYSTEM))
        assertEquals(NightMode.OFF, NightMode.next(NightMode.ON))
        assertEquals(NightMode.SYSTEM, NightMode.next(NightMode.OFF))
    }
}
