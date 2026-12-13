package com.t9mini.browser.ui.screens

import android.content.Intent
import android.view.KeyEvent
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.tabs.BrowserTab
import com.t9mini.browser.ui.ListOverlayView
import com.t9mini.browser.ui.navigation.SoftkeySpec
import com.t9mini.browser.ui.navigation.UiScreen

class PageInfoScreen(
    private val host: BrowserHost,
    private val tab: BrowserTab
) : UiScreen {

    private val canShare: Boolean =
        !tab.isSpeedDial && (tab.url.startsWith("http://") || tab.url.startsWith("https://"))

    override fun softkeys(hasDedicatedCenterSoftkey: Boolean): SoftkeySpec = SoftkeySpec(
        left = if (canShare) "Share" else "",
        center = if (hasDedicatedCenterSoftkey) "" else "Copy",
        right = "Back"
    )

    override fun onEnter(night: Boolean) {
        val rows = listOf(
            ListOverlayView.RowItem("t", "Title", tab.title),
            ListOverlayView.RowItem("u", "URL", tab.url),
            ListOverlayView.RowItem("s", "Security", if (tab.url.startsWith("https://")) "HTTPS" else "HTTP")
        )
        host.listOverlay.show(
            title = "PAGE INFO",
            rows = rows,
            night = night,
            onSelect = { row, _ ->
                when (row.id) {
                    "t" -> host.copyToClipboard("Title", tab.title)
                    "u" -> host.copyToClipboard("URL", tab.url)
                    else -> host.screenStack.pop()
                }
            },
            onSecondary = if (canShare) {
                { _, _ ->
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, tab.title)
                        putExtra(Intent.EXTRA_TEXT, tab.url)
                    }
                    runCatching { host.activity.startActivity(Intent.createChooser(share, "Share URL")) }
                }
            } else {
                null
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
