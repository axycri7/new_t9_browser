package com.t9mini.browser.web

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import com.t9mini.browser.data.NavMode
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Coordinates pure free-moving Virtual Pointer mode and Spatial Focus Jump mode,
 * plus 4-way page scroll (2/8/4/6), quick zoom (5), and context menu triggers (1 or long-press OK).
 */
class WebNavigationController(
    private val pointerOverlay: PointerOverlayView,
    private val onCenterLabelUpdate: (String) -> Unit,
    private val onContextMenuRequested: (WebTargetInfo?) -> Unit,
    private val onQuickZoomRequested: () -> Unit,
    private val onTopBoundaryUp: () -> Unit
) {
    private var navMode: NavMode = NavMode.POINTER
    private var webView: T9WebView? = null
    private var focusedTarget: WebTargetInfo? = null
    var pageScrollKeysEnabled: Boolean = true

    private val handler = Handler(Looper.getMainLooper())
    private var centerPressed: Boolean = false
    private var centerLongPressFired: Boolean = false
    private val centerLongPressRunnable = Runnable {
        if (centerPressed) {
            centerLongPressFired = true
            requestContextMenuForCurrentTarget()
        }
    }

    init {
        pointerOverlay.onTopBoundaryUp = {
            onTopBoundaryUp()
        }
    }

    fun setMode(mode: NavMode) {
        navMode = mode
        cancelCenterPress()
        if (mode == NavMode.POINTER) {
            focusedTarget = null
            webView?.clearFocusRing()
            pointerOverlay.setFocusHighlight(null)
            pointerOverlay.showCursor = true
            pointerOverlay.visibility = if (webView != null) View.VISIBLE else View.GONE
            onCenterLabelUpdate("Click")
        } else {
            pointerOverlay.stopAllMotion()
            pointerOverlay.showCursor = false
            pointerOverlay.visibility = if (webView != null) View.VISIBLE else View.GONE
            onCenterLabelUpdate("Select")
            // Immediately highlight the first visible link when entering Focus mode on a webpage
            webView?.let { wv ->
                if (focusedTarget == null) {
                    requestInitialFocus(wv)
                } else {
                    pointerOverlay.setFocusHighlight(focusedTarget)
                }
            }
        }
    }

    fun onPageStarted() {
        focusedTarget = null
        pointerOverlay.setFocusHighlight(null)
    }

    fun onPageReady() {
        val wv = webView ?: return
        if (navMode == NavMode.FOCUS && focusedTarget == null) {
            requestInitialFocus(wv)
        }
    }

    fun onWebViewScrolled() {
        pointerOverlay.onWebViewScrolled()
    }

    private fun requestInitialFocus(wv: T9WebView) {
        wv.evaluateJavascript("window.__t9Nav ? window.__t9Nav.moveFocus('down') : '{\"found\":false}'") { raw ->
            if (navMode != NavMode.FOCUS || wv !== webView) return@evaluateJavascript
            val target = WebTargetInfo.parseFromJs(raw)
            focusedTarget = target
            pointerOverlay.setFocusHighlight(target)
            onCenterLabelUpdate(labelForKind(target?.kind))
        }
    }

    fun getMode(): NavMode = navMode

    fun attachWebView(view: T9WebView?, isSpeedDial: Boolean) {
        webView = view
        focusedTarget = null
        cancelCenterPress()
        pointerOverlay.attachWebView(view)
        if (isSpeedDial || view == null) {
            pointerOverlay.stopAllMotion()
            pointerOverlay.visibility = View.GONE
        } else {
            setMode(navMode)
        }
    }

    fun handleKeyEvent(key: LogicalKey, action: Int, repeatCount: Int = 0): Boolean {
        val wv = webView ?: return false

        // Classic Opera Mini 8 keypad shortcuts on webpages (when not editing text):
        // '1' -> Link / Page Context Menu; '5' -> Quick Zoom; '2/8/4/6' -> 4-way page scroll
        if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) {
            if (key == LogicalKey.DIGIT_1) {
                requestContextMenuForCurrentTarget()
                return true
            }
            if (key == LogicalKey.DIGIT_5) {
                onQuickZoomRequested()
                return true
            }
        }
        if (key == LogicalKey.DIGIT_1 || key == LogicalKey.DIGIT_5) {
            return true
        }

        if (pageScrollKeysEnabled && action == KeyEvent.ACTION_DOWN) {
            val stepY = (wv.height * 0.78f).toInt().coerceAtLeast(100)
            val stepX = (wv.width * 0.55f).toInt().coerceAtLeast(80)
            when (key) {
                LogicalKey.DIGIT_2 -> {
                    wv.scrollViewportBy(0, -stepY)
                    return true
                }
                LogicalKey.DIGIT_8 -> {
                    wv.scrollViewportBy(0, stepY)
                    return true
                }
                LogicalKey.DIGIT_4 -> {
                    wv.scrollViewportBy(-stepX, 0)
                    return true
                }
                LogicalKey.DIGIT_6 -> {
                    wv.scrollViewportBy(stepX, 0)
                    return true
                }
                else -> Unit
            }
        }

        // Center key supports short-press activate AND long-press context menu in both modes
        if (key == LogicalKey.CENTER) {
            return handleCenterKey(wv, action, repeatCount)
        }

        return if (navMode == NavMode.POINTER) {
            handlePointerKey(key, action, repeatCount)
        } else {
            handleFocusJumpKey(wv, key, action)
        }
    }

    private fun handleCenterKey(wv: T9WebView, action: Int, repeatCount: Int): Boolean {
        if (action == KeyEvent.ACTION_DOWN) {
            if (repeatCount == 0) {
                centerPressed = true
                centerLongPressFired = false
                handler.removeCallbacks(centerLongPressRunnable)
                handler.postDelayed(centerLongPressRunnable, LONG_PRESS_MS)
            }
            return true
        }
        if (action == KeyEvent.ACTION_UP) {
            val wasPressed = centerPressed
            val firedLong = centerLongPressFired
            cancelCenterPress()
            if (wasPressed && !firedLong) {
                if (navMode == NavMode.POINTER) {
                    pointerOverlay.stopAllMotion()
                    pointerOverlay.clickCurrentPosition()
                } else {
                    activateFocusedNatively(wv)
                }
            }
            return true
        }
        return true
    }

    private fun cancelCenterPress() {
        centerPressed = false
        centerLongPressFired = false
        handler.removeCallbacks(centerLongPressRunnable)
    }

    private fun requestContextMenuForCurrentTarget() {
        val wv = webView ?: return
        if (navMode == NavMode.POINTER) {
            pointerOverlay.stopAllMotion()
            pointerOverlay.probeTargetAtPointer { target ->
                onContextMenuRequested(target)
            }
        } else {
            wv.evaluateJavascript("window.__t9Nav ? window.__t9Nav.getFocusedTarget() : '{\"found\":false}'") { raw ->
                val target = WebTargetInfo.parseFromJs(raw) ?: focusedTarget
                focusedTarget = target
                onContextMenuRequested(target)
            }
        }
    }

    private fun handlePointerKey(key: LogicalKey, action: Int, repeatCount: Int): Boolean {
        val isRepeat = repeatCount > 0
        return when (key) {
            LogicalKey.UP -> {
                if (action == KeyEvent.ACTION_DOWN) pointerOverlay.onDirectionDown(0, -1, isRepeat)
                else if (action == KeyEvent.ACTION_UP) pointerOverlay.onDirectionUp()
                true
            }
            LogicalKey.DOWN -> {
                if (action == KeyEvent.ACTION_DOWN) pointerOverlay.onDirectionDown(0, 1, isRepeat)
                else if (action == KeyEvent.ACTION_UP) pointerOverlay.onDirectionUp()
                true
            }
            LogicalKey.LEFT -> {
                if (action == KeyEvent.ACTION_DOWN) pointerOverlay.onDirectionDown(-1, 0, isRepeat)
                else if (action == KeyEvent.ACTION_UP) pointerOverlay.onDirectionUp()
                true
            }
            LogicalKey.RIGHT -> {
                if (action == KeyEvent.ACTION_DOWN) pointerOverlay.onDirectionDown(1, 0, isRepeat)
                else if (action == KeyEvent.ACTION_UP) pointerOverlay.onDirectionUp()
                true
            }
            else -> false
        }
    }

    private fun handleFocusJumpKey(wv: T9WebView, key: LogicalKey, action: Int): Boolean {
        if (action != KeyEvent.ACTION_DOWN) {
            return key == LogicalKey.UP || key == LogicalKey.DOWN ||
                key == LogicalKey.LEFT || key == LogicalKey.RIGHT
        }
        val dir = when (key) {
            LogicalKey.UP -> "up"
            LogicalKey.DOWN -> "down"
            LogicalKey.LEFT -> "left"
            LogicalKey.RIGHT -> "right"
            else -> return false
        }
        val prevScrollY = wv.scrollY
        wv.evaluateJavascript("window.__t9Nav ? window.__t9Nav.moveFocus('$dir') : '{\"found\":false}'") { raw ->
            if (navMode != NavMode.FOCUS || wv !== webView) return@evaluateJavascript
            val target = WebTargetInfo.parseFromJs(raw)
            if (target != null) {
                focusedTarget = target
                wv.scrollViewportToReveal(target)
                pointerOverlay.setFocusHighlight(target)
                onCenterLabelUpdate(labelForKind(target.kind))
                return@evaluateJavascript
            }

            // No focus target in this direction: ALWAYS pan the viewport natively so the user
            // can read clipped/wide content or long text even with zero links nearby.
            val stepY = (wv.height * 0.45f).toInt().coerceAtLeast(80)
            val stepX = (wv.width * 0.40f).toInt().coerceAtLeast(64)
            val moved = when (dir) {
                "down" -> wv.scrollViewportBy(0, stepY)
                "up" -> wv.scrollViewportBy(0, -stepY)
                "right" -> wv.scrollViewportBy(stepX, 0)
                "left" -> wv.scrollViewportBy(-stepX, 0)
                else -> false
            }
            if (moved) {
                pointerOverlay.onWebViewScrolled()
                if (!pointerOverlay.isFocusTargetVisibleInViewport()) {
                    val fromBottom = dir == "up"
                    wv.evaluateJavascript("window.__t9Nav ? window.__t9Nav.pickInView($fromBottom) : '{\"found\":false}'") { pickedRaw ->
                        if (navMode != NavMode.FOCUS || wv !== webView) return@evaluateJavascript
                        val next = WebTargetInfo.parseFromJs(pickedRaw)
                        focusedTarget = next
                        pointerOverlay.setFocusHighlight(next)
                        onCenterLabelUpdate(labelForKind(next?.kind))
                    }
                }
            } else if (dir == "up" && prevScrollY <= 4 && wv.scrollY <= 4) {
                onTopBoundaryUp()
            }
        }
        return true
    }

    /**
     * Activates the currently focused element using a real native SOURCE_TOUCHSCREEN tap at its
     * live view coordinates — eliminating JS `el.click()` roundtrips and ensuring full trust for
     * modern frameworks, `<input type="file">`, and text inputs.
     */
    private fun activateFocusedNatively(wv: T9WebView) {
        val target = focusedTarget ?: return
        val point = pointerOverlay.getFocusTapPoint() ?: return
        wv.dispatchSyntheticTap(
            viewX = point.first,
            viewY = point.second,
            expectTextInput = (target.kind == "input")
        )
    }

    private fun labelForKind(kind: String?): String = when (kind) {
        "input" -> "Input"
        "link", "button" -> "Open"
        else -> if (navMode == NavMode.POINTER) "Click" else "Select"
    }

    companion object {
        private const val LONG_PRESS_MS = 450L
    }
}
