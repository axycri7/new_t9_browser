package com.t9mini.browser.web

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.WebView

/**
 * Classifies and dispatches non-web navigations and OAuth2 callbacks (custom URI schemes,
 * `intent://` links with `browser_fallback_url`, and verified HTTPS App Links on API 30+).
 */
object ExternalUriRouter {

    enum class RouteAction {
        LOAD_IN_WEBVIEW,
        TRY_NATIVE_APP_LINK_ELSE_WEBVIEW,
        LAUNCH_INTENT_URI,
        LAUNCH_CUSTOM_SCHEME,
        BLOCK
    }

    private val SCHEME_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):.*")
    private val UTILITY_SCHEMES = setOf("tel", "mailto", "sms", "geo", "market")
    private val WEBVIEW_SCHEMES = setOf("about", "javascript", "data", "blob")
    private val BLOCKED_SCHEMES = setOf("file", "content", "android-app")

    fun extractScheme(url: String): String? =
        SCHEME_REGEX.matchEntire(url.trim())?.groupValues?.get(1)?.lowercase()

    fun extractHost(url: String): String? {
        val trimmed = url.trim()
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd < 0) return null
        val afterScheme = trimmed.substring(schemeEnd + 3)
        val authorityEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#')).let {
            if (it >= 0) it else afterScheme.length
        }
        val authority = afterScheme.substring(0, authorityEnd)
        val hostPort = authority.substringAfterLast('@')
        val host = if (hostPort.startsWith("[")) {
            hostPort.substringBefore(']') + "]"
        } else {
            hostPort.substringBefore(':')
        }
        return host.lowercase().takeIf { it.isNotBlank() }
    }

    fun isUtilityScheme(scheme: String?): Boolean =
        scheme != null && scheme.lowercase() in UTILITY_SCHEMES

    fun classifyUri(
        url: String,
        isRedirect: Boolean,
        isCustomTab: Boolean,
        currentHost: String?
    ): RouteAction {
        val scheme = extractScheme(url) ?: return RouteAction.BLOCK
        return when (scheme) {
            "http", "https" -> {
                val targetHost = extractHost(url)
                val crossHostInCustomTab = isCustomTab &&
                    !currentHost.isNullOrBlank() &&
                    !targetHost.isNullOrBlank() &&
                    !currentHost.equals(targetHost, ignoreCase = true)
                if (isRedirect || crossHostInCustomTab) {
                    RouteAction.TRY_NATIVE_APP_LINK_ELSE_WEBVIEW
                } else {
                    RouteAction.LOAD_IN_WEBVIEW
                }
            }
            in WEBVIEW_SCHEMES -> RouteAction.LOAD_IN_WEBVIEW
            in BLOCKED_SCHEMES -> RouteAction.BLOCK
            "intent" -> RouteAction.LAUNCH_INTENT_URI
            else -> RouteAction.LAUNCH_CUSTOM_SCHEME
        }
    }

    /**
     * Handles URL overrides from `WebViewClient.shouldOverrideUrlLoading`.
     * Returns `true` if handled/blocked externally (WebView must not load the URL).
     */
    fun handleExternalNavigation(
        activity: Activity,
        webView: WebView,
        url: String,
        isRedirect: Boolean,
        isCustomTab: Boolean,
        onToast: (String) -> Unit,
        onOAuthCallbackDispatched: () -> Unit
    ): Boolean {
        val currentHost = extractHost(webView.url.orEmpty())
        val action = classifyUri(
            url = url,
            isRedirect = isRedirect,
            isCustomTab = isCustomTab,
            currentHost = currentHost
        )
        return when (action) {
            RouteAction.LOAD_IN_WEBVIEW -> false
            RouteAction.BLOCK -> true
            RouteAction.TRY_NATIVE_APP_LINK_ELSE_WEBVIEW -> {
                tryLaunchNativeAppLink(activity, url, onOAuthCallbackDispatched)
            }
            RouteAction.LAUNCH_INTENT_URI -> {
                handleIntentUri(activity, webView, url, onToast, onOAuthCallbackDispatched)
            }
            RouteAction.LAUNCH_CUSTOM_SCHEME -> {
                handleCustomScheme(activity, url, onToast, onOAuthCallbackDispatched)
            }
        }
    }

    private fun tryLaunchNativeAppLink(
        activity: Activity,
        url: String,
        onOAuthCallbackDispatched: () -> Unit
    ): Boolean {
        // Only API 30+ provides FLAG_ACTIVITY_REQUIRE_NON_BROWSER to prevent browser self-loops.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER or Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT)
        }
        return try {
            val resolved = intent.resolveActivity(activity.packageManager) ?: return false
            if (resolved.packageName == activity.packageName) return false
            activity.startActivity(intent)
            onOAuthCallbackDispatched()
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun handleIntentUri(
        activity: Activity,
        webView: WebView,
        rawUrl: String,
        onToast: (String) -> Unit,
        onOAuthCallbackDispatched: () -> Unit
    ): Boolean {
        val intent = runCatching {
            Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME)
        }.getOrNull() ?: return true

        // Sanitize untrusted web-supplied intent:// URIs against intent redirection attacks.
        intent.component = null
        intent.selector = null
        intent.addCategory(Intent.CATEGORY_BROWSABLE)

        val dataScheme = intent.data?.scheme?.lowercase()
        if (dataScheme == "file" || dataScheme == "content" || dataScheme == "android-app") {
            return true
        }
        if (intent.`package` == activity.packageName) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            intent.addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
        }

        try {
            activity.startActivity(intent)
            if (!isUtilityScheme(dataScheme)) {
                onOAuthCallbackDispatched()
            }
            return true
        } catch (_: ActivityNotFoundException) {
            val fallbackUrl = intent.getStringExtra("browser_fallback_url")
            val fallbackScheme = fallbackUrl?.let { extractScheme(it) }
            if (!fallbackUrl.isNullOrBlank() && (fallbackScheme == "http" || fallbackScheme == "https")) {
                webView.loadUrl(fallbackUrl)
                return true
            }
            val pkg = intent.`package`
            if (!pkg.isNullOrBlank()) {
                val marketOpened = runCatching {
                    activity.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
                            addCategory(Intent.CATEGORY_BROWSABLE)
                        }
                    )
                }.isSuccess
                if (marketOpened) return true
            }
            onToast("No app for link")
            return true
        } catch (_: Exception) {
            onToast("Cannot open external app")
            return true
        }
    }

    private fun handleCustomScheme(
        activity: Activity,
        url: String,
        onToast: (String) -> Unit,
        onOAuthCallbackDispatched: () -> Unit
    ): Boolean {
        val scheme = extractScheme(url)
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return true
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
            }
        }
        return try {
            activity.startActivity(intent)
            if (!isUtilityScheme(scheme)) {
                onOAuthCallbackDispatched()
            }
            true
        } catch (_: ActivityNotFoundException) {
            onToast("No app for ${scheme ?: "link"}")
            true
        } catch (_: Exception) {
            onToast("Cannot open ${scheme ?: "link"}")
            true
        }
    }
}
