package com.t9mini.browser.device

import android.os.Build

/**
 * Hardware profile detection for T9 non-touch phones and generic Android devices.
 * Add new OEM profiles here when introducing vendor-specific adapters under `device/oem/`.
 */
object DeviceProfile {

    enum class CenterSlotRole {
        /** Center bottom-bar slot displays the D-Pad OK action hint (generic 2-softkey phones). */
        DPAD_OK_HINT,
        /** Center bottom-bar slot maps to a dedicated physical Center Softkey separate from D-Pad OK. */
        DEDICATED_SHORTCUT
    }

    /**
     * Declarative hardware capability descriptor for each OEM profile.
     * UI screens declare semantic actions via [com.t9mini.browser.ui.navigation.SoftkeySpec];
     * adapters read [DeviceCapabilities] to map those actions to physical keys/slots.
     */
    data class DeviceCapabilities(
        val nativeNavBarLabel: String? = null,
        val centerSlotRole: CenterSlotRole = CenterSlotRole.DPAD_OK_HINT,
        val extraFunctionKeys: Int = 0
    )

    /**
     * Supported OEM profiles. [nativeNavBarLabel] is non-null ONLY for brands with a dedicated
     * native navigation-bar adapter under `device/oem/`, so Settings exposes at most one
     * brand-matching native option alongside `Hide Sys Nav` and `Standard`.
     */
    enum class OemProfile(val capabilities: DeviceCapabilities) {
        GENERIC(
            DeviceCapabilities(
                nativeNavBarLabel = null,
                centerSlotRole = CenterSlotRole.DPAD_OK_HINT,
                extraFunctionKeys = 0
            )
        ),
        SONIM(
            DeviceCapabilities(
                nativeNavBarLabel = "Sonim Native",
                centerSlotRole = CenterSlotRole.DEDICATED_SHORTCUT,
                extraFunctionKeys = 0
            )
        );

        val nativeNavBarLabel: String? get() = capabilities.nativeNavBarLabel
    }

    fun detect(): OemProfile =
        detect(Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty())

    fun capabilities(profile: OemProfile = detect()): DeviceCapabilities = profile.capabilities

    fun isSonim(): Boolean = detect() == OemProfile.SONIM

    fun hasDedicatedCenterSoftkey(profile: OemProfile = detect()): Boolean =
        profile.capabilities.centerSlotRole == CenterSlotRole.DEDICATED_SHORTCUT

    internal fun detect(manufacturer: String, brand: String): OemProfile {
        val m = manufacturer.lowercase()
        val b = brand.lowercase()
        return when {
            m.contains("sonim") || b.contains("sonim") -> OemProfile.SONIM
            else -> OemProfile.GENERIC
        }
    }
}
