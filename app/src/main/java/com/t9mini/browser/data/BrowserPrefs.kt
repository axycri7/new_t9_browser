package com.t9mini.browser.data

import android.content.Context
import com.t9mini.browser.device.SoftkeyBarAdapterFactory

class BrowserPrefs(context: Context) {

    private val prefs = context.getSharedPreferences("t9mini_prefs", Context.MODE_PRIVATE)

    var navMode: NavMode
        get() = NavMode.fromCode(prefs.getString(KEY_NAV_MODE, NavMode.POINTER.code))
        set(value) = prefs.edit().putString(KEY_NAV_MODE, value.code).apply()

    var nightMode: NightMode
        get() {
            val stored = prefs.getString(KEY_NIGHT_MODE_OPT, null)
            if (stored != null) return NightMode.fromCode(stored)
            // Migrate legacy boolean preference cleanly if present; fresh installs follow System
            return if (prefs.contains(KEY_NIGHT_MODE_LEGACY)) {
                if (prefs.getBoolean(KEY_NIGHT_MODE_LEGACY, false)) NightMode.ON else NightMode.OFF
            } else {
                NightMode.SYSTEM
            }
        }
        set(value) = prefs.edit().putString(KEY_NIGHT_MODE_OPT, value.code).apply()

    var zoomMode: ZoomMode
        get() = ZoomMode.fromCode(prefs.getString(KEY_ZOOM_MODE, ZoomMode.TEXT.code))
        set(value) = prefs.edit().putString(KEY_ZOOM_MODE, value.code).apply()

    // Reuses legacy KEY_TEXT_ZOOM so existing user zoom preferences migrate seamlessly.
    var zoomPercent: Int
        get() = prefs.getInt(KEY_TEXT_ZOOM, 100).coerceIn(65, 160)
        set(value) = prefs.edit().putInt(KEY_TEXT_ZOOM, value.coerceIn(65, 160)).apply()

    var userAgentMode: UserAgentMode
        get() = UserAgentMode.fromCode(prefs.getString(KEY_UA_MODE, UserAgentMode.MOBILE.code))
        set(value) = prefs.edit().putString(KEY_UA_MODE, value.code).apply()

    var searchEngine: SearchEngine
        get() = SearchEngine.fromCode(prefs.getString(KEY_SEARCH_ENGINE, SearchEngine.DDG_LITE.code))
        set(value) = prefs.edit().putString(KEY_SEARCH_ENGINE, value.code).apply()

    var blockImages: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_IMAGES, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_IMAGES, value).apply()

    var pageScrollKeys: Boolean
        get() = prefs.getBoolean(KEY_PAGE_SCROLL_KEYS, true)
        set(value) = prefs.edit().putBoolean(KEY_PAGE_SCROLL_KEYS, value).apply()

    var singleColumn: Boolean
        get() = prefs.getBoolean(KEY_SINGLE_COLUMN, true)
        set(value) = prefs.edit().putBoolean(KEY_SINGLE_COLUMN, value).apply()

    var autoHideTopBar: Boolean
        get() = prefs.getBoolean(KEY_AUTO_HIDE_BAR, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_HIDE_BAR, value).apply()

    var bottomBarMode: BottomBarMode
        get() {
            val defaultMode = SoftkeyBarAdapterFactory.defaultMode()
            val parsed = BottomBarMode.fromCode(prefs.getString(KEY_BOTTOM_BAR_MODE, null), defaultMode)
            val allowed = SoftkeyBarAdapterFactory.availableModes()
            return if (parsed in allowed) parsed else defaultMode
        }
        set(value) = prefs.edit().putString(KEY_BOTTOM_BAR_MODE, value.code).apply()

    companion object {
        private const val KEY_NAV_MODE = "nav_mode"
        private const val KEY_NIGHT_MODE_LEGACY = "night_mode"
        private const val KEY_NIGHT_MODE_OPT = "night_mode_opt"
        private const val KEY_ZOOM_MODE = "zoom_mode"
        private const val KEY_TEXT_ZOOM = "text_zoom"
        private const val KEY_UA_MODE = "ua_mode"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_BLOCK_IMAGES = "block_images"
        private const val KEY_PAGE_SCROLL_KEYS = "page_scroll_keys"
        private const val KEY_SINGLE_COLUMN = "single_column"
        private const val KEY_AUTO_HIDE_BAR = "auto_hide_bar"
        private const val KEY_BOTTOM_BAR_MODE = "bottom_bar_mode"
    }
}
