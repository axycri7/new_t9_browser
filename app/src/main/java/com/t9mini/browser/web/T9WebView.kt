package com.t9mini.browser.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.AttributeSet
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.t9mini.browser.data.UserAgentMode

/**
 * Lightweight system WebView configured for API 22..36 non-touch T9 phones.
 * Injects nav_engine.js on page load for magnetic pointer snap, focus jump, and night mode.
 */
@SuppressLint("SetJavaScriptEnabled")
class T9WebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : WebView(context, attrs) {

    interface Listener {
        fun onPageStarted(url: String)
        fun onPageFinished(url: String, title: String)
        fun onProgressChanged(progress: Int)
        fun onTitleChanged(title: String)
        fun onEditingStateChanged(editing: Boolean)
        fun onFindMatches(activeOrdinal: Int, totalMatches: Int)
    }

    var listener: Listener? = null
    @Volatile
    var isEditingText: Boolean = false
        private set

    private var nightModeEnabled: Boolean = false
    private val defaultUserAgent: String = settings.userAgentString
    private val navScript: String by lazy {
        context.assets.open("nav_engine.js").bufferedReader().use { it.readText() }
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isVerticalScrollBarEnabled = true
        isHorizontalScrollBarEnabled = false
        scrollBarStyle = SCROLLBARS_INSIDE_OVERLAY

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        addJavascriptInterface(NavJsBridge(), "T9Bridge")

        setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            listener?.onFindMatches(activeMatchOrdinal, numberOfMatches)
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase()
                return scheme != "http" && scheme != "https" && scheme != "about"
            }

            @Deprecated("API 22-23 compatibility")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                val lower = url.lowercase()
                return !lower.startsWith("http://") && !lower.startsWith("https://") && !lower.startsWith("about:")
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                isEditingText = false
                listener?.onEditingStateChanged(false)
                listener?.onPageStarted(url)
            }

            override fun onPageFinished(view: WebView, url: String) {
                injectNavEngine()
                applyNightModeJs(nightModeEnabled)
                listener?.onPageFinished(url, view.title.orEmpty())
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                listener?.onProgressChanged(newProgress)
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                listener?.onTitleChanged(title.orEmpty())
            }
        }
    }

    fun injectNavEngine() {
        evaluateJavascript(navScript, null)
    }

    fun applySettings(
        nightMode: Boolean,
        textZoomPercent: Int,
        uaMode: UserAgentMode,
        blockImages: Boolean
    ) {
        nightModeEnabled = nightMode
        setBackgroundColor(if (nightMode) Color.parseColor("#121418") else Color.WHITE)
        settings.textZoom = textZoomPercent.coerceIn(75, 160)
        settings.userAgentString = uaMode.uaString ?: defaultUserAgent
        settings.loadsImagesAutomatically = !blockImages
        settings.blockNetworkImage = blockImages
        applyNightModeJs(nightMode)
    }

    fun applyNightModeJs(enabled: Boolean) {
        nightModeEnabled = enabled
        evaluateJavascript("if (window.__t9Nav) window.__t9Nav.setNightMode($enabled);", null)
    }

    fun clearFocusRing() {
        evaluateJavascript("if (window.__t9Nav) window.__t9Nav.clearFocusRing();", null)
    }

    inner class NavJsBridge {
        @JavascriptInterface
        fun onEditingChanged(editing: Boolean) {
            isEditingText = editing
            post { listener?.onEditingStateChanged(editing) }
        }
    }
}
