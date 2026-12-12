package com.t9mini.browser.input

import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionGuardTest {

    @Test
    fun sameKeyGuardBlocksImmediateDuplicatePressOnlyForTriggerKey() {
        var clock = 1000L
        val guard = SameKeyGuard(windowMs = 240L, nowMs = { clock })

        guard.arm(LogicalKey.DIGIT_1)
        clock += 50L
        assertTrue(guard.shouldIgnore(LogicalKey.DIGIT_1))
        assertFalse(guard.shouldIgnore(LogicalKey.DIGIT_2))
        assertFalse(guard.shouldIgnore(LogicalKey.DOWN))

        clock += 250L
        assertFalse(guard.shouldIgnore(LogicalKey.DIGIT_1))
    }

    @Test
    fun twoStepConfirmGuardRequiresSecondPressOnSameTargetWithinWindow() {
        var clock = 5000L
        val guard = TwoStepConfirmGuard(timeoutMs = 2500L, nowMs = { clock })

        assertEquals(TwoStepConfirmGuard.State.ARMED, guard.press("bm_1"))
        assertTrue(guard.isArmedFor("bm_1"))

        // Moving to another row re-arms instead of confirming
        clock += 500L
        assertEquals(TwoStepConfirmGuard.State.ARMED, guard.press("bm_2"))
        assertFalse(guard.isArmedFor("bm_1"))
        assertTrue(guard.isArmedFor("bm_2"))

        // Second press on same target within timeout confirms
        clock += 800L
        assertEquals(TwoStepConfirmGuard.State.CONFIRMED, guard.press("bm_2"))
        assertFalse(guard.isArmedFor("bm_2"))

        // Timeout resets armed state
        assertEquals(TwoStepConfirmGuard.State.ARMED, guard.press("history_clear"))
        clock += 3000L
        assertFalse(guard.isArmedFor("history_clear"))
        assertEquals(TwoStepConfirmGuard.State.ARMED, guard.press("history_clear"))
    }
}
