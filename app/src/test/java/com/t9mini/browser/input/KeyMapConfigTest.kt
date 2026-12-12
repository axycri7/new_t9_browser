package com.t9mini.browser.input

import android.view.KeyEvent
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyMapConfigTest {

    @Test
    fun mapsKeitaiAndSonimSoftkeys() {
        assertEquals(LogicalKey.LEFT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_SOFT_LEFT))
        assertEquals(LogicalKey.LEFT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_MENU))
        assertEquals(LogicalKey.LEFT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_F1))

        assertEquals(LogicalKey.RIGHT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_SOFT_RIGHT))
        assertEquals(LogicalKey.RIGHT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_BACK))
        assertEquals(LogicalKey.RIGHT_SOFTKEY, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_F2))

        assertEquals(LogicalKey.CENTER, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(LogicalKey.CENTER, KeyMapConfig.mapKeyCode(KeyEvent.KEYCODE_ENTER))
    }

    @Test
    fun extractsDigitValues() {
        assertEquals(0, KeyMapConfig.digitValue(LogicalKey.DIGIT_0))
        assertEquals(9, KeyMapConfig.digitValue(LogicalKey.DIGIT_9))
        assertEquals(-1, KeyMapConfig.digitValue(LogicalKey.POUND))
    }
}
