package com.t9mini.browser.web

import android.view.KeyEvent
import android.view.View
import com.t9mini.browser.data.NavMode
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Coordinates both Hybrid Virtual Pointer mode and Spatial Focus Jump mode
 * for non-touch T9 phones.
 */
class WebNavigationController(
    private val pointerOverlay: PointerOverlayView,
    private val onCenterLabelUpdate: (String) -> Unit
) {
    private var navMode: NavMode = NavMode.POINTER
    private var webView: T9WebView? = null
    var pageScrollKeysEnabled: Boolean = true

    init {
        pointerOverlay.onHoverKindChanged = { kind ->
            onCenterLabelUpdate(labelForKind(kind))
        }
    }

    fun setMode(mode: NavMode) {
        navMode = mode
        if (mode == NavMode.POINTER) {
            webView?.clearFocusRing()
            pointerOverlay.visibility = View.VISIBLE
            pointerOverlay.clearSnap()
            onCenterLabelUpdate("Click")
        } else {
            pointerOverlay.stopMove()
            pointerOverlay.clearSnap()
            pointerOverlay.visibility = View.GONE
            onCenterLabelUpdate("Select")
        }
    }

    fun getMode(): NavMode = navMode

    fun attachWebView(view: T9WebView?, isSpeedDial: Boolean) {
        webView = view
        pointerOverlay.attachWebView(view)
        if (isSpeedDial || view == null) {
            pointerOverlay.stopMove()
            pointerOverlay.visibility = View.GONE
        } else {
            setMode(navMode)
        }
    }

    fun handleKeyEvent(key: LogicalKey, action: Int): Boolean {
        val wv = webView ?: return false

        // Optional Opera Mini classic 2 / 8 fast page scroll when not editing text
        if (pageScrollKeysEnabled && action == KeyEvent.ACTION_DOWN) {
            if (key == LogicalKey.DIGIT_2) {
                val step = (wv.height * 0.78f).toInt().coerceAtLeast(100)
                wv.scrollTo(wv.scrollX, (wv.scrollY - step).coerceAtLeast(0))
                return true
            }
            if (key == LogicalKey.DIGIT_8) {
                val step = (wv.height * 0.78f).toInt().coerceAtLeast(100)
                wv.scrollTo(wv.scrollX, wv.scrollY + step)
                return true
            }
        }

        return if (navMode == NavMode.POINTER) {
            handlePointerKey(key, action)
        } else {
            handleFocusJumpKey(wv, key, action)
        }
    }

    private fun handlePointerKey(key: LogicalKey, action: Int): Boolean {
        return when (key) {
            LogicalKey.UP -> {
                if (action == KeyEvent.ACTION_DOWN) pointerOverlay.startMove(0, -1)
                else if (action == KeyEvent.ACTION_UP) pointerOverlay.stopMove()
                true
            }
            LogicalKey.DOWN -> {
                if (action == KeyEvent.ACTION_DOWN) pointerOverlay.startMove(0, 1)
                else if (action == KeyEvent.ACTION_UP) pointerOverlay.stopMove()
                true
            }
            LogicalKey.LEFT -> {
                if (action == KeyEvent.ACTION_DOWN) pointerOverlay.startMove(-1, 0)
                else if (action == KeyEvent.ACTION_UP) pointerOverlay.stopMove()
                true
            }
            LogicalKey.RIGHT -> {
                if (action == KeyEvent.ACTION_DOWN) pointerOverlay.startMove(1, 0)
                else if (action == KeyEvent.ACTION_UP) pointerOverlay.stopMove()
                true
            }
            LogicalKey.CENTER -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    pointerOverlay.stopMove()
                    pointerOverlay.clickCurrentPosition()
                }
                true
            }
            else -> false
        }
    }

    private fun handleFocusJumpKey(wv: T9WebView, key: LogicalKey, action: Int): Boolean {
        if (action != KeyEvent.ACTION_DOWN) {
            return key == LogicalKey.UP || key == LogicalKey.DOWN ||
                key == LogicalKey.LEFT || key == LogicalKey.RIGHT || key == LogicalKey.CENTER
        }
        val dir = when (key) {
            LogicalKey.UP -> "up"
            LogicalKey.DOWN -> "down"
            LogicalKey.LEFT -> "left"
            LogicalKey.RIGHT -> "right"
            LogicalKey.CENTER -> {
                wv.evaluateJavascript("window.__t9Nav ? window.__t9Nav.activateFocused() : 'none'") { raw ->
                    onCenterLabelUpdate(labelForKind(raw?.trim('"')))
                }
                return true
            }
            else -> return false
        }
        wv.evaluateJavascript("window.__t9Nav ? window.__t9Nav.moveFocus('$dir') : 'none'") { raw ->
            onCenterLabelUpdate(labelForKind(raw?.trim('"')))
        }
        return true
    }

    private fun labelForKind(kind: String?): String = when (kind) {
        "input" -> "Input"
        "link", "button" -> "Open"
        else -> if (navMode == NavMode.POINTER) "Click" else "Select"
    }
}
