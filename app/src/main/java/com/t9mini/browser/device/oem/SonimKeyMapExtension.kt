package com.t9mini.browser.device.oem

import android.os.SystemClock
import android.view.KeyEvent
import com.t9mini.browser.device.DeviceProfile
import com.t9mini.browser.device.OemKeyMapper
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * [OEM-SPECIFIC: Sonim XP3 / XP3plus / XP3 Plus 5G]
 *
 * 1. Sonim firmware maps the three physical softkeys beneath the screen to custom KeyEvent codes:
 *    `KEYCODE_MULTIFUNC_LEFT`, `KEYCODE_MULTIFUNC_CENTER`, and `KEYCODE_MULTIFUNC_RIGHT`.
 *    Because their integer values shift across Android versions (e.g. 317/318/319 on Android 14 X320),
 *    they are resolved dynamically via `KeyEvent.keyCodeFromString()`.
 *
 * 2. On key release, Sonim's PhoneWindowManager injects a synthetic legacy fallback key (e.g.
 *    `KEYCODE_MENU` ~35ms after `KEYCODE_MULTIFUNC_LEFT`) for apps unaware of MULTIFUNC codes.
 *    We absorb that synthetic mirror within a short dedupe window so a single press never double-fires,
 *    while preserving standalone standard keys (e.g. physical Back or external keyboard Menu).
 */
class SonimKeyMapExtension(
    private val dedupeWindowMs: Long = 250L,
    private val nowMs: () -> Long = { SystemClock.uptimeMillis() },
    private val resolveCode: (String) -> Int = { name ->
        runCatching { KeyEvent.keyCodeFromString(name) }
            .getOrDefault(KeyEvent.KEYCODE_UNKNOWN)
            .takeIf { it > 0 } ?: KeyEvent.KEYCODE_UNKNOWN
    }
) : OemKeyMapper {

    override val oem: DeviceProfile.OemProfile = DeviceProfile.OemProfile.SONIM

    private val leftCode: Int by lazy { resolveCode("KEYCODE_MULTIFUNC_LEFT") }
    private val centerCode: Int by lazy { resolveCode("KEYCODE_MULTIFUNC_CENTER") }
    private val rightCode: Int by lazy { resolveCode("KEYCODE_MULTIFUNC_RIGHT") }

    private var lastLeftMs: Long = -10_000L
    private var lastCenterMs: Long = -10_000L
    private var lastRightMs: Long = -10_000L

    override fun mapKeyCode(keyCode: Int): LogicalKey? {
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN) return null
        val now = nowMs()
        return when (keyCode) {
            leftCode -> {
                lastLeftMs = now
                LogicalKey.LEFT_SOFTKEY
            }
            centerCode -> {
                lastCenterMs = now
                LogicalKey.CENTER_SOFTKEY
            }
            rightCode -> {
                lastRightMs = now
                LogicalKey.RIGHT_SOFTKEY
            }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SOFT_LEFT -> {
                if (now - lastLeftMs in 0..dedupeWindowMs) LogicalKey.CONSUME_NOOP else null
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (now - lastCenterMs in 0..dedupeWindowMs) LogicalKey.CONSUME_NOOP else null
            }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_SOFT_RIGHT -> {
                if (now - lastRightMs in 0..dedupeWindowMs) LogicalKey.CONSUME_NOOP else null
            }
            else -> null
        }
    }
}
