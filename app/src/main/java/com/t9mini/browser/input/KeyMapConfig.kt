package com.t9mini.browser.input

import android.view.KeyEvent
import com.t9mini.browser.device.DeviceProfile
import com.t9mini.browser.device.OemKeyMapper
import com.t9mini.browser.device.oem.SonimKeyMapExtension

/**
 * Maps standard Android D-Pad, T9 keypad, and softkey codes into generic browser actions.
 * Vendor-specific keycodes are NOT hardcoded here — they are delegated to matching
 * [OemKeyMapper] implementations under `com.t9mini.browser.device.oem`.
 */
object KeyMapConfig {

    enum class LogicalKey {
        LEFT_SOFTKEY,
        CENTER_SOFTKEY,
        RIGHT_SOFTKEY,
        CENTER,
        UP,
        DOWN,
        LEFT,
        RIGHT,
        POUND,
        STAR,
        DIGIT_0,
        DIGIT_1,
        DIGIT_2,
        DIGIT_3,
        DIGIT_4,
        DIGIT_5,
        DIGIT_6,
        DIGIT_7,
        DIGIT_8,
        DIGIT_9,
        CLEAR,
        CONSUME_NOOP,
        OTHER
    }

    private val registeredOemMappers: List<OemKeyMapper> by lazy {
        listOf(SonimKeyMapExtension())
    }

    private val activeOemMapper: OemKeyMapper? by lazy {
        val currentOem = DeviceProfile.detect()
        registeredOemMappers.firstOrNull { it.oem == currentOem }
    }

    fun mapKeyCode(keyCode: Int): LogicalKey = mapKeyCode(keyCode, activeOemMapper)

    internal fun mapKeyCode(keyCode: Int, oemMapper: OemKeyMapper?): LogicalKey {
        oemMapper?.mapKeyCode(keyCode)?.let { return it }
        return mapStandardKeyCode(keyCode)
    }

    private fun mapStandardKeyCode(keyCode: Int): LogicalKey = when (keyCode) {
        KeyEvent.KEYCODE_SOFT_LEFT,
        KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_F1 -> LogicalKey.LEFT_SOFTKEY

        KeyEvent.KEYCODE_SOFT_RIGHT,
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_F2,
        KeyEvent.KEYCODE_ESCAPE -> LogicalKey.RIGHT_SOFTKEY

        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> LogicalKey.CENTER

        KeyEvent.KEYCODE_DPAD_UP -> LogicalKey.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> LogicalKey.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> LogicalKey.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> LogicalKey.RIGHT

        KeyEvent.KEYCODE_POUND -> LogicalKey.POUND
        KeyEvent.KEYCODE_STAR -> LogicalKey.STAR

        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> LogicalKey.DIGIT_0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> LogicalKey.DIGIT_1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> LogicalKey.DIGIT_2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> LogicalKey.DIGIT_3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> LogicalKey.DIGIT_4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> LogicalKey.DIGIT_5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> LogicalKey.DIGIT_6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> LogicalKey.DIGIT_7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> LogicalKey.DIGIT_8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> LogicalKey.DIGIT_9

        KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_CLEAR -> LogicalKey.CLEAR
        else -> LogicalKey.OTHER
    }

    fun digitValue(key: LogicalKey): Int = when (key) {
        LogicalKey.DIGIT_0 -> 0
        LogicalKey.DIGIT_1 -> 1
        LogicalKey.DIGIT_2 -> 2
        LogicalKey.DIGIT_3 -> 3
        LogicalKey.DIGIT_4 -> 4
        LogicalKey.DIGIT_5 -> 5
        LogicalKey.DIGIT_6 -> 6
        LogicalKey.DIGIT_7 -> 7
        LogicalKey.DIGIT_8 -> 8
        LogicalKey.DIGIT_9 -> 9
        else -> -1
    }
}
