package com.t9mini.browser.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.os.SystemClock
import android.text.InputType
import android.util.AttributeSet
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.t9mini.browser.data.UserAgentMode
import com.t9mini.browser.data.ZoomMode
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight system WebView configured for API 22..36 non-touch T9 phones.
 * Uses native Android WebView APIs for zoom, dark mode, text-input detection, synthetic taps,
 * multi-window OAuth popups, cookies, file uploads, web permissions, and fullscreen video.
 * Keeps `nav_engine.js` a thin read-only geometry helper; the only JS interface is a
 * single-use token-gated blob download bridge (`__t9Blob`).
 */
@SuppressLint("SetJavaScriptEnabled")
class T9WebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : WebView(context, attrs) {

    interface Listener {
        fun onPageStarted(url: String) {}
        fun onPageFinished(url: String, title: String) {}
        fun onProgressChanged(progress: Int) {}
        fun onTitleChanged(title: String) {}
        fun onFaviconReceived(url: String, icon: Bitmap) {}
        fun onTouchIconUrlReceived(pageUrl: String, iconUrl: String) {}
        fun onEditingStateChanged(editing: Boolean) {}
        fun onFindMatches(activeOrdinal: Int, totalMatches: Int) {}
        fun onScrollChanged(scrollY: Int, oldScrollY: Int) {}
        fun onDownloadRequested(
            url: String,
            userAgent: String,
            contentDisposition: String,
            mimeType: String,
            referer: String? = null
        ) {}
        fun onBlobDataReady(dataUri: String, suggestedFileName: String, mimeType: String) {}
        fun onShouldOverrideUrlLoading(url: String, isRedirect: Boolean): Boolean = false
        fun onSslError(handler: SslErrorHandler, error: SslError): Boolean = false
        fun onHttpAuthRequested(host: String, realm: String, handler: HttpAuthHandler): Boolean = false
        fun onCreateWindowRequested(isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean = false
        fun onCloseWindowRequested() {}
        fun onJsAlert(url: String?, message: String, result: JsResult): Boolean = false
        fun onJsConfirm(url: String?, message: String, result: JsResult): Boolean = false
        fun onJsPrompt(url: String?, message: String, defaultValue: String?, result: JsPromptResult): Boolean = false
        fun onJsBeforeUnload(url: String?, message: String, result: JsResult): Boolean = false
        fun onShowFileChooser(filePathCallback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean = false
        fun onWebPermissionRequested(request: PermissionRequest): Boolean = false
        fun onGeolocationPermissionRequested(origin: String, callback: GeolocationPermissions.Callback): Boolean = false
        fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {}
        fun onHideCustomView() {}
        fun onHttpsFallbackToHttp(httpUrl: String) {}
    }

    private data class BlobMeta(
        val fileName: String,
        val mimeType: String,
        val createdAtMs: Long
    )

    private inner class BlobDownloadBridge {
        @JavascriptInterface
        fun onBlobData(token: String, dataUri: String) {
            val meta = pendingBlobTokens.remove(token) ?: return
            if (System.currentTimeMillis() - meta.createdAtMs > BLOB_TOKEN_TTL_MS) return
            if (!dataUri.startsWith("data:", ignoreCase = true)) return
            post {
                listener?.onBlobDataReady(dataUri, meta.fileName, meta.mimeType)
            }
        }
    }

    var listener: Listener? = null
    @Volatile
    var isEditingText: Boolean = false
        private set

    private var nightModeEnabled: Boolean = false
    private var singleColumnEnabled: Boolean = true
    private var activeZoomMode: ZoomMode = ZoomMode.TEXT
    private var activeZoomPercent: Int = 100
    private var clearHistoryOnNextPage: Boolean = false
    private var pendingHttpFallbackUrl: String? = null
    private val pendingBlobTokens = ConcurrentHashMap<String, BlobMeta>()

    /** Live WebView physical-px / CSS-px scale tracked natively via WebViewClient.onScaleChanged. */
    var currentWebScale: Float = resources.displayMetrics.density.coerceAtLeast(1f)
        private set
    private var expectedWebScale: Float = currentWebScale
    private var pageFloorScale: Float = currentWebScale
    private val defaultUserAgent: String = sanitizeMobileUserAgent(settings.userAgentString.orEmpty())
    private val navScript: String by lazy {
        context.assets.open("nav_engine.js").bufferedReader().use { it.readText() }
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isVerticalScrollBarEnabled = true
        isHorizontalScrollBarEnabled = true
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
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            setGeolocationEnabled(true)
            allowContentAccess = true
            allowFileAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = defaultUserAgent
        }

        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)
        }

        addJavascriptInterface(BlobDownloadBridge(), BLOB_BRIDGE_NAME)

        setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            listener?.onFindMatches(activeMatchOrdinal, numberOfMatches)
        }

        setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, _ ->
            if (downloadUrl.startsWith("blob:", ignoreCase = true)) {
                startBlobDownload(downloadUrl, contentDisposition, mimetype)
            } else {
                listener?.onDownloadRequested(
                    url = downloadUrl,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimetype,
                    referer = this.url
                )
            }
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val targetUrl = request.url?.toString() ?: return false
                val isRedirect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    request.isRedirect
                } else {
                    false
                }
                return listener?.onShouldOverrideUrlLoading(targetUrl, isRedirect) == true
            }

            @Deprecated("API 22-23 compatibility")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                return listener?.onShouldOverrideUrlLoading(url, false) == true
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                if (triggerHttpFallbackIfEligible(view, error.url)) {
                    handler.cancel()
                    return
                }
                val handled = listener?.onSslError(handler, error) == true
                if (!handled) {
                    handler.cancel()
                }
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView,
                handler: HttpAuthHandler,
                host: String,
                realm: String
            ) {
                val handled = listener?.onHttpAuthRequested(host, realm, handler) == true
                if (!handled) {
                    handler.cancel()
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val code = error.errorCode
                    val isHttpsConnectFailure = code == ERROR_CONNECT ||
                        code == ERROR_TIMEOUT ||
                        code == ERROR_FAILED_SSL_HANDSHAKE
                    if (isHttpsConnectFailure && triggerHttpFallbackIfEligible(view, request.url.toString())) {
                        return
                    }
                }
                super.onReceivedError(view, request, error)
            }

            @Deprecated("API 22 compatibility")
            override fun onReceivedError(view: WebView, errorCode: Int, description: String?, failingUrl: String?) {
                val isHttpsConnectFailure = errorCode == ERROR_CONNECT ||
                    errorCode == ERROR_TIMEOUT ||
                    errorCode == ERROR_FAILED_SSL_HANDSHAKE
                if (isHttpsConnectFailure && triggerHttpFallbackIfEligible(view, failingUrl)) {
                    return
                }
                @Suppress("DEPRECATION")
                super.onReceivedError(view, errorCode, description, failingUrl)
            }

            override fun onScaleChanged(view: WebView, oldScale: Float, newScale: Float) {
                if (newScale > 0.1f) {
                    currentWebScale = newScale
                    expectedWebScale = newScale
                }
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                isEditingText = false
                if (url == "about:blank") return
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val initial = if (activeZoomMode == ZoomMode.PAGE) {
                    (activeZoomPercent / 100f) * density
                } else {
                    density
                }
                currentWebScale = initial
                expectedWebScale = initial
                pageFloorScale = initial
                listener?.onEditingStateChanged(false)
                listener?.onPageStarted(url)
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                if (url == "about:blank") return
                pendingHttpFallbackUrl = null
                if (clearHistoryOnNextPage) {
                    clearHistoryOnNextPage = false
                    view.clearHistory()
                }
                injectNavEngine()
                applyNightMode(nightModeEnabled)
                applySingleColumnJs(singleColumnEnabled)
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (url == "about:blank") {
                    view.clearHistory()
                    return
                }
                pendingHttpFallbackUrl = null
                if (clearHistoryOnNextPage) {
                    clearHistoryOnNextPage = false
                    view.clearHistory()
                }
                injectNavEngine()
                applyNightMode(nightModeEnabled)
                applySingleColumnJs(singleColumnEnabled)
                applyNativePageZoomIfNeeded()
                listener?.onPageFinished(url, view.title.orEmpty())
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                listener?.onProgressChanged(newProgress)
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                if (view.url == "about:blank") return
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

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message
            ): Boolean {
                return listener?.onCreateWindowRequested(isDialog, isUserGesture, resultMsg) == true
            }

            override fun onCloseWindow(window: WebView) {
                listener?.onCloseWindowRequested()
            }

            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                return listener?.onJsAlert(url, message.orEmpty(), result) == true
            }

            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                return listener?.onJsConfirm(url, message.orEmpty(), result) == true
            }

            override fun onJsPrompt(
                view: WebView,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult
            ): Boolean {
                return listener?.onJsPrompt(url, message.orEmpty(), defaultValue, result) == true
            }

            override fun onJsBeforeUnload(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                return listener?.onJsBeforeUnload(url, message.orEmpty(), result) == true
            }

            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                return listener?.onShowFileChooser(filePathCallback, fileChooserParams) == true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val handled = listener?.onWebPermissionRequested(request) == true
                if (!handled) {
                    request.deny()
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                val handled = listener?.onGeolocationPermissionRequested(origin, callback) == true
                if (!handled) {
                    callback.invoke(origin, false, false)
                }
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                listener?.onShowCustomView(view, callback)
            }

            override fun onHideCustomView() {
                listener?.onHideCustomView()
            }
        }
    }

    private fun startBlobDownload(blobUrl: String, contentDisposition: String?, mimeType: String?) {
        val now = System.currentTimeMillis()
        pendingBlobTokens.entries.removeIf { now - it.value.createdAtMs > BLOB_TOKEN_TTL_MS }
        if (pendingBlobTokens.size >= MAX_PENDING_BLOBS) {
            val oldestKey = pendingBlobTokens.entries.minByOrNull { it.value.createdAtMs }?.key
            if (oldestKey != null) pendingBlobTokens.remove(oldestKey)
        }
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val guessedName = URLUtil.guessFileName(blobUrl, contentDisposition, resolvedMime)
        val token = UUID.randomUUID().toString()
        pendingBlobTokens[token] = BlobMeta(guessedName, resolvedMime, now)

        val quotedToken = JSONObject.quote(token)
        val quotedUrl = JSONObject.quote(blobUrl)
        val js = """
            (function() {
                fetch($quotedUrl)
                    .then(function(r) { return r.blob(); })
                    .then(function(b) {
                        var fr = new FileReader();
                        fr.onloadend = function() {
                            if (window.$BLOB_BRIDGE_NAME && typeof fr.result === 'string') {
                                window.$BLOB_BRIDGE_NAME.onBlobData($quotedToken, fr.result);
                            }
                        };
                        fr.readAsDataURL(b);
                    })
                    .catch(function() {});
            })();
        """.trimIndent()
        evaluateJavascript(js, null)
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (t != oldt || l != oldl) {
            listener?.onScrollChanged(t, oldt)
        }
    }

    fun injectNavEngine() {
        evaluateJavascript(navScript, null)
    }

    fun applySettings(
        nightMode: Boolean,
        zoomMode: ZoomMode,
        zoomPercent: Int,
        uaMode: UserAgentMode,
        blockImages: Boolean,
        singleColumn: Boolean
    ) {
        val prevZoomMode = activeZoomMode
        val prevZoomPercent = activeZoomPercent
        nightModeEnabled = nightMode
        singleColumnEnabled = singleColumn
        val clamped = zoomPercent.coerceIn(65, 160)
        activeZoomMode = zoomMode
        activeZoomPercent = clamped

        setBackgroundColor(if (nightMode) Color.parseColor("#121418") else Color.WHITE)
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        if (zoomMode == ZoomMode.PAGE) {
            settings.textZoom = 100
            val initialScale = if (clamped == 100) 0 else (clamped * density).toInt().coerceAtLeast(1)
            setInitialScale(initialScale)
        } else {
            settings.textZoom = clamped
            setInitialScale(0)
        }
        settings.userAgentString = uaMode.uaString ?: defaultUserAgent
        settings.useWideViewPort = !singleColumn
        settings.loadWithOverviewMode = !singleColumn
        settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
        settings.loadsImagesAutomatically = !blockImages
        settings.blockNetworkImage = blockImages
        applyNightMode(nightMode)
        applySingleColumnJs(singleColumn)

        val zoomChanged = (prevZoomMode != zoomMode) || (prevZoomPercent != clamped)
        if (zoomChanged && !url.isNullOrBlank()) {
            applyNativePageZoomIfNeeded()
        }
    }

    /**
     * Applies whole-page zoom natively through WebView.zoomBy / setInitialScale (zero JS overhead).
     * When switching back to Text mode or 100%, restores native 1.0x scale cleanly.
     */
    private fun applyNativePageZoomIfNeeded() {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val targetScale = if (activeZoomMode == ZoomMode.PAGE) {
            (activeZoomPercent / 100f) * density
        } else {
            density
        }
        if (targetScale < pageFloorScale - 0.02f && !url.isNullOrBlank()) {
            pageFloorScale = targetScale
            expectedWebScale = targetScale
            reload()
            return
        }
        val base = expectedWebScale.coerceAtLeast(0.1f)
        val factor = targetScale / base
        if (kotlin.math.abs(factor - 1f) >= 0.02f) {
            expectedWebScale = targetScale
            zoomBy(factor.coerceIn(0.01f, 100f))
            if (scrollX != 0) scrollTo(0, scrollY)
        }
    }

    /**
     * Applies webpage dark mode natively on API 29+ (avoiding JS CSS hacks where Chromium handles
     * `prefers-color-scheme` and algorithmic darkening natively), with JS fallback on API 22..28.
     */
    fun applyNightMode(enabled: Boolean) {
        nightModeEnabled = enabled
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                settings.isAlgorithmicDarkeningAllowed = enabled
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                @Suppress("DEPRECATION")
                settings.forceDark = if (enabled) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
            }
            else -> {
                evaluateJavascript("if (window.__t9Nav) window.__t9Nav.setNightMode($enabled);", null)
            }
        }
    }

    fun applySingleColumnJs(enabled: Boolean) {
        singleColumnEnabled = enabled
        evaluateJavascript("if (window.__t9Nav) window.__t9Nav.setSingleColumn($enabled);", null)
    }

    /**
     * Loads [url]. When [allowHttpFallback] is true (bare domain auto-prefixed with `https://`),
     * automatically falls back once to `http://` if HTTPS connection/SSL fails.
     * Explicit `https://` URLs never downgrade.
     */
    fun loadUrlWithFallback(url: String, allowHttpFallback: Boolean) {
        pendingHttpFallbackUrl = if (allowHttpFallback && url.startsWith("https://", ignoreCase = true)) {
            "http://" + url.substring("https://".length)
        } else {
            null
        }
        stopLoading()
        loadUrl(url)
    }

    private fun triggerHttpFallbackIfEligible(view: WebView, failingUrl: String?): Boolean {
        val fallback = pendingHttpFallbackUrl ?: return false
        if (failingUrl != null && !failingUrl.startsWith("https://", ignoreCase = true)) {
            return false
        }
        pendingHttpFallbackUrl = null
        listener?.onHttpsFallbackToHttp(fallback)
        view.post { view.loadUrl(fallback) }
        return true
    }

    /**
     * Clears the rendered webpage and back-forward stack when returning to Speed Dial,
     * so opening another site starts clean without flashing or navigating back into the old site.
     */
    fun resetForSpeedDial() {
        stopLoading()
        pendingHttpFallbackUrl = null
        pendingBlobTokens.clear()
        isEditingText = false
        clearHistoryOnNextPage = true
        clearHistory()
        loadUrl("about:blank")
    }

    fun clearFocusRing() {
        evaluateJavascript("if (window.__t9Nav) window.__t9Nav.clearFocusRing();", null)
    }

    /**
     * Scrolls the WebView viewport natively in physical pixels (works reliably in all 4 directions
     * even under Whole-Page zoom or pages with zero links). Returns true if the viewport actually moved.
     */
    fun scrollViewportBy(dxPx: Int, dyPx: Int): Boolean {
        val oldX = scrollX
        val oldY = scrollY
        val maxX = (computeHorizontalScrollRange() - computeHorizontalScrollExtent()).coerceAtLeast(0)
        val maxY = (computeVerticalScrollRange() - computeVerticalScrollExtent()).coerceAtLeast(0)
        val targetX = (oldX + dxPx).coerceIn(0, maxX)
        val targetY = (oldY + dyPx).coerceIn(0, maxY)
        if (targetX == oldX && targetY == oldY) return false
        scrollTo(targetX, targetY)
        return scrollX != oldX || scrollY != oldY
    }

    /**
     * Natively scrolls the WebView just enough to keep a focused document-space target comfortably
     * visible inside the viewport without relying on asynchronous JS `scrollIntoView()`.
     */
    fun scrollViewportToReveal(target: WebTargetInfo) {
        if (target.isFixed || !target.isDocCoords || width <= 0 || height <= 0) return
        val scale = currentWebScale.coerceAtLeast(0.5f)
        val marginPx = (24f * resources.displayMetrics.density).toInt()

        val elLeft = (target.leftCss * scale).toInt()
        val elTop = (target.topCss * scale).toInt()
        val elRight = (target.rightCss * scale).toInt()
        val elBottom = (target.bottomCss * scale).toInt()

        var dx = 0
        var dy = 0
        if (elTop < scrollY + marginPx) {
            dy = elTop - marginPx - scrollY
        } else if (elBottom > scrollY + height - marginPx) {
            dy = elBottom + marginPx - (scrollY + height)
        }
        if (elLeft < scrollX + marginPx) {
            dx = elLeft - marginPx - scrollX
        } else if (elRight > scrollX + width - marginPx && (elRight - elLeft) < width) {
            dx = elRight + marginPx - (scrollX + width)
        }
        if (dx != 0 || dy != 0) {
            scrollViewportBy(dx, dy)
        }
    }

    override fun goBack() {
        clearEditingState()
        super.goBack()
    }

    override fun goForward() {
        clearEditingState()
        super.goForward()
    }

    private fun clearEditingState() {
        if (isEditingText) {
            isEditingText = false
            listener?.onEditingStateChanged(false)
        }
    }

    /**
     * Dispatches a real SOURCE_TOUCHSCREEN tap gesture into WebView at view coordinates with
     * monotonic timestamps and a short realistic press duration so Chromium and JS touch handlers
     * treat it identically to a finger tap.
     */
    fun dispatchSyntheticTap(viewX: Float, viewY: Float, expectTextInput: Boolean) {
        if (!hasFocus()) {
            requestFocus()
        }
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, viewX, viewY, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        dispatchTouchEvent(down)
        down.recycle()

        postDelayed({
            val upTime = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, viewX, viewY, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            dispatchTouchEvent(up)
            up.recycle()

            if (expectTextInput) {
                isEditingText = true
                listener?.onEditingStateChanged(true)
                postDelayed({
                    requestFocus()
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                }, 40L)
            }
        }, 30L)
    }

    /**
     * Native Android IME hook: Chromium invokes this whenever any editable element (including
     * Shadow DOM and cross-origin iframes) gains or loses text-input focus.
     */
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val ic = super.onCreateInputConnection(outAttrs)
        val editingNow = ic != null && outAttrs.inputType != InputType.TYPE_NULL
        updateEditingState(editingNow)
        return ic
    }

    private fun updateEditingState(editing: Boolean) {
        if (isEditingText == editing) return
        isEditingText = editing
        post {
            listener?.onEditingStateChanged(editing)
        }
    }

    fun exitTextInput() {
        updateEditingState(false)
        evaluateJavascript("if (document.activeElement) document.activeElement.blur();", null)
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }

    companion object {
        private const val BLOB_BRIDGE_NAME = "__t9Blob"
        private const val BLOB_TOKEN_TTL_MS = 60_000L
        private const val MAX_PENDING_BLOBS = 8

        private val WV_TOKEN_REGEX = Regex(";\\s*wv\\b", RegexOption.IGNORE_CASE)
        private val VERSION_TOKEN_REGEX = Regex("\\bVersion/\\d+(?:\\.\\d+)*\\s*", RegexOption.IGNORE_CASE)
        private val MULTI_SPACE_REGEX = Regex(" {2,}")

        /**
         * Strips Android WebView markers (`; wv` and `Version/x.y`) from the system WebView UA
         * so OAuth2 providers (Google, GitHub, Microsoft, etc.) present a standard mobile Chrome flow.
         */
        fun sanitizeMobileUserAgent(rawUa: String): String {
            if (rawUa.isBlank()) return rawUa
            return rawUa
                .replace(WV_TOKEN_REGEX, "")
                .replace(VERSION_TOKEN_REGEX, "")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
        }
    }
}
