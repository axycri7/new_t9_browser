package com.t9mini.browser.data

enum class NavMode(val code: String, val badge: String, val label: String) {
    POINTER("pointer", "PTR", "Virtual Pointer"),
    FOCUS("focus", "FOC", "Focus Jump");

    companion object {
        fun fromCode(code: String?): NavMode =
            entries.firstOrNull { it.code == code } ?: POINTER
    }
}

enum class ZoomMode(val code: String, val label: String, val shortLabel: String) {
    TEXT("text", "Text Only", "Text"),
    PAGE("page", "Whole Page", "Page");

    companion object {
        val ZOOM_STEPS: List<Int> = listOf(75, 85, 100, 120, 140)

        fun fromCode(code: String?): ZoomMode =
            entries.firstOrNull { it.code == code } ?: TEXT

        fun nextZoomPercent(current: Int): Int {
            val idx = ZOOM_STEPS.indexOf(current)
            return if (idx >= 0) {
                ZOOM_STEPS[(idx + 1) % ZOOM_STEPS.size]
            } else {
                ZOOM_STEPS.firstOrNull { it > current } ?: ZOOM_STEPS.first()
            }
        }
    }
}

enum class NightMode(val code: String, val label: String) {
    SYSTEM("system", "System"),
    ON("on", "ON"),
    OFF("off", "OFF");

    companion object {
        fun fromCode(code: String?): NightMode =
            entries.firstOrNull { it.code == code } ?: SYSTEM

        fun next(current: NightMode): NightMode = when (current) {
            SYSTEM -> ON
            ON -> OFF
            OFF -> SYSTEM
        }
    }
}

enum class BottomBarMode(val code: String, val defaultLabel: String) {
    /** Dedicated OEM native navigation bar (only shown when detected device brand is supported). */
    OEM_NATIVE("oem_native", "Native Nav"),
    COMPACT_IMMERSIVE("compact_immersive", "Hide Sys Nav"),
    STANDARD("standard", "Standard");

    companion object {
        fun fromCode(code: String?, defaultMode: BottomBarMode): BottomBarMode {
            if (code == "sonim_native") return OEM_NATIVE
            return entries.firstOrNull { it.code == code } ?: defaultMode
        }
    }
}

enum class UserAgentMode(val code: String, val label: String, val uaString: String?) {
    MOBILE(
        "mobile",
        "Mobile (Default)",
        null
    ),
    DESKTOP(
        "desktop",
        "Desktop",
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    ),
    OPERA_MINI(
        "opera_mini",
        "Opera Mini Classic",
        "Opera/9.80 (J2ME/MIDP; Opera Mini/8.0.35158/37.8069; U; en) Presto/2.12.423 Version/12.16"
    );

    companion object {
        fun fromCode(code: String?): UserAgentMode =
            entries.firstOrNull { it.code == code } ?: MOBILE
    }
}

enum class SearchEngine(val code: String, val label: String, val queryUrlPrefix: String) {
    BING("bing", "Bing", "https://www.bing.com/search?q="),
    GOOGLE("google", "Google", "https://www.google.com/search?q="),
    DDG_LITE("ddg_lite", "DDG Lite", "https://lite.duckduckgo.com/lite/?q="),
    BAIDU("baidu", "Baidu", "https://m.baidu.com/s?word="),
    FROGFIND("frogfind", "FrogFind", "http://frogfind.com/?q=");

    companion object {
        fun fromCode(code: String?): SearchEngine =
            entries.firstOrNull { it.code == code } ?: DDG_LITE
    }
}

data class SpeedDialItem(
    val slot: Int, // 1..9
    val title: String,
    val url: String
)

data class BookmarkItem(
    val id: Long,
    val title: String,
    val url: String,
    val createdAt: Long
)

data class HistoryItem(
    val id: Long,
    val title: String,
    val url: String,
    val visitedAt: Long
)

data class DownloadItem(
    val id: Long,
    val systemDownloadId: Long,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val createdAt: Long
)
