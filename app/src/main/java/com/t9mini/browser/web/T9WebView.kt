package com.t9mini.browser.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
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
        fun onFaviconReceived(url: String, icon: Bitmap)
        fun onTouchIconUrlReceived(pageUrl: String, iconUrl: String)
        fun onEditingStateChanged(editing: Boolean)
        fun onFindMatches(activeOrdinal: Int, totalMatches: Int)
        fun onScrollChanged(scrollY: Int, oldScrollY: Int)
        fun onDownloadRequested(url: String, userAgent: String, contentDisposition: String, mimeType: String)
    }

    var listener: Listener? = null
    @Volatile
    var isEditingText: Boolean = false
        private set

    private var nightModeEnabled: Boolean = false
    private var singleColumnEnabled: Boolean = true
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

        setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            listener?.onDownloadRequested(url, userAgent, contentDisposition, mimetype)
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

            override fun onPageCommitVisible(view: WebView, url: String) {
                injectNavEngine()
                applyNightModeJs(nightModeEnabled)
                applySingleColumnJs(singleColumnEnabled)
            }

            override fun onPageFinished(view: WebView, url: String) {
                injectNavEngine()
                applyNightModeJs(nightModeEnabled)
                applySingleColumnJs(singleColumnEnabled)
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

            override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
                val url = view.url
                if (icon != null && !url.isNullOrBlank()) {
                    listener?.onFaviconReceived(url, icon)
                }
            }

            override fun onReceivedTouchIconUrl(view: WebView, url: String?, precomposed: Boolean) {
                val pageUrl = view.url
                if (!url.isNullOrBlank() && !pageUrl.isNullOrBlank()) {
                    listener?.onTouchIconUrlReceived(pageUrl, url)
                }
            }
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (t != oldt) {
            listener?.onScrollChanged(t, oldt)
        }
    }

    fun injectNavEngine() {
        evaluateJavascript(navScript, null)
    }

    fun applySettings(
        nightMode: Boolean,
        textZoomPercent: Int,
        uaMode: UserAgentMode,
        blockImages: Boolean,
        singleColumn: Boolean
    ) {
        nightModeEnabled = nightMode
        singleColumnEnabled = singleColumn
        setBackgroundColor(if (nightMode) Color.parseColor("#121418") else Color.WHITE)
        settings.textZoom = textZoomPercent.coerceIn(75, 160)
        settings.userAgentString = uaMode.uaString ?: defaultUserAgent
        settings.useWideViewPort = !singleColumn
        settings.loadsImagesAutomatically = !blockImages
        settings.blockNetworkImage = blockImages
        applyNightModeJs(nightMode)
        applySingleColumnJs(singleColumn)
    }

    fun applyNightModeJs(enabled: Boolean) {
        nightModeEnabled = enabled
        evaluateJavascript("if (window.__t9Nav) window.__t9Nav.setNightMode($enabled);", null)
    }

    fun applySingleColumnJs(enabled: Boolean) {
        singleColumnEnabled = enabled
        evaluateJavascript("if (window.__t9Nav) window.__t9Nav.setSingleColumn($enabled);", null)
    }

    fun clearFocusRing() {
        evaluateJavascript("if (window.__t9Nav) window.__t9Nav.clearFocusRing();", null)
    }

    /**
     * Dispatches a real touch gesture into WebView at view coordinates so Chromium binds
     * Android InputMethodManager properly when activating inputs (e.g. search boxes).
     */
    fun dispatchSyntheticTap(viewX: Float, viewY: Float, expectTextInput: Boolean) {
        requestFocus()
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, viewX, viewY, 0)
        val up = MotionEvent.obtain(downTime, downTime + 45L, MotionEvent.ACTION_UP, viewX, viewY, 0)
        dispatchTouchEvent(down)
        dispatchTouchEvent(up)
        down.recycle()
        up.recycle()

        if (expectTextInput) {
            isEditingText = true
            listener?.onEditingStateChanged(true)
            postDelayed({
                requestFocus()
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
            }, 60L)
        }
    }

    fun exitTextInput() {
        isEditingText = false
        listener?.onEditingStateChanged(false)
        evaluateJavascript("if (document.activeElement) document.activeElement.blur();", null)
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }

    inner class NavJsBridge {
        @JavascriptInterface
        fun onEditingChanged(editing: Boolean) {
            isEditingText = editing
            post { listener?.onEditingStateChanged(editing) }
        }
    }
}
