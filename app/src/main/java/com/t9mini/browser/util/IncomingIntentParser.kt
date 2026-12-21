package com.t9mini.browser.util

import android.app.SearchManager
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import com.t9mini.browser.data.SearchEngine

/**
 * Pure, unit-testable parser for incoming Android intents (`VIEW`, `WEB_SEARCH`, `SEND`,
 * and Android Custom Tabs launches carrying `EXTRA_SESSION`).
 */
object IncomingIntentParser {

    sealed class IncomingTarget {
        data class CustomTab(val url: String) : IncomingTarget()
        data class BrowserUrl(val url: String, val isExternal: Boolean = true) : IncomingTarget()
        data object None : IncomingTarget()
    }

    private val HTTP_URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ')', ']', '}', ';', '\'', '"', '>', '!')

    fun parse(intent: Intent?, searchEngine: SearchEngine = SearchEngine.DDG_LITE): IncomingTarget {
        if (intent == null) return IncomingTarget.None
        return parse(
            action = intent.action,
            dataUrl = intent.dataString,
            hasCustomTabSession = intent.hasExtra(CustomTabsIntent.EXTRA_SESSION),
            searchQuery = intent.getStringExtra(SearchManager.QUERY),
            sharedText = intent.getStringExtra(Intent.EXTRA_TEXT),
            searchEngine = searchEngine
        )
    }

    fun parse(
        action: String?,
        dataUrl: String?,
        hasCustomTabSession: Boolean,
        searchQuery: String?,
        sharedText: String?,
        searchEngine: SearchEngine = SearchEngine.DDG_LITE
    ): IncomingTarget {
        return when (action) {
            Intent.ACTION_VIEW -> {
                val url = dataUrl?.trim().orEmpty()
                if (!isHttpOrHttps(url)) return IncomingTarget.None
                if (hasCustomTabSession) {
                    IncomingTarget.CustomTab(url)
                } else {
                    IncomingTarget.BrowserUrl(url, isExternal = true)
                }
            }
            Intent.ACTION_WEB_SEARCH -> {
                val q = searchQuery?.trim().orEmpty()
                if (q.isEmpty()) return IncomingTarget.None
                IncomingTarget.BrowserUrl(UrlNormalizer.normalize(q, searchEngine), isExternal = true)
            }
            Intent.ACTION_SEND -> {
                val text = sharedText?.trim().orEmpty()
                if (text.isEmpty()) return IncomingTarget.None
                val extractedUrl = extractFirstHttpUrl(text)
                val target = extractedUrl ?: UrlNormalizer.normalize(text, searchEngine)
                IncomingTarget.BrowserUrl(target, isExternal = true)
            }
            else -> IncomingTarget.None
        }
    }

    fun isHttpOrHttps(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    fun extractFirstHttpUrl(text: String): String? {
        val match = HTTP_URL_REGEX.find(text)?.value ?: return null
        return match.trimEnd(*TRAILING_PUNCTUATION).takeIf { isHttpOrHttps(it) && it.length > 8 }
    }
}
