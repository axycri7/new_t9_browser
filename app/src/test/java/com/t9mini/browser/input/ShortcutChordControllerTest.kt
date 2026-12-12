package com.t9mini.browser.input

import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.input.ShortcutChordController.Action
import com.t9mini.browser.input.ShortcutChordController.Prefix
import com.t9mini.browser.input.ShortcutChordController.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortcutChordControllerTest {

    @Test
    fun poundDigitCombosTriggerExpectedActions() {
        var clock = 1000L
        val controller = ShortcutChordController(timeoutMs = 1500L, nowMs = { clock })

        assertEquals(Result.WaitingForSecondKey(Prefix.POUND), controller.onKeyDown(LogicalKey.POUND, false))
        assertTrue(controller.isWaiting())

        clock += 200L
        assertEquals(Result.Triggered(Action.OPEN_ADDRESS_BAR), controller.onKeyDown(LogicalKey.DIGIT_1, false))
        assertFalse(controller.isWaiting())

        assertEquals(Result.WaitingForSecondKey(Prefix.POUND), controller.onKeyDown(LogicalKey.POUND, false))
        assertEquals(Result.Triggered(Action.TOGGLE_NAV_MODE), controller.onKeyDown(LogicalKey.DIGIT_8, false))

        assertEquals(Result.WaitingForSecondKey(Prefix.POUND), controller.onKeyDown(LogicalKey.POUND, false))
        assertEquals(Result.Triggered(Action.TOGGLE_NIGHT_MODE), controller.onKeyDown(LogicalKey.DIGIT_9, false))
    }

    @Test
    fun starCombosOpenTabsFullscreenSwitchAndDownloads() {
        val controller = ShortcutChordController(timeoutMs = 1500L, nowMs = { 5000L })

        assertEquals(Result.WaitingForSecondKey(Prefix.STAR), controller.onKeyDown(LogicalKey.STAR, false))
        assertEquals(Result.Triggered(Action.OPEN_TABS), controller.onKeyDown(LogicalKey.POUND, false))

        assertEquals(Result.WaitingForSecondKey(Prefix.STAR), controller.onKeyDown(LogicalKey.STAR, false))
        assertEquals(Result.Triggered(Action.TOGGLE_FULLSCREEN), controller.onKeyDown(LogicalKey.STAR, false))

        assertEquals(Result.WaitingForSecondKey(Prefix.STAR), controller.onKeyDown(LogicalKey.STAR, false))
        assertEquals(Result.Triggered(Action.NEW_TAB), controller.onKeyDown(LogicalKey.DIGIT_1, false))

        assertEquals(Result.WaitingForSecondKey(Prefix.STAR), controller.onKeyDown(LogicalKey.STAR, false))
        assertEquals(Result.Triggered(Action.PREV_TAB), controller.onKeyDown(LogicalKey.DIGIT_4, false))

        assertEquals(Result.WaitingForSecondKey(Prefix.STAR), controller.onKeyDown(LogicalKey.STAR, false))
        assertEquals(Result.Triggered(Action.NEXT_TAB), controller.onKeyDown(LogicalKey.DIGIT_6, false))

        assertEquals(Result.WaitingForSecondKey(Prefix.STAR), controller.onKeyDown(LogicalKey.STAR, false))
        assertEquals(Result.Triggered(Action.OPEN_DOWNLOADS), controller.onKeyDown(LogicalKey.DIGIT_8, false))
    }

    @Test
    fun chordExpiresAfterTimeout() {
        var clock = 1000L
        val controller = ShortcutChordController(timeoutMs = 1500L, nowMs = { clock })

        assertEquals(Result.WaitingForSecondKey(Prefix.POUND), controller.onKeyDown(LogicalKey.POUND, false))
        clock += 2000L
        assertFalse(controller.isWaiting())
        assertEquals(Result.NotConsumed, controller.onKeyDown(LogicalKey.DIGIT_1, false))
    }

    @Test
    fun shortcutsIgnoredWhileEditingText() {
        val controller = ShortcutChordController()
        assertEquals(Result.NotConsumed, controller.onKeyDown(LogicalKey.POUND, isTextInputActive = true))
        assertEquals(Result.NotConsumed, controller.onKeyDown(LogicalKey.STAR, isTextInputActive = true))
    }
}
