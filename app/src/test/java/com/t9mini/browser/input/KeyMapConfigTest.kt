package com.t9mini.browser.input

import android.view.KeyEvent
import com.t9mini.browser.device.oem.SonimKeyMapExtension
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyMapConfigTest {

    @Test
    fun mapsStandardAndroidAndGenericT9Softkeys() {
        assertEquals(LogicalKey.LEFT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_SOFT_LEFT, null))
        assertEquals(LogicalKey.LEFT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_MENU, null))
        assertEquals(LogicalKey.LEFT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_F1, null))

        assertEquals(LogicalKey.RIGHT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_SOFT_RIGHT, null))
        assertEquals(LogicalKey.RIGHT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_BACK, null))
        assertEquals(LogicalKey.RIGHT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_F2, null))

        assertEquals(LogicalKey.CENTER, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_DPAD_CENTER, null))
        assertEquals(LogicalKey.CENTER, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_ENTER, null))
    }

    @Test
    fun delegatesSonimMultifuncKeysOnlyWhenSonimExtensionActive() {
        var clock = 1000L
        val sonimExtension = SonimKeyMapExtension(
            dedupeWindowMs = 250L,
            nowMs = { clock },
            resolveCode = { name ->
                when (name) {
                    "KEYCODE_MULTIFUNC_LEFT" -> 317
                    "KEYCODE_MULTIFUNC_CENTER" -> 318
                    "KEYCODE_MULTIFUNC_RIGHT" -> 319
                    else -> KeyEvent.KEYCODE_UNKNOWN
                }
            }
        )

        // With Sonim OEM extension active
        assertEquals(LogicalKey.LEFT_SOFTKEY, KeyMapConfig.mapKeyCode(317, sonimExtension))
        // Synthetic KEYCODE_MENU injected ~40ms later by Sonim PhoneWindowManager is suppressed
        clock += 40L
        assertEquals(LogicalKey.CONSUME_NOOP, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_MENU, sonimExtension))
        // Standalone KEYCODE_MENU after window still works normally
        clock += 300L
        assertEquals(LogicalKey.LEFT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_MENU, sonimExtension))

        assertEquals(LogicalKey.CENTER_SOFTKEY, KeyMapConfig.mapKeyCode(318, sonimExtension))
        // Synthetic DPAD_CENTER injected immediately after MULTIFUNC_CENTER is absorbed
        clock += 40L
        assertEquals(LogicalKey.CONSUME_NOOP, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_DPAD_CENTER, sonimExtension))
        // Standalone physical D-pad OK after dedupe window still maps cleanly to LogicalKey.CENTER
        clock += 300L
        assertEquals(LogicalKey.CENTER, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_DPAD_CENTER, sonimExtension))

        assertEquals(LogicalKey.RIGHT_SOFTKEY, KeyMapConfig.mapKeyCode(319, sonimExtension))
        assertEquals(LogicalKey.OTHER, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_UNKNOWN, sonimExtension))

        // Without OEM extension (generic device)
        assertEquals(LogicalKey.OTHER, KeyMapConfig.mapKeyCode(317, null))
        assertEquals(LogicalKey.OTHER, KeyMapConfig.mapKeyCode(318, null))
        assertEquals(LogicalKey.OTHER, KeyMapConfig.mapKeyCode(319, null))
    }

    @Test
    fun extractsDigitValues() {
        assertEquals(0, KeyMapConfig.digitValue(LogicalKey.DIGIT_0))
        assertEquals(9, KeyMapConfig.digitValue(LogicalKey.DIGIT_9))
        assertEquals(-1, KeyMapConfig.digitValue(LogicalKey.POUND))
    }
}
