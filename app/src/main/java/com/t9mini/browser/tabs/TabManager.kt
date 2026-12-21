package com.t9mini.browser.tabs

import android.content.Context
import com.t9mini.browser.util.UrlNormalizer
import com.t9mini.browser.web.T9WebView

class BrowserTab(
    val id: Int,
    val webView: T9WebView,
    /** Non-null when spawned from another tab (e.g. Open in New/Bg Tab, Open Image, or window.open). */
    var parentTabId: Int? = null,
    /** True when opened from an external app intent so OAuth callbacks can close the transient tab. */
    var openedFromExternalIntent: Boolean = false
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

    fun createTab(initialUrl: String? = null, parentTabId: Int? = null): BrowserTab {
        if (tabs.size >= maxTabs) {
            val victimIdx = if (activeIndex == 0) 1 else 0
            closeTab(victimIdx)
        }
        activeTab()?.webView?.onPause()

        val wv = onCreateWebView(context)
        val tab = BrowserTab(nextId++, wv, parentTabId = parentTabId)
        tabs.add(tab)
        activeIndex = tabs.lastIndex
        recordMru(tab.id)
        wv.onResume()

        if (!initialUrl.isNullOrBlank() && initialUrl != UrlNormalizer.SPEED_DIAL_URL) {
            tab.isSpeedDial = false
            tab.isLoading = true
            tab.url = initialUrl
            tab.title = UrlNormalizer.displayHost(initialUrl)
            tab.progress = 10
            wv.loadUrl(initialUrl)
        }
        return tab
    }

    /**
     * Creates a foreground child tab ready for `WebView.WebViewTransport` (`window.open()` /
     * OAuth popups) without calling `loadUrl`, preserving `window.opener`.
     */
    fun createPopupTab(parentTabId: Int?): BrowserTab {
        if (tabs.size >= maxTabs) {
            val victimIdx = if (activeIndex == 0) 1 else 0
            closeTab(victimIdx)
        }
        activeTab()?.webView?.onPause()

        val wv = onCreateWebView(context)
        val tab = BrowserTab(nextId++, wv, parentTabId = parentTabId)
        tab.isSpeedDial = false
        tab.isLoading = true
        tab.url = ""
        tab.title = "Loading..."
        tab.progress = 10
        tabs.add(tab)
        activeIndex = tabs.lastIndex
        recordMru(tab.id)
        wv.onResume()
        return tab
    }

    /**
     * Opens a URL in a new background tab without leaving the currently active tab.
     */
    fun createBackgroundTab(url: String, parentTabId: Int? = null): BrowserTab {
        if (tabs.size >= maxTabs) {
            val victimIdx = if (activeIndex == 0) 1 else 0
            closeTab(victimIdx)
        }
        val wv = onCreateWebView(context)
        val tab = BrowserTab(nextId++, wv, parentTabId = parentTabId)
        tab.isSpeedDial = false
        tab.isLoading = true
        tab.url = url
        tab.title = UrlNormalizer.displayHost(url)
        tab.progress = 10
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

    /**
     * If the active tab was opened as a child of another still-open tab (e.g. "Open in New Tab",
     * "Open in Bg Tab", "Open Image", or `window.open`), closes the child tab and returns directly
     * to that parent. Returns true if closed to parent, or false to fall back to Speed Dial.
     */
    fun closeActiveTabToParent(): Boolean {
        val current = activeTab() ?: return false
        val parentId = current.parentTabId ?: return false
        val parentStillExists = resolveParentReturnIndex(
            remainingTabIds = tabs.filter { it.id != current.id }.map { it.id },
            parentTabId = parentId
        ) >= 0
        if (!parentStillExists) {
            current.parentTabId = null
            return false
        }
        closeTab(activeIndex, preferredTargetId = parentId)
        return true
    }

    fun closeTabById(tabId: Int, preferParent: Boolean = true): Boolean {
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx < 0) return false
        val preferredTargetId = if (preferParent) tabs[idx].parentTabId else null
        closeTab(idx, preferredTargetId = preferredTargetId)
        return true
    }

    fun closeTab(index: Int, preferredTargetId: Int? = null): BrowserTab {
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
            val preferredIdx = resolveParentReturnIndex(tabs.map { it.id }, preferredTargetId)
            if (preferredIdx >= 0) {
                preferredIdx
            } else {
                val mruTargetId = mruIds.lastOrNull()
                val mruIdx = if (mruTargetId != null) tabs.indexOfFirst { it.id == mruTargetId } else -1
                if (mruIdx >= 0) mruIdx else index.coerceAtMost(tabs.lastIndex)
            }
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

    companion object {
        internal fun resolveParentReturnIndex(remainingTabIds: List<Int>, parentTabId: Int?): Int {
            if (parentTabId == null) return -1
            return remainingTabIds.indexOf(parentTabId)
        }
    }
}
