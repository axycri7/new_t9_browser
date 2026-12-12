package com.t9mini.browser.ui

import kotlin.math.roundToInt

/**
 * Shared density conversion helpers safe on low-density (ldpi / 120dpi) retro screens.
 */
object UiMetrics {

    /**
     * Converts dp to integer pixels with rounding and a minimum magnitude of 1px for non-zero
     * inputs so 1dp borders and dividers never collapse to 0px on ldpi (density 0.75) screens.
     */
    fun dpToPx(dp: Float, density: Float): Int {
        if (dp == 0f) return 0
        val px = (dp * density).roundToInt()
        return if (dp > 0f) px.coerceAtLeast(1) else px.coerceAtMost(-1)
    }

    fun dpToPx(dp: Int, density: Float): Int = dpToPx(dp.toFloat(), density)
}
