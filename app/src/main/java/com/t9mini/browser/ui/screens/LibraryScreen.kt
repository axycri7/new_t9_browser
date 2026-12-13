package com.t9mini.browser.ui.screens

import android.view.KeyEvent
import com.t9mini.browser.R
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.ui.ListOverlayView
import com.t9mini.browser.ui.navigation.SoftkeySpec
import com.t9mini.browser.ui.navigation.UiScreen
import com.t9mini.browser.util.UrlNormalizer

/**
 * Unified 3-tab Library screen (Bookmarks | History | Downloads) navigated with Left/Right keys.
 */
class LibraryScreen(
    private val host: BrowserHost,
    initialTab: LibraryTab
) : UiScreen {

    private var activeTab: LibraryTab = initialTab
    private var savedSelection: Int = 0

    override fun softkeys(hasDedicatedCenterSoftkey: Boolean): SoftkeySpec = SoftkeySpec(
        left = if (activeTab == LibraryTab.HISTORY) "Clear" else "Del",
        center = if (hasDedicatedCenterSoftkey) "" else "Open",
        right = "Back"
    )

    override fun onEnter(night: Boolean) {
        host.lastLibraryTab = activeTab
        val tabTitles = LibraryTab.entries.map { it.label }
        host.listOverlay.show(
            title = "LIBRARY",
            rows = buildRowsFor(activeTab),
            night = night,
            initialSelection = savedSelection,
            onSelect = selectHandlerFor(activeTab),
            onSecondary = secondaryHandlerFor(activeTab),
            onRequestDismiss = { host.screenStack.pop() },
            tabs = tabTitles,
            activeTab = activeTab.index,
            onTabChanged = { newIdx ->
                activeTab = LibraryTab.fromIndex(newIdx)
                host.lastLibraryTab = activeTab
                savedSelection = 0
                host.disarmDestructiveAction()
                host.listOverlay.updateTabContent(
                    activeTab = activeTab.index,
                    rows = buildRowsFor(activeTab),
                    onSelect = selectHandlerFor(activeTab),
                    onSecondary = secondaryHandlerFor(activeTab)
                )
                host.refreshSoftkeys()
            }
        )
    }

    override fun onExit() {
        savedSelection = host.listOverlay.getSelectedIndex()
        host.listOverlay.hide()
    }

    override fun handleKeyEvent(key: LogicalKey, action: Int, repeatCount: Int): Boolean {
        return if (action == KeyEvent.ACTION_DOWN) {
            host.listOverlay.handleKeyDown(key)
        } else {
            true
        }
    }

    private fun buildRowsFor(tab: LibraryTab): List<ListOverlayView.RowItem> = when (tab) {
        LibraryTab.BOOKMARKS -> host.db.getBookmarks().map {
            ListOverlayView.RowItem(
                id = it.id.toString(),
                title = it.title,
                subtitle = UrlNormalizer.displayHost(it.url),
                faviconUrl = it.url,
                fallbackIconRes = R.drawable.ic_star
            )
        }
        LibraryTab.HISTORY -> host.db.getHistory().map {
            ListOverlayView.RowItem(
                id = it.id.toString(),
                title = it.title,
                subtitle = UrlNormalizer.displayHost(it.url),
                faviconUrl = it.url,
                fallbackIconRes = R.drawable.ic_globe
            )
        }
        LibraryTab.DOWNLOADS -> host.db.getDownloads().map { item ->
            ListOverlayView.RowItem(
                id = item.id.toString(),
                title = item.fileName,
                subtitle = UrlNormalizer.displayHost(item.url),
                valueRight = host.downloadHelper.queryStatusLabel(item.systemDownloadId),
                faviconUrl = item.url,
                fallbackIconRes = R.drawable.ic_download
            )
        }
    }

    private fun selectHandlerFor(tab: LibraryTab): (ListOverlayView.RowItem, Int) -> Unit = when (tab) {
        LibraryTab.BOOKMARKS -> { row, _ ->
            val bm = host.db.getBookmarks().firstOrNull { it.id.toString() == row.id }
            host.screenStack.pop()
            if (bm != null) host.loadUrlInActiveTab(bm.url)
        }
        LibraryTab.HISTORY -> { row, _ ->
            val item = host.db.getHistory().firstOrNull { it.id.toString() == row.id }
            host.screenStack.pop()
            if (item != null) host.loadUrlInActiveTab(item.url)
        }
        LibraryTab.DOWNLOADS -> { row, _ ->
            val item = host.db.getDownloads().firstOrNull { it.id.toString() == row.id }
            if (item != null && !host.downloadHelper.openDownload(item)) {
                host.toast("File not ready or no viewer")
            }
        }
    }

    private fun secondaryHandlerFor(tab: LibraryTab): (ListOverlayView.RowItem?, Int) -> Unit = when (tab) {
        LibraryTab.BOOKMARKS -> { row, _ ->
            if (row != null && host.confirmDestructive("bm_${row.id}", "Press Del again to remove")) {
                host.db.deleteBookmark(row.id.toLong())
                host.listOverlay.updateRows(buildRowsFor(LibraryTab.BOOKMARKS))
            }
        }
        LibraryTab.HISTORY -> { _, _ ->
            if (host.db.getHistory().isNotEmpty() && host.confirmDestructive("history_clear", "Press Clear again to wipe all")) {
                host.db.clearHistory()
                host.listOverlay.updateRows(emptyList())
                host.toast("History cleared")
            }
        }
        LibraryTab.DOWNLOADS -> { row, _ ->
            if (row != null && host.confirmDestructive("dl_${row.id}", "Press Del again to remove")) {
                host.db.deleteDownload(row.id.toLong())
                host.listOverlay.updateRows(buildRowsFor(LibraryTab.DOWNLOADS))
            }
        }
    }
}
