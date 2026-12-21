package com.t9mini.browser.ui.screens

import android.view.KeyEvent
import com.t9mini.browser.R
import com.t9mini.browser.data.NavMode
import com.t9mini.browser.data.NightMode
import com.t9mini.browser.data.SearchEngine
import com.t9mini.browser.data.UserAgentMode
import com.t9mini.browser.data.ZoomMode
import com.t9mini.browser.device.SoftkeyBarAdapterFactory
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.ui.ListOverlayView
import com.t9mini.browser.ui.navigation.SoftkeySpec
import com.t9mini.browser.ui.navigation.UiScreen
import com.t9mini.browser.util.UrlNormalizer

class SettingsScreen(
    private val host: BrowserHost,
    initialSelection: Int = 0
) : UiScreen {

    private var savedSelection: Int = initialSelection

    override fun softkeys(): SoftkeySpec = SoftkeySpec(
        left = "",
        okHint = "Toggle",
        right = "Done"
    )

    override fun onEnter(night: Boolean) {
        host.listOverlay.show(
            title = "SETTINGS",
            rows = buildRows(),
            night = night,
            initialSelection = savedSelection,
            onSelect = { row, idx ->
                savedSelection = idx
                handleRowSelect(row.id)
            },
            onRequestDismiss = {
                host.screenStack.pop()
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

    private fun handleRowSelect(id: String) {
        val prefs = host.prefs
        if (id == "search") {
            host.screenStack.push(SearchEngineScreen(host))
            return
        }
        if (id == "default_browser") {
            host.requestSetDefaultBrowser()
            return
        }
        if (id == "clear_data") {
            host.confirmClearData()
            return
        }
        var themeChanged = false
        when (id) {
            "nav" -> {
                prefs.navMode = if (prefs.navMode == NavMode.POINTER) NavMode.FOCUS else NavMode.POINTER
            }
            "night" -> {
                prefs.nightMode = NightMode.next(prefs.nightMode)
                themeChanged = true
            }
            "zoom_mode" -> {
                prefs.zoomMode = if (prefs.zoomMode == ZoomMode.TEXT) ZoomMode.PAGE else ZoomMode.TEXT
            }
            "zoom" -> {
                prefs.zoomPercent = ZoomMode.nextZoomPercent(prefs.zoomPercent)
            }
            "reflow" -> prefs.singleColumn = !prefs.singleColumn
            "autohide" -> prefs.autoHideTopBar = !prefs.autoHideTopBar
            "ua" -> {
                val modes = UserAgentMode.entries
                val nextIdx = (modes.indexOf(prefs.userAgentMode) + 1) % modes.size
                prefs.userAgentMode = modes[nextIdx]
            }
            "img" -> prefs.blockImages = !prefs.blockImages
            "scroll28" -> prefs.pageScrollKeys = !prefs.pageScrollKeys
            "sysnav" -> {
                val modes = SoftkeyBarAdapterFactory.availableModes()
                val nextIdx = (modes.indexOf(prefs.bottomBarMode) + 1) % modes.size
                prefs.bottomBarMode = modes[nextIdx]
                host.applySystemBarMode()
                host.refreshSoftkeys()
            }
        }
        host.applyGlobalThemeAndSettings()
        if (themeChanged) {
            host.screenStack.refreshCurrentTheme()
        } else {
            host.listOverlay.updateRows(buildRows(), keepSelection = true)
        }
    }

    private fun buildRows(): List<ListOverlayView.RowItem> {
        val prefs = host.prefs
        return listOf(
            ListOverlayView.RowItem("nav", "Nav Mode", valueRight = if (prefs.navMode == NavMode.POINTER) "Pointer" else "Focus"),
            ListOverlayView.RowItem("night", "Night Mode", valueRight = prefs.nightMode.label),
            ListOverlayView.RowItem("zoom_mode", "Zoom Mode", valueRight = prefs.zoomMode.label),
            ListOverlayView.RowItem("zoom", "Zoom Level", valueRight = "${prefs.zoomPercent}%"),
            ListOverlayView.RowItem("reflow", "Single Column", valueRight = if (prefs.singleColumn) "ON" else "OFF"),
            ListOverlayView.RowItem("autohide", "Auto-Hide Bar", valueRight = if (prefs.autoHideTopBar) "ON" else "OFF"),
            ListOverlayView.RowItem("img", "Load Images", valueRight = if (prefs.blockImages) "OFF" else "ON"),
            ListOverlayView.RowItem("ua", "User-Agent", valueRight = when (prefs.userAgentMode) {
                UserAgentMode.MOBILE -> "Mobile"
                UserAgentMode.DESKTOP -> "Desktop"
                UserAgentMode.OPERA_MINI -> "Opera Mini"
            }),
            ListOverlayView.RowItem("search", "Search Engine", valueRight = "${prefs.searchEngine.label} ›"),
            ListOverlayView.RowItem("scroll28", "2/8/4/6 Scroll", valueRight = if (prefs.pageScrollKeys) "ON" else "OFF"),
            ListOverlayView.RowItem("sysnav", "Bottom Bar", valueRight = SoftkeyBarAdapterFactory.labelFor(prefs.bottomBarMode)),
            ListOverlayView.RowItem("default_browser", "Default Browser", valueRight = if (host.isDefaultBrowser()) "Yes" else "Set ›"),
            ListOverlayView.RowItem("clear_data", "Clear Data", valueRight = "Run")
        )
    }
}

/**
 * Second-level Search Engine picker pushed directly onto [UiScreenStack] from [SettingsScreen].
 * Popping automatically restores [SettingsScreen] at its saved selection with updated values.
 */
class SearchEngineScreen(
    private val host: BrowserHost
) : UiScreen {

    override fun softkeys(): SoftkeySpec = SoftkeySpec(
        left = "",
        okHint = "Select",
        right = "Back"
    )

    override fun onEnter(night: Boolean) {
        val engines = SearchEngine.entries
        val activeIdx = engines.indexOf(host.prefs.searchEngine).coerceAtLeast(0)
        val rows = engines.map { engine ->
            val selected = engine == host.prefs.searchEngine
            ListOverlayView.RowItem(
                id = engine.code,
                title = engine.label,
                subtitle = UrlNormalizer.displayHost(engine.queryUrlPrefix.substringBefore("?")),
                valueRight = if (selected) "✓" else "",
                faviconUrl = engine.queryUrlPrefix,
                fallbackIconRes = R.drawable.ic_search
            )
        }

        host.listOverlay.show(
            title = "SEARCH ENGINE",
            rows = rows,
            night = night,
            initialSelection = activeIdx,
            onSelect = { row, _ ->
                host.prefs.searchEngine = SearchEngine.fromCode(row.id)
                host.toast("Search: ${host.prefs.searchEngine.label}")
                host.screenStack.pop()
            },
            onRequestDismiss = {
                host.screenStack.pop()
            }
        )
    }

    override fun onExit() {
        host.listOverlay.hide()
    }

    override fun handleKeyEvent(key: LogicalKey, action: Int, repeatCount: Int): Boolean {
        return if (action == KeyEvent.ACTION_DOWN) {
            host.listOverlay.handleKeyDown(key)
        } else {
            true
        }
    }
}
