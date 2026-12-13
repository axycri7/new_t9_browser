package com.t9mini.browser.ui.navigation

import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class UiScreenStackTest {

    private class FakeScreen(val name: String) : UiScreen {
        val events = mutableListOf<String>()

        override fun softkeys(hasDedicatedCenterSoftkey: Boolean): SoftkeySpec =
            SoftkeySpec(left = name, right = "Back")

        override fun onEnter(night: Boolean) {
            events.add("enter:$night")
        }

        override fun onExit() {
            events.add("exit")
        }

        override fun onThemeChanged(night: Boolean) {
            events.add("theme:$night")
        }

        override fun handleKeyEvent(key: LogicalKey, action: Int, repeatCount: Int): Boolean = true
    }

    @Test
    fun pushAndPop_invokesPairedLifecycleAndRestoresParentScreen() {
        var night = false
        val transitions = mutableListOf<String>()
        val stack = UiScreenStack(
            isNightProvider = { night },
            onTopChanged = { prev, cur ->
                transitions.add("${(prev as? FakeScreen)?.name}->${(cur as? FakeScreen)?.name}")
            }
        )

        val settings = FakeScreen("Settings")
        val searchPicker = FakeScreen("SearchEngine")

        assertTrue(stack.isEmpty())
        assertFalse(stack.pop())

        stack.push(settings)
        assertSame(settings, stack.current())
        assertEquals(1, stack.size())
        assertEquals(listOf("enter:false"), settings.events)

        night = true
        stack.push(searchPicker)
        assertSame(searchPicker, stack.current())
        assertEquals(2, stack.size())
        assertEquals(listOf("enter:false", "exit"), settings.events)
        assertEquals(listOf("enter:true"), searchPicker.events)

        assertTrue(stack.pop())
        assertSame(settings, stack.current())
        assertEquals(1, stack.size())
        assertEquals(listOf("enter:true", "exit"), searchPicker.events)
        assertEquals(listOf("enter:false", "exit", "enter:true"), settings.events)

        assertTrue(stack.pop())
        assertTrue(stack.isEmpty())
        assertNull(stack.current())
        assertEquals(
            listOf("null->Settings", "Settings->SearchEngine", "SearchEngine->Settings", "Settings->null"),
            transitions
        )
    }

    @Test
    fun replaceTop_swapsActiveScreenWithoutGrowingStack() {
        val transitions = mutableListOf<String>()
        val stack = UiScreenStack(
            isNightProvider = { false },
            onTopChanged = { prev, cur ->
                transitions.add("${(prev as? FakeScreen)?.name}->${(cur as? FakeScreen)?.name}")
            }
        )

        val menu = FakeScreen("Menu")
        val tabs = FakeScreen("Tabs")

        stack.push(menu)
        stack.replaceTop(tabs)

        assertEquals(1, stack.size())
        assertSame(tabs, stack.current())
        assertEquals(listOf("enter:false", "exit"), menu.events)
        assertEquals(listOf("enter:false"), tabs.events)
        assertEquals(listOf("null->Menu", "Menu->Tabs"), transitions)
    }

    @Test
    fun clearAndRefreshTheme_behavePredictably() {
        var night = false
        val stack = UiScreenStack(
            isNightProvider = { night },
            onTopChanged = { _, _ -> }
        )
        val a = FakeScreen("A")
        val b = FakeScreen("B")

        stack.push(a)
        stack.push(b)

        night = true
        stack.refreshCurrentTheme()
        assertEquals(listOf("enter:false", "theme:true"), b.events)

        stack.clear()
        assertTrue(stack.isEmpty())
        assertEquals(listOf("enter:false", "theme:true", "exit"), b.events)
        // Underlying screen was already exited when covered by b
        assertEquals(listOf("enter:false", "exit"), a.events)
    }
}
