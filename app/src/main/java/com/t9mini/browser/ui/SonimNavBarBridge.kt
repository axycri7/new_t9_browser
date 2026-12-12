package com.t9mini.browser.ui

import android.content.Context
import android.content.Intent

/**
 * Bridges T9Mini softkey labels directly into Sonim's native SystemUI bottom bar
 * (NavigationBar0) via the Sonim/Borqs `android.intent.action.CHANGE_NAV_BAR` broadcast.
 */
class SonimNavBarBridge(private val context: Context) {

    private var lastLeft: String = ""
    private var lastCenter: String = ""
    private var lastRight: String = ""

    fun updateLabels(left: String, center: String, right: String) {
        lastLeft = left
        lastCenter = center
        lastRight = right
        dispatch(left, center, right)
    }

    fun updateCenter(center: String) {
        if (lastCenter == center) return
        lastCenter = center
        dispatch(lastLeft, lastCenter, lastRight)
    }

    fun reapply() {
        dispatch(lastLeft, lastCenter, lastRight)
    }

    fun clear() {
        dispatch("", "", "")
    }

    private fun dispatch(left: String, center: String, right: String) {
        val intent = buildIntent(context.packageName, left, center, right)
        context.sendBroadcast(intent)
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
