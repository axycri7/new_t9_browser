package com.t9mini.browser.ui.screens

import android.view.KeyEvent
import com.t9mini.browser.R
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.ui.OperaMenuOverlay
import com.t9mini.browser.ui.navigation.SoftkeySpec
import com.t9mini.browser.ui.navigation.UiScreen
import com.t9mini.browser.util.UrlNormalizer
import com.t9mini.browser.web.WebTargetInfo

/**
 * Compact Opera-style popup menu for either the global browser menu or link/image context menu.
 * Owns its own [contextTarget] locally instead of leaking mutable state onto MainActivity.
 */
class MenuScreen(
    private val host: BrowserHost,
    private val contextTarget: WebTargetInfo? = null,
    private val isContextMenu: Boolean = false,
    private val triggerKey: LogicalKey = LogicalKey.LEFT_SOFTKEY
) : UiScreen {

    override fun softkeys(): SoftkeySpec = SoftkeySpec(
        left = "",
        okHint = "Select",
        right = "Close"
    )

    override fun onEnter(night: Boolean) {
        val items = if (isContextMenu) buildContextItems() else buildMainMenuItems()
        host.menuOverlay.onSelect = { item ->
            host.screenStack.pop()
            handleMenuSelection(item.id)
        }
        host.menuOverlay.onRequestDismiss = {
            host.screenStack.pop()
        }
        host.menuOverlay.show(items, night, triggerKey = triggerKey)
    }

    override fun onExit() {
        host.menuOverlay.onSelect = null
        host.menuOverlay.onRequestDismiss = null
        host.menuOverlay.hide()
    }

    override fun handleKeyEvent(key: LogicalKey, action: Int, repeatCount: Int): Boolean {
        return if (action == KeyEvent.ACTION_DOWN) {
            host.menuOverlay.handleKeyDown(key)
        } else {
            true
        }
    }

    private fun buildMainMenuItems(): List<OperaMenuOverlay.MenuItem> {
        val tab = host.activeTab()
        val isSpeedDial = tab?.isSpeedDial != false
        val items = ArrayList<OperaMenuOverlay.MenuItem>()
        items.add(OperaMenuOverlay.MenuItem("url", "Enter Address", "#1", R.drawable.ic_search))
        if (!isSpeedDial) {
            val reloadLabel = if (tab?.isLoading == true) "Stop" else "Reload"
            items.add(OperaMenuOverlay.MenuItem("reload", reloadLabel, "#0", R.drawable.ic_refresh))
        }
        if (!isSpeedDial && tab?.webView?.canGoForward() == true) {
            items.add(OperaMenuOverlay.MenuItem("forward", "Forward", "→", R.drawable.ic_forward))
        }
        items.add(OperaMenuOverlay.MenuItem("tabs", "Tabs", "*#", R.drawable.ic_tabs))
        items.add(OperaMenuOverlay.MenuItem("library", "Library", "#2", R.drawable.ic_library))
        if (isSpeedDial) {
            items.add(OperaMenuOverlay.MenuItem("edit_sd", "Edit Dial #${host.selectedSpeedDialSlot()}", "", R.drawable.ic_edit))
            items.add(OperaMenuOverlay.MenuItem("new_tab", "New Tab", "*1", R.drawable.ic_add))
        } else {
            items.add(OperaMenuOverlay.MenuItem("add_bm", "Bookmark Page", "", R.drawable.ic_add))
            items.add(OperaMenuOverlay.MenuItem("share", "Share Page", "", R.drawable.ic_forward))
            items.add(OperaMenuOverlay.MenuItem("find", "Find in Page", "#3", R.drawable.ic_search))
        }
        items.add(OperaMenuOverlay.MenuItem("settings", "Settings", "#7", R.drawable.ic_settings))
        items.add(OperaMenuOverlay.MenuItem("exit", "Exit", "", R.drawable.ic_exit))
        return items
    }

    private fun buildContextItems(): List<OperaMenuOverlay.MenuItem> {
        val target = contextTarget
        val items = ArrayList<OperaMenuOverlay.MenuItem>()
        if (target?.hasLink == true) {
            items.add(OperaMenuOverlay.MenuItem("ctx_open_new", "Open in New Tab", "", R.drawable.ic_add))
            items.add(OperaMenuOverlay.MenuItem("ctx_open_bg", "Open in Bg Tab", "", R.drawable.ic_tabs))
            items.add(OperaMenuOverlay.MenuItem("ctx_copy_link", "Copy Link", "", R.drawable.ic_copy))
            items.add(OperaMenuOverlay.MenuItem("ctx_bm_link", "Bookmark Link", "", R.drawable.ic_star))
        }
        if (target?.hasImage == true) {
            items.add(OperaMenuOverlay.MenuItem("ctx_save_img", "Save Image", "", R.drawable.ic_download))
            items.add(OperaMenuOverlay.MenuItem("ctx_open_img", "Open Image", "", R.drawable.ic_image))
            items.add(OperaMenuOverlay.MenuItem("ctx_copy_img", "Copy Image URL", "", R.drawable.ic_copy))
        }
        if (items.isEmpty()) {
            items.add(OperaMenuOverlay.MenuItem("ctx_reload", "Reload Page", "#0", R.drawable.ic_refresh))
            items.add(OperaMenuOverlay.MenuItem("ctx_copy_page", "Copy Page URL", "", R.drawable.ic_copy))
            items.add(OperaMenuOverlay.MenuItem("add_bm", "Bookmark Page", "", R.drawable.ic_star))
            items.add(OperaMenuOverlay.MenuItem("find", "Find in Page", "#3", R.drawable.ic_search))
            items.add(OperaMenuOverlay.MenuItem("settings", "Settings", "#7", R.drawable.ic_settings))
        }
        return items
    }

    private fun handleMenuSelection(id: String) {
        val target = contextTarget
        when (id) {
            "url" -> host.openUrlInput()
            "reload" -> host.reloadOrStopActiveTab()
            "forward" -> host.activeTab()?.webView?.let { if (it.canGoForward()) it.goForward() }
            "tabs" -> host.screenStack.push(TabsScreen(host))
            "new_tab" -> {
                host.tabManager.createTab(null)
                host.syncActiveTabUi()
            }
            "library" -> host.screenStack.push(LibraryScreen(host, host.lastLibraryTab))
            "bookmarks" -> host.screenStack.push(LibraryScreen(host, LibraryTab.BOOKMARKS))
            "add_bm" -> {
                val tab = host.activeTab()
                if (tab != null && !tab.isSpeedDial) {
                    host.db.addBookmark(tab.title, tab.url)
                    host.toast("Bookmarked")
                }
            }
            "edit_sd" -> host.openSpeedDialEditor(host.selectedSpeedDialSlot(), host.selectedSpeedDialItem())
            "history" -> host.screenStack.push(LibraryScreen(host, LibraryTab.HISTORY))
            "downloads" -> host.screenStack.push(LibraryScreen(host, LibraryTab.DOWNLOADS))
            "share" -> host.shareCurrentPage()
            "find" -> host.openFindInPage()
            "nav_mode" -> host.toggleNavMode()
            "night" -> host.toggleNightMode()
            "settings" -> host.screenStack.push(SettingsScreen(host))
            "exit" -> host.confirmExit()
            "ctx_open_new" -> {
                if (target?.hasLink == true) {
                    val parentId = host.activeTab()?.id
                    host.tabManager.createTab(target.href, parentTabId = parentId)
                    host.syncActiveTabUi()
                }
            }
            "ctx_open_bg" -> {
                if (target?.hasLink == true) {
                    val parentId = host.activeTab()?.id
                    host.tabManager.createBackgroundTab(target.href, parentTabId = parentId)
                    host.updateTabCountBadge()
                    host.toast("Opened in bg tab [${host.tabManager.count()}]")
                }
            }
            "ctx_copy_link" -> {
                if (target?.hasLink == true) host.copyToClipboard("Link", target.href)
            }
            "ctx_bm_link" -> {
                if (target?.hasLink == true) {
                    host.db.addBookmark(target.text.ifBlank { UrlNormalizer.displayHost(target.href) }, target.href)
                    host.toast("Link bookmarked")
                }
            }
            "ctx_save_img" -> {
                if (target?.hasImage == true) {
                    val ua = host.activeTab()?.webView?.settings?.userAgentString
                    val res = host.downloadHelper.enqueueDownload(
                        url = target.imgSrc,
                        userAgent = ua,
                        isImage = true
                    )
                    host.toast(res.message)
                }
            }
            "ctx_open_img" -> {
                if (target?.hasImage == true) {
                    val parentId = host.activeTab()?.id
                    host.tabManager.createTab(target.imgSrc, parentTabId = parentId)
                    host.syncActiveTabUi()
                }
            }
            "ctx_copy_img" -> {
                if (target?.hasImage == true) host.copyToClipboard("Image URL", target.imgSrc)
            }
            "ctx_zoom" -> host.cycleQuickZoom()
            "ctx_reflow" -> {
                host.prefs.singleColumn = !host.prefs.singleColumn
                host.applyGlobalThemeAndSettings()
                host.toast(if (host.prefs.singleColumn) "Single Column ON" else "Single Column OFF")
            }
            "ctx_reload" -> host.reloadOrStopActiveTab()
            "ctx_copy_page" -> {
                host.activeTab()?.url?.let { host.copyToClipboard("Page URL", it) }
            }
        }
    }
}
