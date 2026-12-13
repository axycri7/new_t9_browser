package com.t9mini.browser.ui.navigation

import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Declarative softkey labels for a screen or browser state.
 */
data class SoftkeySpec(
    val left: String = "",
    val center: String = "",
    val right: String = ""
)

/**
 * Contract for any modal/overlay screen managed by [UiScreenStack].
 *
 * Each screen owns its own local UI state (such as selection index or context target),
 * declares its softkey labels, and handles logical keys while on top of the stack.
 */
interface UiScreen {
    /** Whether this screen requests blocking focus on the base browser layer (WebView/SpeedDial). */
    val blocksBaseFocus: Boolean get() = true

    /** Declares the softkey labels to render while this screen is on top. */
    fun softkeys(hasDedicatedCenterSoftkey: Boolean): SoftkeySpec

    /** Called when this screen becomes the active top of [UiScreenStack]. */
    fun onEnter(night: Boolean)

    /** Called when this screen leaves the top of [UiScreenStack] (either popped or covered). */
    fun onExit() {}

    /** Called when night mode changes while this screen is active on top. */
    fun onThemeChanged(night: Boolean) {
        onEnter(night)
    }

    /**
     * Handles a logical key event while this screen is active on top.
     * Return `true` to consume the event, or `false` to let native Android Views / IME process it.
     */
    fun handleKeyEvent(key: LogicalKey, action: Int, repeatCount: Int): Boolean
}
