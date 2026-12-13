package com.t9mini.browser.ui.navigation

/**
 * Lightweight LIFO modal screen stack sitting above the base browser screen (Speed Dial / WebView).
 *
 * Guarantees paired [UiScreen.onExit] / [UiScreen.onEnter] transitions and emits a single
 * [onTopChanged] hook so the host Activity can centralize focus isolation, softkey rendering,
 * top-bar visibility, and transient gesture cleanup.
 */
class UiScreenStack(
    private val isNightProvider: () -> Boolean,
    private val onTopChanged: (previous: UiScreen?, current: UiScreen?) -> Unit
) {

    private val stack = ArrayDeque<UiScreen>()

    fun current(): UiScreen? = stack.lastOrNull()

    fun isEmpty(): Boolean = stack.isEmpty()

    fun isNotEmpty(): Boolean = stack.isNotEmpty()

    fun size(): Int = stack.size

    fun push(screen: UiScreen) {
        val previous = stack.lastOrNull()
        previous?.onExit()
        stack.addLast(screen)
        screen.onEnter(isNightProvider())
        onTopChanged(previous, screen)
    }

    fun replaceTop(screen: UiScreen) {
        val previous = if (stack.isNotEmpty()) stack.removeLast() else null
        previous?.onExit()
        stack.addLast(screen)
        screen.onEnter(isNightProvider())
        onTopChanged(previous, screen)
    }

    fun pop(): Boolean {
        if (stack.isEmpty()) return false
        val previous = stack.removeLast()
        previous.onExit()
        val next = stack.lastOrNull()
        next?.onEnter(isNightProvider())
        onTopChanged(previous, next)
        return true
    }

    fun clear() {
        if (stack.isEmpty()) return
        val previous = stack.lastOrNull()
        previous?.onExit()
        stack.clear()
        onTopChanged(previous, null)
    }

    fun refreshCurrentTheme() {
        val top = stack.lastOrNull() ?: return
        top.onThemeChanged(isNightProvider())
        onTopChanged(top, top)
    }
}
