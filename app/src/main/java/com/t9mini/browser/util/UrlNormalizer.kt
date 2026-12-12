package com.t9mini.browser.util

import java.net.URLEncoder

object UrlNormalizer {

    const val SPEED_DIAL_URL = "t9mini://speeddial"

    private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$")
    private val HOST_REGEX = Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(:\\d+)?(/.*)?$")
    private val LOCALHOST_REGEX = Regex("^localhost(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE)

    fun normalize(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return SPEED_DIAL_URL
        if (trimmed.equals("about:blank", ignoreCase = true)) return "about:blank"
        if (trimmed.startsWith("t9mini://", ignoreCase = true)) return trimmed
        if (SCHEME_REGEX.matches(trimmed)) return trimmed

        val hasWhitespace = trimmed.any { it.isWhitespace() }
        if (!hasWhitespace) {
            if (IPV4_REGEX.matches(trimmed) || LOCALHOST_REGEX.matches(trimmed)) {
                return "http://$trimmed"
            }
            if (HOST_REGEX.matches(trimmed)) {
                return "https://$trimmed"
            }
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return "https://lite.duckduckgo.com/lite/?q=$encoded"
    }

    fun displayHost(url: String): String {
        if (url == SPEED_DIAL_URL) return "Speed Dial"
        return url
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .trimEnd('/')
    }
}
