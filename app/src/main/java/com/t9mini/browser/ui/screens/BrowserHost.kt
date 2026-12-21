package com.t9mini.browser.ui.screens

import android.app.Activity
import com.t9mini.browser.data.BrowserDatabaseHelper
import com.t9mini.browser.data.BrowserPrefs
import com.t9mini.browser.data.DownloadHelper
import com.t9mini.browser.data.SpeedDialItem
import com.t9mini.browser.tabs.BrowserTab
import com.t9mini.browser.tabs.TabManager
import com.t9mini.browser.ui.FindInPageBarView
import com.t9mini.browser.ui.ListOverlayView
import com.t9mini.browser.ui.OperaMenuOverlay
import com.t9mini.browser.ui.UrlInputOverlay
import com.t9mini.browser.ui.navigation.UiScreenStack

enum class LibraryTab(val index: Int, val label: String) {
    BOOKMARKS(0, "Bookmarks"),
    HISTORY(1, "History"),
    DOWNLOADS(2, "Downloads");

    companion object {
        fun fromIndex(idx: Int): LibraryTab = entries.firstOrNull { it.index == idx } ?: BOOKMARKS
    }
}

/**
 * Minimal host contract exposed by MainActivity to modular [com.t9mini.browser.ui.navigation.UiScreen]
 * implementations so individual screens stay small, self-contained, and decoupled from Activity internals.
 */
interface BrowserHost {
    val activity: Activity
    val prefs: BrowserPrefs
    val db: BrowserDatabaseHelper
    val downloadHelper: DownloadHelper
    val tabManager: TabManager
    val screenStack: UiScreenStack

    val listOverlay: ListOverlayView
    val menuOverlay: OperaMenuOverlay
    val urlInputOverlay: UrlInputOverlay
    val findBar: FindInPageBarView

    var lastLibraryTab: LibraryTab

    fun activeTab(): BrowserTab?
    fun activeTabIsWeb(): Boolean
    fun isNightActive(): Boolean
    fun selectedSpeedDialSlot(): Int
    fun selectedSpeedDialItem(): SpeedDialItem?

    fun syncActiveTabUi()
    fun updateTabCountBadge()
    fun applyGlobalThemeAndSettings()
    fun applySystemBarMode()
    fun refreshSoftkeys()

    fun loadUrlInActiveTab(url: String, allowHttpFallback: Boolean = false)
    fun reloadOrStopActiveTab()
    fun cycleQuickZoom()
    fun toggleNavMode()
    fun toggleNightMode()
    fun clearAllBrowsingData()

    fun openUrlInput()
    fun openSpeedDialEditor(slot: Int, existing: SpeedDialItem?)
    fun openFindInPage()
    fun confirmExit()
    fun confirmClearData()

    fun confirmDestructive(targetKey: String, hintToast: String): Boolean
    fun disarmDestructiveAction()
    fun copyToClipboard(label: String, text: String)
    fun shareCurrentPage()
    fun isDefaultBrowser(): Boolean
    fun requestSetDefaultBrowser()
    fun toast(msg: String)
}
