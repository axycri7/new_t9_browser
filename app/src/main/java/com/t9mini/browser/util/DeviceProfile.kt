package com.t9mini.browser.util

import android.os.Build

/**
 * Hardware profile detection for T9 non-touch devices (Sonim XP3/XP3plus/XP5, etc.).
 */
object DeviceProfile {

    fun isSonimDevice(): Boolean =
        isSonimDevice(Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty())

    internal fun isSonimDevice(manufacturer: String, brand: String): Boolean {
        val m = manufacturer.lowercase()
        val b = brand.lowercase()
        return m.contains("sonim") || b.contains("sonim")
    }
}
