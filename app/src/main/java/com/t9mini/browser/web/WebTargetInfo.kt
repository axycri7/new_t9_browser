package com.t9mini.browser.web

import org.json.JSONObject

data class CssRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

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
    val cyCss: Float,
    val rectsCss: List<CssRect> = listOf(CssRect(leftCss, topCss, rightCss, bottomCss)),
    val isFixed: Boolean = false,
    val isDocCoords: Boolean = false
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
                val left = obj.optDouble("left", 0.0).toFloat()
                val top = obj.optDouble("top", 0.0).toFloat()
                val right = obj.optDouble("right", 0.0).toFloat()
                val bottom = obj.optDouble("bottom", 0.0).toFloat()

                val parsedRects = ArrayList<CssRect>()
                val arr = obj.optJSONArray("rects")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONArray(i) ?: continue
                        if (item.length() >= 4) {
                            val rl = item.optDouble(0, 0.0).toFloat()
                            val rt = item.optDouble(1, 0.0).toFloat()
                            val rr = item.optDouble(2, 0.0).toFloat()
                            val rb = item.optDouble(3, 0.0).toFloat()
                            if (rr > rl && rb > rt) {
                                parsedRects.add(CssRect(rl, rt, rr, rb))
                            }
                        }
                    }
                }
                if (parsedRects.isEmpty()) {
                    parsedRects.add(CssRect(left, top, right, bottom))
                }

                WebTargetInfo(
                    kind = obj.optString("kind", "link"),
                    href = obj.optString("href", ""),
                    text = obj.optString("text", ""),
                    imgSrc = obj.optString("imgSrc", ""),
                    leftCss = left,
                    topCss = top,
                    rightCss = right,
                    bottomCss = bottom,
                    cxCss = obj.optDouble("cx", 0.0).toFloat(),
                    cyCss = obj.optDouble("cy", 0.0).toFloat(),
                    rectsCss = parsedRects,
                    isFixed = obj.optBoolean("fixed", false),
                    isDocCoords = obj.optBoolean("docCoords", false)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
