package com.t9mini.browser.device

import android.content.Context
import android.view.View
import android.view.Window
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.t9mini.browser.data.BottomBarMode
import com.t9mini.browser.device.oem.SonimSoftkeyAdapter
import com.t9mini.browser.ui.SoftkeyBarView

/**
 * Generic abstraction for bottom softkey presentation, fullscreen immersion,
 * and system bar insets. Keeps MainActivity decoupled from OEM-specific SystemUI protocols.
 */
interface SoftkeyBarAdapter {
    fun applyWindowMode(window: Window, rootView: View, inAppSoftkeyBar: SoftkeyBarView, fullscreen: Boolean)
    fun computeTopInset(statusBarTop: Int, fullscreen: Boolean): Int = if (fullscreen) 0 else statusBarTop
    fun computeBottomInset(navBarBottom: Int, imeBottom: Int, fullscreen: Boolean): Int
    fun setLabels(inAppSoftkeyBar: SoftkeyBarView, left: String, center: String, right: String)
    fun setCenterLabel(inAppSoftkeyBar: SoftkeyBarView, center: String)
    fun onResume(rootView: View) = Unit
    fun onPause() = Unit
    fun onWindowFocusGained(rootView: View) = Unit
    fun onDetach() = Unit
}

internal fun applyTrueFullscreenWindow(window: Window, rootView: View, inAppSoftkeyBar: SoftkeyBarView) {
    inAppSoftkeyBar.visibility = View.GONE
    val controller = WindowInsetsControllerCompat(window, window.decorView)
    controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
    ViewCompat.requestApplyInsets(rootView)
}

/**
 * Generic adapter: displays in-app 24dp SoftkeyBarView above standard system navigation bar.
 */
class StandardSoftkeyAdapter : SoftkeyBarAdapter {
    override fun applyWindowMode(window: Window, rootView: View, inAppSoftkeyBar: SoftkeyBarView, fullscreen: Boolean) {
        if (fullscreen) {
            applyTrueFullscreenWindow(window, rootView, inAppSoftkeyBar)
            return
        }
        inAppSoftkeyBar.visibility = View.VISIBLE
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.navigationBars())
        controller.show(WindowInsetsCompat.Type.statusBars())
        ViewCompat.requestApplyInsets(rootView)
    }

    override fun computeBottomInset(navBarBottom: Int, imeBottom: Int, fullscreen: Boolean): Int =
        if (fullscreen) imeBottom else maxOf(navBarBottom, imeBottom)

    override fun setLabels(inAppSoftkeyBar: SoftkeyBarView, left: String, center: String, right: String) {
        inAppSoftkeyBar.setLabels(left, center, right)
    }

    override fun setCenterLabel(inAppSoftkeyBar: SoftkeyBarView, center: String) {
        inAppSoftkeyBar.setCenterLabel(center)
    }
}

/**
 * Generic immersive adapter: hides system navigation bar to reclaim screen height on non-touch
 * T9 devices (Keitai, Sonim, Qin, etc.) while keeping the 24dp Opera Mini softkey bar flush at bottom.
 */
class ImmersiveSoftkeyAdapter : SoftkeyBarAdapter {
    override fun applyWindowMode(window: Window, rootView: View, inAppSoftkeyBar: SoftkeyBarView, fullscreen: Boolean) {
        if (fullscreen) {
            applyTrueFullscreenWindow(window, rootView, inAppSoftkeyBar)
            return
        }
        inAppSoftkeyBar.visibility = View.VISIBLE
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.navigationBars())
        controller.show(WindowInsetsCompat.Type.statusBars())
        ViewCompat.requestApplyInsets(rootView)
    }

    override fun computeBottomInset(navBarBottom: Int, imeBottom: Int, fullscreen: Boolean): Int = imeBottom

    override fun setLabels(inAppSoftkeyBar: SoftkeyBarView, left: String, center: String, right: String) {
        inAppSoftkeyBar.setLabels(left, center, right)
    }

    override fun setCenterLabel(inAppSoftkeyBar: SoftkeyBarView, center: String) {
        inAppSoftkeyBar.setCenterLabel(center)
    }
}

object SoftkeyBarAdapterFactory {

    fun availableModes(profile: DeviceProfile.OemProfile = DeviceProfile.detect()): List<BottomBarMode> =
        when (profile) {
            DeviceProfile.OemProfile.SONIM -> listOf(
                BottomBarMode.SONIM_NATIVE,
                BottomBarMode.COMPACT_IMMERSIVE,
                BottomBarMode.STANDARD
            )
            DeviceProfile.OemProfile.GENERIC -> listOf(
                BottomBarMode.COMPACT_IMMERSIVE,
                BottomBarMode.STANDARD
            )
        }

    fun defaultMode(profile: DeviceProfile.OemProfile = DeviceProfile.detect()): BottomBarMode =
        when (profile) {
            DeviceProfile.OemProfile.SONIM -> BottomBarMode.SONIM_NATIVE
            DeviceProfile.OemProfile.GENERIC -> BottomBarMode.STANDARD
        }

    fun create(
        context: Context,
        mode: BottomBarMode,
        profile: DeviceProfile.OemProfile = DeviceProfile.detect()
    ): SoftkeyBarAdapter = when {
        mode == BottomBarMode.SONIM_NATIVE && profile == DeviceProfile.OemProfile.SONIM ->
            SonimSoftkeyAdapter(context)
        mode == BottomBarMode.COMPACT_IMMERSIVE ->
            ImmersiveSoftkeyAdapter()
        else ->
            StandardSoftkeyAdapter()
    }
}
