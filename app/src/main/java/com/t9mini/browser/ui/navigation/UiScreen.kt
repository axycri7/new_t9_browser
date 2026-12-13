package com.t9mini.browser.ui.navigation

import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Hardware-agnostic semantic softkey actions declared by a screen or browser state.
 *
 * Screens never branch on 2-key / 3-key / 4-key device hardware — instead, each
 * [com.t9mini.browser.device.SoftkeyBarAdapter] maps these semantic fields onto the
 * device's physical slots (e.g. generic 2-key bars render [okHint] in the center, while
 * 3-softkey bars like Sonim render [centerShortcut] in the center).
 */
data class SoftkeySpec(
    val left: String = "",
    val okHint: String = "",
    val centerShortcut: String = "",
    val right: String = "",
    val extraShortcuts: List<String> = emptyList()
)

/**
 * Contract for any modal/overlay screen managed by [UiScreenStack].
 *
 * Each screen owns its own local UI state (such as selection index or context target),
 * declares its semantic softkey actions, and handles logical keys while on top of the stack.
 */
interface UiScreen {
    /** Whether this screen requests blocking focus on the base browser layer (WebView/SpeedDial). */
    val blocksBaseFocus: Boolean get() = true

    /** Declares the semantic softkey actions to render while this screen is on top. */
    fun softkeys(): SoftkeySpec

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
