package com.t9mini.browser.tabs

import android.content.Context
import com.t9mini.browser.util.UrlNormalizer
import com.t9mini.browser.web.T9WebView

class BrowserTab(
    val id: Int,
    val webView: T9WebView
) {
    var url: String = UrlNormalizer.SPEED_DIAL_URL
    var title: String = "Speed Dial"
    var isSpeedDial: Boolean = true
    var isLoading: Boolean = false
    var progress: Int = 0
}

/**
 * Lightweight multi-tab manager (capped at 8 tabs for low-RAM Keitai/Sonim devices).
 * Pauses background WebViews to minimize CPU and memory pressure.
 */
class TabManager(
    private val context: Context,
    private val maxTabs: Int = 8,
    private val onCreateWebView: (Context) -> T9WebView
) {
    private val tabs = ArrayList<BrowserTab>()
    private val mruIds = ArrayList<Int>()
    private var nextId = 1
    var activeIndex: Int = -1
        private set

    fun allTabs(): List<BrowserTab> = tabs.toList()

    fun count(): Int = tabs.size

    fun activeTab(): BrowserTab? = tabs.getOrNull(activeIndex)

    private fun recordMru(tabId: Int) {
        mruIds.remove(tabId)
        mruIds.add(tabId)
    }

    fun createTab(initialUrl: String? = null): BrowserTab {
        if (tabs.size >= maxTabs) {
            val victimIdx = if (activeIndex == 0) 1 else 0
            closeTab(victimIdx)
        }
        activeTab()?.webView?.onPause()

        val wv = onCreateWebView(context)
        val tab = BrowserTab(nextId++, wv)
        tabs.add(tab)
        activeIndex = tabs.lastIndex
        recordMru(tab.id)
        wv.onResume()

        if (!initialUrl.isNullOrBlank() && initialUrl != UrlNormalizer.SPEED_DIAL_URL) {
            tab.isSpeedDial = false
            tab.url = initialUrl
            tab.title = UrlNormalizer.displayHost(initialUrl)
            wv.loadUrl(initialUrl)
        }
        return tab
    }

    /**
     * Opens a URL in a new background tab without leaving the currently active tab.
     */
    fun createBackgroundTab(url: String): BrowserTab {
        if (tabs.size >= maxTabs) {
            val victimIdx = if (activeIndex == 0) 1 else 0
            closeTab(victimIdx)
        }
        val wv = onCreateWebView(context)
        val tab = BrowserTab(nextId++, wv)
        tab.isSpeedDial = false
        tab.url = url
        tab.title = UrlNormalizer.displayHost(url)
        tabs.add(tab)
        wv.loadUrl(url)
        wv.onPause()
        return tab
    }

    fun switchTo(index: Int): BrowserTab? {
        if (index !in tabs.indices) return activeTab()
        if (index == activeIndex) return activeTab()
        activeTab()?.webView?.onPause()
        activeIndex = index
        val next = tabs[activeIndex]
        recordMru(next.id)
        next.webView.onResume()
        return next
    }

    fun switchRelative(delta: Int): BrowserTab? {
        if (tabs.size <= 1) return activeTab()
        val nextIdx = (activeIndex + delta % tabs.size + tabs.size) % tabs.size
        return switchTo(nextIdx)
    }

    fun closeTab(index: Int): BrowserTab {
        if (index !in tabs.indices) return activeTab() ?: createTab()
        val closingActive = (index == activeIndex)
        val prevActiveId = activeTab()?.id
        val removed = tabs.removeAt(index)
        mruIds.remove(removed.id)
        removed.webView.stopLoading()
        removed.webView.destroy()

        if (tabs.isEmpty()) {
            activeIndex = -1
            return createTab()
        }

        activeIndex = if (!closingActive && prevActiveId != null) {
            tabs.indexOfFirst { it.id == prevActiveId }.takeIf { it >= 0 } ?: 0
        } else {
            // Return to most recently visited remaining tab (Opera Mini 8 behavior)
            val mruTargetId = mruIds.lastOrNull()
            val mruIdx = if (mruTargetId != null) tabs.indexOfFirst { it.id == mruTargetId } else -1
            if (mruIdx >= 0) mruIdx else index.coerceAtMost(tabs.lastIndex)
        }

        val current = tabs[activeIndex]
        recordMru(current.id)
        current.webView.onResume()
        return current
    }

    fun destroyAll() {
        for (tab in tabs) {
            tab.webView.stopLoading()
            tab.webView.destroy()
        }
        tabs.clear()
        mruIds.clear()
        activeIndex = -1
    }
}
