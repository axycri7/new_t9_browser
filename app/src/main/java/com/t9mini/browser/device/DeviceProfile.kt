package com.t9mini.browser.device

import android.os.Build

/**
 * Hardware profile detection for T9 non-touch phones and generic Android devices.
 * Add new OEM profiles here when introducing vendor-specific adapters under `device/oem/`.
 */
object DeviceProfile {

    /**
     * Supported OEM profiles. [nativeNavBarLabel] is non-null ONLY for brands with a dedicated
     * native navigation-bar adapter under `device/oem/`, so Settings exposes at most one
     * brand-matching native option alongside `Hide Sys Nav` and `Standard`.
     */
    enum class OemProfile(val nativeNavBarLabel: String?) {
        GENERIC(null),
        SONIM("Sonim Native")
    }

    fun detect(): OemProfile =
        detect(Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty())

    fun isSonim(): Boolean = detect() == OemProfile.SONIM

    /**
     * True when the hardware exposes a dedicated physical Center Softkey beneath the screen
     * separate from D-Pad OK (e.g. Sonim XP3's KEYCODE_MULTIFUNC_CENTER).
     * Because generic 2-softkey T9 phones lack this button, actions bound to Center Softkey
     * MUST remain strictly shortcuts to features also reachable via Menu / D-Pad / chords.
     */
    fun hasDedicatedCenterSoftkey(profile: OemProfile = detect()): Boolean =
        when (profile) {
            OemProfile.SONIM -> true
            OemProfile.GENERIC -> false
        }

    internal fun detect(manufacturer: String, brand: String): OemProfile {
        val m = manufacturer.lowercase()
        val b = brand.lowercase()
        return when {
            m.contains("sonim") || b.contains("sonim") -> OemProfile.SONIM
            else -> OemProfile.GENERIC
        }
    }
}
