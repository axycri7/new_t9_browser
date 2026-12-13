package com.t9mini.browser.ui.screens

import android.view.KeyEvent
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.ui.navigation.SoftkeySpec
import com.t9mini.browser.ui.navigation.UiScreen
import com.t9mini.browser.util.UrlNormalizer

/**
 * Full-screen URL / Search input screen backed by standard Android [android.widget.EditText].
 * Relies on native FOCUS_BLOCK_DESCENDANTS on base browser layers + nextFocus*Id=self so
 * DPAD Left/Right, selectAll collapse, cursor motion, and T9 IME work natively without key hacks.
 */
class AddressInputScreen(
    private val host: BrowserHost,
    private val initialUrl: String
) : UiScreen {

    override fun softkeys(hasDedicatedCenterSoftkey: Boolean): SoftkeySpec = SoftkeySpec(
        left = "Go",
        center = "",
        right = "Cancel"
    )

    override fun onEnter(night: Boolean) {
        host.urlInputOverlay.onSubmitUrl = { raw ->
            host.screenStack.pop()
            val normalized = UrlNormalizer.normalizeDetailed(raw, host.prefs.searchEngine)
            host.loadUrlInActiveTab(normalized.url, allowHttpFallback = normalized.autoUpgradedHttps)
        }
        host.urlInputOverlay.onRequestDismiss = {
            host.screenStack.pop()
        }
        host.urlInputOverlay.show(initialUrl, night)
    }

    override fun onExit() {
        host.urlInputOverlay.onSubmitUrl = null
        host.urlInputOverlay.onRequestDismiss = null
        host.urlInputOverlay.hide()
    }

    override fun handleKeyEvent(key: LogicalKey, action: Int, repeatCount: Int): Boolean {
        if (action == KeyEvent.ACTION_DOWN) {
            return host.urlInputOverlay.handleKeyDown(key)
        }
        if (host.urlInputOverlay.isWithinOpenGracePeriod()) {
            return true
        }
        return key == LogicalKey.RIGHT_SOFTKEY ||
            key == LogicalKey.LEFT_SOFTKEY ||
            key == LogicalKey.CENTER_SOFTKEY ||
            key == LogicalKey.UP ||
            key == LogicalKey.DOWN
    }
}

/**
 * Compact 24dp Find-in-Page bar screen backed by standard Android [android.widget.EditText].
 */
class FindInPageScreen(
    private val host: BrowserHost
) : UiScreen {

    override fun softkeys(hasDedicatedCenterSoftkey: Boolean): SoftkeySpec = SoftkeySpec(
        left = "Next",
        center = if (hasDedicatedCenterSoftkey) "Prev" else "",
        right = "Close"
    )

    override fun onEnter(night: Boolean) {
        host.findBar.applyTheme(night)
        host.findBar.open()
    }

    override fun onExit() {
        host.findBar.close()
        host.activeTab()?.webView?.clearMatches()
    }

    override fun onThemeChanged(night: Boolean) {
        host.findBar.applyTheme(night)
    }

    override fun handleKeyEvent(key: LogicalKey, action: Int, repeatCount: Int): Boolean {
        if (action == KeyEvent.ACTION_DOWN) {
            return when (key) {
                LogicalKey.RIGHT_SOFTKEY -> {
                    host.screenStack.pop()
                    true
                }
                LogicalKey.UP, LogicalKey.CENTER_SOFTKEY -> {
                    host.activeTab()?.webView?.findNext(false)
                    true
                }
                LogicalKey.DOWN, LogicalKey.CENTER, LogicalKey.LEFT_SOFTKEY -> {
                    host.activeTab()?.webView?.findNext(true)
                    true
                }
                else -> false
            }
        }
        return key == LogicalKey.CENTER_SOFTKEY || key == LogicalKey.RIGHT_SOFTKEY
    }
}
