package com.t9mini.browser.util

import com.t9mini.browser.data.SearchEngine
import java.net.URLEncoder

object UrlNormalizer {

    const val SPEED_DIAL_URL = "t9mini://speeddial"

    data class NormalizedUrl(
        val url: String,
        /** True only when a bare domain was auto-prefixed with `https://` (eligible for HTTP fallback). */
        val autoUpgradedHttps: Boolean = false
    )

    private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?([/?#].*)?$")
    private val HOST_REGEX = Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(:\\d+)?([/?#].*)?$")
    private val TLD_HOST_REGEX = Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)*\\.[a-zA-Z]{2,24}(:\\d+)?([/?#].*)?$")
    private val LOCALHOST_REGEX = Regex("^localhost(:\\d+)?([/?#].*)?$", RegexOption.IGNORE_CASE)
    private val DOT_SPACE_REGEX = Regex("\\s*\\.\\s*")
    private val SCHEME_SPACE_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*://)\\s+")

    fun normalize(rawInput: String, searchEngine: SearchEngine = SearchEngine.DDG_LITE): String =
        normalizeDetailed(rawInput, searchEngine).url

    fun normalizeDetailed(
        rawInput: String,
        searchEngine: SearchEngine = SearchEngine.DDG_LITE
    ): NormalizedUrl {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return NormalizedUrl(SPEED_DIAL_URL)
        if (trimmed.equals("about:blank", ignoreCase = true)) return NormalizedUrl("about:blank")
        if (trimmed.startsWith("t9mini://", ignoreCase = true)) return NormalizedUrl(trimmed)

        // Clean stray T9 IME spaces right after an explicit scheme or around host dots (e.g. "https://cn. bing.com")
        val schemeFixed = SCHEME_SPACE_REGEX.replace(trimmed, "$1")
        if (SCHEME_REGEX.matches(schemeFixed)) {
            val idx = schemeFixed.indexOf("://")
            val schemePart = schemeFixed.substring(0, idx + 3)
            val rest = schemeFixed.substring(idx + 3)
            val cleanedRest = if (rest.contains('.')) DOT_SPACE_REGEX.replace(rest, ".") else rest
            return NormalizedUrl(schemePart + cleanedRest, autoUpgradedHttps = false)
        }

        // Handle bare domains / IPv4 / localhost (including T9 auto-space after '.', e.g. "cn. bing. com")
        val compactDots = if (trimmed.contains('.')) DOT_SPACE_REGEX.replace(trimmed, ".") else trimmed
        val hasWhitespace = compactDots.any { it.isWhitespace() }
        if (!hasWhitespace) {
            if (IPV4_REGEX.matches(compactDots) || LOCALHOST_REGEX.matches(compactDots)) {
                return NormalizedUrl("http://$compactDots", autoUpgradedHttps = false)
            }
            val hadSpacesBeforeCompact = trimmed.any { it.isWhitespace() }
            val matchesDomain = if (hadSpacesBeforeCompact) {
                TLD_HOST_REGEX.matches(compactDots)
            } else {
                HOST_REGEX.matches(compactDots)
            }
            if (matchesDomain) {
                return NormalizedUrl("https://$compactDots", autoUpgradedHttps = true)
            }
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return NormalizedUrl(searchEngine.queryUrlPrefix + encoded, autoUpgradedHttps = false)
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
