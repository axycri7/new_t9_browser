package com.t9mini.browser.device

import android.content.Context
import android.view.View
import android.view.Window
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.t9mini.browser.data.BottomBarMode
import com.t9mini.browser.device.DeviceProfile.CenterSlotRole
import com.t9mini.browser.device.oem.SonimSoftkeyAdapter
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.ui.SoftkeyBarView
import com.t9mini.browser.ui.navigation.SoftkeySpec

/**
 * Generic abstraction for bottom softkey presentation, fullscreen immersion,
 * and system bar insets. Keeps MainActivity and UiScreens decoupled from OEM hardware layouts.
 */
interface SoftkeyBarAdapter {
    val centerSlotRole: CenterSlotRole
    val centerTapKey: LogicalKey
        get() = if (centerSlotRole == CenterSlotRole.DEDICATED_SHORTCUT) {
            LogicalKey.CENTER_SOFTKEY
        } else {
            LogicalKey.CENTER
        }

    fun applyWindowMode(window: Window, rootView: View, inAppSoftkeyBar: SoftkeyBarView, fullscreen: Boolean)
    fun computeTopInset(statusBarTop: Int, fullscreen: Boolean): Int = if (fullscreen) 0 else statusBarTop
    fun computeBottomInset(navBarBottom: Int, imeBottom: Int, fullscreen: Boolean): Int
    fun render(inAppSoftkeyBar: SoftkeyBarView, spec: SoftkeySpec)
    fun updateOkHint(inAppSoftkeyBar: SoftkeyBarView, okHint: String)
    fun onResume(rootView: View) = Unit
    fun onPause() = Unit
    fun onWindowFocusGained(rootView: View) = Unit
    fun onDetach() = Unit
}

internal fun resolveCenterLabel(spec: SoftkeySpec, role: CenterSlotRole): String = when (role) {
    CenterSlotRole.DPAD_OK_HINT -> spec.okHint
    CenterSlotRole.DEDICATED_SHORTCUT -> spec.centerShortcut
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
class StandardSoftkeyAdapter(
    override val centerSlotRole: CenterSlotRole = CenterSlotRole.DPAD_OK_HINT
) : SoftkeyBarAdapter {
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

    override fun render(inAppSoftkeyBar: SoftkeyBarView, spec: SoftkeySpec) {
        inAppSoftkeyBar.setLabels(spec.left, resolveCenterLabel(spec, centerSlotRole), spec.right)
    }

    override fun updateOkHint(inAppSoftkeyBar: SoftkeyBarView, okHint: String) {
        if (centerSlotRole == CenterSlotRole.DPAD_OK_HINT) {
            inAppSoftkeyBar.setCenterLabel(okHint)
        }
    }
}

/**
 * Generic immersive adapter: hides system navigation bar to reclaim screen height on non-touch
 * T9 devices (Keitai, Sonim, Qin, etc.) while keeping the 24dp Opera Mini softkey bar flush at bottom.
 */
class ImmersiveSoftkeyAdapter(
    override val centerSlotRole: CenterSlotRole = CenterSlotRole.DPAD_OK_HINT
) : SoftkeyBarAdapter {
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

    override fun render(inAppSoftkeyBar: SoftkeyBarView, spec: SoftkeySpec) {
        inAppSoftkeyBar.setLabels(spec.left, resolveCenterLabel(spec, centerSlotRole), spec.right)
    }

    override fun updateOkHint(inAppSoftkeyBar: SoftkeyBarView, okHint: String) {
        if (centerSlotRole == CenterSlotRole.DPAD_OK_HINT) {
            inAppSoftkeyBar.setCenterLabel(okHint)
        }
    }
}

object SoftkeyBarAdapterFactory {

    /**
     * Returns strictly `[Hide Sys Nav, Standard]` on generic/unadapted devices, or prepends the
     * single matching OEM native option when the current device belongs to an adapted brand.
     */
    fun availableModes(profile: DeviceProfile.OemProfile = DeviceProfile.detect()): List<BottomBarMode> =
        if (profile.nativeNavBarLabel != null) {
            listOf(
                BottomBarMode.OEM_NATIVE,
                BottomBarMode.COMPACT_IMMERSIVE,
                BottomBarMode.STANDARD
            )
        } else {
            listOf(
                BottomBarMode.COMPACT_IMMERSIVE,
                BottomBarMode.STANDARD
            )
        }

    fun defaultMode(profile: DeviceProfile.OemProfile = DeviceProfile.detect()): BottomBarMode =
        if (profile.nativeNavBarLabel != null) BottomBarMode.OEM_NATIVE else BottomBarMode.STANDARD

    fun labelFor(mode: BottomBarMode, profile: DeviceProfile.OemProfile = DeviceProfile.detect()): String =
        when (mode) {
            BottomBarMode.OEM_NATIVE -> profile.nativeNavBarLabel ?: mode.defaultLabel
            else -> mode.defaultLabel
        }

    fun create(
        context: Context,
        mode: BottomBarMode,
        profile: DeviceProfile.OemProfile = DeviceProfile.detect()
    ): SoftkeyBarAdapter {
        val role = profile.capabilities.centerSlotRole
        return when {
            mode == BottomBarMode.OEM_NATIVE && profile == DeviceProfile.OemProfile.SONIM ->
                SonimSoftkeyAdapter(context)
            mode == BottomBarMode.COMPACT_IMMERSIVE ->
                ImmersiveSoftkeyAdapter(role)
            else ->
                StandardSoftkeyAdapter(role)
        }
    }
}
