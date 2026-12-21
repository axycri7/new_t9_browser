package com.t9mini.browser.tabs

import org.junit.Assert.assertEquals
import org.junit.Test

class TabManagerPolicyTest {

    @Test
    fun resolvesParentIndexWhenParentStillOpen() {
        assertEquals(0, TabManager.resolveParentReturnIndex(listOf(1, 3), parentTabId = 1))
        assertEquals(1, TabManager.resolveParentReturnIndex(listOf(1, 4, 5), parentTabId = 4))
    }

    @Test
    fun returnsNegativeOneWhenParentClosedOrAbsent() {
        assertEquals(-1, TabManager.resolveParentReturnIndex(listOf(2, 3), parentTabId = 1))
        assertEquals(-1, TabManager.resolveParentReturnIndex(listOf(1, 2), parentTabId = null))
        assertEquals(-1, TabManager.resolveParentReturnIndex(emptyList(), parentTabId = 1))
    }

    @Test
    fun popupTabResolvesToParentWhenClosedOutOfOrder() {
        assertEquals(2, TabManager.resolveParentReturnIndex(listOf(10, 11, 12, 13), parentTabId = 12))
    }
}
