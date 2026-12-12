package com.t9mini.browser.device

import android.os.Build

/**
 * Hardware profile detection for T9 non-touch phones and generic Android devices.
 * Add new OEM profiles here when introducing vendor-specific adapters under `device/oem/`.
 */
object DeviceProfile {

    enum class OemProfile {
        GENERIC,
        SONIM
    }

    fun detect(): OemProfile =
        detect(Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty())

    fun isSonim(): Boolean = detect() == OemProfile.SONIM

    internal fun detect(manufacturer: String, brand: String): OemProfile {
        val m = manufacturer.lowercase()
        val b = brand.lowercase()
        return when {
            m.contains("sonim") || b.contains("sonim") -> OemProfile.SONIM
            else -> OemProfile.GENERIC
        }
    }
}
