package com.t9mini.browser.ui.screens

import android.view.KeyEvent
import com.t9mini.browser.R
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.ui.ListOverlayView
import com.t9mini.browser.ui.navigation.SoftkeySpec
import com.t9mini.browser.ui.navigation.UiScreen
import com.t9mini.browser.util.UrlNormalizer

class TabsScreen(
    private val host: BrowserHost
) : UiScreen {

    private var savedSelection: Int = -1

    override fun softkeys(hasDedicatedCenterSoftkey: Boolean): SoftkeySpec = SoftkeySpec(
        left = "Close",
        center = if (hasDedicatedCenterSoftkey) "New Tab" else "Open",
        right = "Back"
    )

    override fun onEnter(night: Boolean) {
        val initialSel = if (savedSelection >= 0) savedSelection else host.tabManager.activeIndex + 1
        host.listOverlay.show(
            title = "TABS (${host.tabManager.count()}/8)",
            rows = buildRows(),
            night = night,
            initialSelection = initialSel,
            onSelect = { row, _ ->
                host.screenStack.pop()
                if (row.id == "NEW") {
                    host.tabManager.createTab(null)
                } else {
                    val idx = row.id.removePrefix("TAB_").toIntOrNull() ?: 0
                    host.tabManager.switchTo(idx)
                }
                host.syncActiveTabUi()
            },
            onSecondary = { row, _ ->
                if (row != null && row.id.startsWith("TAB_")) {
                    val idx = row.id.removePrefix("TAB_").toIntOrNull() ?: return@show
                    host.tabManager.closeTab(idx)
                    host.syncActiveTabUi()
                    host.listOverlay.updateRows(buildRows())
                }
            },
            onCenterShortcut = {
                host.screenStack.pop()
                host.tabManager.createTab(null)
                host.syncActiveTabUi()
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

    private fun buildRows(): List<ListOverlayView.RowItem> {
        val rows = ArrayList<ListOverlayView.RowItem>()
        rows.add(ListOverlayView.RowItem("NEW", "New Tab", fallbackIconRes = R.drawable.ic_add))
        host.tabManager.allTabs().forEachIndexed { idx, t ->
            val marker = if (idx == host.tabManager.activeIndex) "▶ " else ""
            rows.add(
                ListOverlayView.RowItem(
                    id = "TAB_$idx",
                    title = "$marker${t.title}",
                    subtitle = UrlNormalizer.displayHost(t.url),
                    faviconUrl = if (t.isSpeedDial) "" else t.url,
                    fallbackIconRes = if (t.isSpeedDial) R.drawable.ic_home else R.drawable.ic_globe
                )
            )
        }
        return rows
    }
}
