package com.t9mini.browser.input

import android.os.SystemClock
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Pure-Kotlin anti-mispress guards for physical T9 keypads:
 * 1. [SameKeyGuard]: blocks accidental double-taps of the exact key that just opened an overlay
 *    (e.g. pressing '1' to open Context Menu won't accidentally execute item '1. Open in New Tab').
 * 2. [TwoStepConfirmGuard]: arms destructive actions (Clear History / Delete Bookmark) on the
 *    first press and requires a second press on the same target within the timeout window.
 */
class SameKeyGuard(
    private val windowMs: Long = 240L,
    private val nowMs: () -> Long = { SystemClock.uptimeMillis() }
) {
    private var guardedKey: LogicalKey? = null
    private var armedAtMs: Long = -10_000L

    fun arm(triggerKey: LogicalKey?) {
        guardedKey = triggerKey
        armedAtMs = nowMs()
    }

    fun clear() {
        guardedKey = null
        armedAtMs = -10_000L
    }

    fun shouldIgnore(key: LogicalKey): Boolean {
        val g = guardedKey ?: return false
        if (key != g) return false
        return (nowMs() - armedAtMs) in 0..windowMs
    }
}

class TwoStepConfirmGuard(
    private val timeoutMs: Long = 2500L,
    private val nowMs: () -> Long = { SystemClock.uptimeMillis() }
) {
    enum class State { ARMED, CONFIRMED }

    private var armedTargetId: String? = null
    private var armedAtMs: Long = -10_000L

    fun isArmedFor(targetId: String): Boolean =
        armedTargetId == targetId && (nowMs() - armedAtMs) in 0..timeoutMs

    fun reset() {
        armedTargetId = null
        armedAtMs = -10_000L
    }

    fun press(targetId: String): State {
        val now = nowMs()
        return if (armedTargetId == targetId && (now - armedAtMs) in 0..timeoutMs) {
            reset()
            State.CONFIRMED
        } else {
            armedTargetId = targetId
            armedAtMs = now
            State.ARMED
        }
    }
}
