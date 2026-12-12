package com.t9mini.browser.device

import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Extension point for OEM-specific hardware keycodes that are not part of standard AOSP KeyEvent.
 * Implementations live under `com.t9mini.browser.device.oem` and only activate on matching hardware.
 */
interface OemKeyMapper {
    val oem: DeviceProfile.OemProfile
    fun mapKeyCode(keyCode: Int): LogicalKey?
}
