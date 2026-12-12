package com.t9mini.browser.web

import org.json.JSONObject

/**
 * Metadata of the interactive DOM element currently snapped by the Virtual Pointer
 * or highlighted by Focus Jump mode.
 */
data class WebTargetInfo(
    val kind: String,
    val href: String,
    val text: String,
    val imgSrc: String,
    val leftCss: Float,
    val topCss: Float,
    val rightCss: Float,
    val bottomCss: Float,
    val cxCss: Float,
    val cyCss: Float
) {
    val hasLink: Boolean get() = href.startsWith("http://") || href.startsWith("https://")
    val hasImage: Boolean get() =
        imgSrc.startsWith("http://") || imgSrc.startsWith("https://") || imgSrc.startsWith("data:image/")

    companion object {
        fun parseFromJs(raw: String?): WebTargetInfo? {
            if (raw.isNullOrBlank() || raw == "null") return null
            return try {
                val unquoted = if (raw.startsWith("\"") && raw.endsWith("\"")) {
                    JSONObject("{\"v\":$raw}").getString("v")
                } else {
                    raw
                }
                val obj = JSONObject(unquoted)
                if (!obj.optBoolean("found", false)) return null
                WebTargetInfo(
                    kind = obj.optString("kind", "link"),
                    href = obj.optString("href", ""),
                    text = obj.optString("text", ""),
                    imgSrc = obj.optString("imgSrc", ""),
                    leftCss = obj.optDouble("left", 0.0).toFloat(),
                    topCss = obj.optDouble("top", 0.0).toFloat(),
                    rightCss = obj.optDouble("right", 0.0).toFloat(),
                    bottomCss = obj.optDouble("bottom", 0.0).toFloat(),
                    cxCss = obj.optDouble("cx", 0.0).toFloat(),
                    cyCss = obj.optDouble("cy", 0.0).toFloat()
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
