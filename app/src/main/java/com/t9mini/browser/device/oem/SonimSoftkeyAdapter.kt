package com.t9mini.browser.device.oem

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.Window
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.t9mini.browser.device.SoftkeyBarAdapter
import com.t9mini.browser.device.applyTrueFullscreenWindow
import com.t9mini.browser.ui.SoftkeyBarView

/**
 * [OEM-SPECIFIC: Sonim XP3 / XP3plus / XP3 Plus 5G]
 *
 * Renders softkey labels directly into Sonim's native SystemUI `NavigationBar0` using Sonim's
 * non-protected `android.intent.action.CHANGE_NAV_BAR` broadcast (`left`, `center`, `right`,
 * `from_package`) and hides the generic in-app `SoftkeyBarView` to prevent double bottom bars.
 * In fullscreen mode, hides both status bar and Sonim's `NavigationBar0` cleanly.
 */
class SonimSoftkeyAdapter(private val context: Context) : SoftkeyBarAdapter {

    private var lastLeft: String = ""
    private var lastCenter: String = ""
    private var lastRight: String = ""
    private var isFullscreen: Boolean = false

    override fun applyWindowMode(window: Window, rootView: View, inAppSoftkeyBar: SoftkeyBarView, fullscreen: Boolean) {
        val wasFullscreen = isFullscreen
        isFullscreen = fullscreen
        if (fullscreen) {
            applyTrueFullscreenWindow(window, rootView, inAppSoftkeyBar)
            return
        }
        inAppSoftkeyBar.visibility = View.GONE
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.navigationBars())
        controller.show(WindowInsetsCompat.Type.statusBars())
        ViewCompat.requestApplyInsets(rootView)
        if (wasFullscreen) {
            scheduleResync(rootView)
        } else {
            dispatch(lastLeft, lastCenter, lastRight)
        }
    }

    override fun computeBottomInset(navBarBottom: Int, imeBottom: Int, fullscreen: Boolean): Int =
        if (fullscreen) imeBottom else maxOf(navBarBottom, imeBottom)

    override fun setLabels(inAppSoftkeyBar: SoftkeyBarView, left: String, center: String, right: String) {
        inAppSoftkeyBar.setLabels(left, center, right)
        lastLeft = left
        lastCenter = center
        lastRight = right
        if (!isFullscreen) {
            dispatch(left, center, right)
        }
    }

    override fun setCenterLabel(inAppSoftkeyBar: SoftkeyBarView, center: String) {
        inAppSoftkeyBar.setCenterLabel(center)
        if (lastCenter == center) return
        lastCenter = center
        if (!isFullscreen) {
            dispatch(lastLeft, lastCenter, lastRight)
        }
    }

    override fun onResume(rootView: View) {
        if (!isFullscreen) scheduleResync(rootView)
    }

    override fun onWindowFocusGained(rootView: View) {
        if (!isFullscreen) scheduleResync(rootView)
    }

    override fun onPause() {
        dispatch("", "", "")
    }

    override fun onDetach() {
        dispatch("", "", "")
    }

    /**
     * Sonim's PhoneWindow sends an automatic `clearOverlays=true` CHANGE_NAV_BAR broadcast on
     * activity focus/resume; posting a delayed resync guarantees our softkey labels win cleanly.
     */
    private fun scheduleResync(rootView: View) {
        dispatch(lastLeft, lastCenter, lastRight)
        rootView.postDelayed({
            if (rootView.isAttachedToWindow && !isFullscreen) {
                dispatch(lastLeft, lastCenter, lastRight)
            }
        }, 120L)
    }

    private fun dispatch(left: String, center: String, right: String) {
        context.sendBroadcast(buildIntent(context.packageName, left, center, right))
    }

    companion object {
        const val ACTION_CHANGE_NAV_BAR = "android.intent.action.CHANGE_NAV_BAR"
        const val EXTRA_LEFT = "left"
        const val EXTRA_CENTER = "center"
        const val EXTRA_RIGHT = "right"
        const val EXTRA_FROM_PACKAGE = "from_package"

        fun buildIntent(packageName: String, left: String, center: String, right: String): Intent =
            Intent(ACTION_CHANGE_NAV_BAR).apply {
                putExtra(EXTRA_LEFT, left)
                putExtra(EXTRA_CENTER, center)
                putExtra(EXTRA_RIGHT, right)
                putExtra(EXTRA_FROM_PACKAGE, packageName)
            }
    }
}
