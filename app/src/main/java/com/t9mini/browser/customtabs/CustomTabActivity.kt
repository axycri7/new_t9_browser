package com.t9mini.browser.customtabs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Message
import android.view.KeyEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.t9mini.browser.MainActivity
import com.t9mini.browser.R
import com.t9mini.browser.data.BrowserDatabaseHelper
import com.t9mini.browser.data.BrowserPrefs
import com.t9mini.browser.data.DownloadHelper
import com.t9mini.browser.data.NavMode
import com.t9mini.browser.data.NightMode
import com.t9mini.browser.device.SoftkeyBarAdapter
import com.t9mini.browser.device.SoftkeyBarAdapterFactory
import com.t9mini.browser.input.KeyMapConfig
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.ui.AddressBarView
import com.t9mini.browser.ui.OperaMenuOverlay
import com.t9mini.browser.ui.SoftkeyBarView
import com.t9mini.browser.ui.navigation.SoftkeySpec
import com.t9mini.browser.util.UrlNormalizer
import com.t9mini.browser.web.PointerOverlayView
import com.t9mini.browser.web.T9WebView
import com.t9mini.browser.web.WebFeatureHost
import com.t9mini.browser.web.WebNavigationController
import java.util.ArrayDeque

/**
 * Lightweight, T9-friendly Android Custom Tab activity running inside the calling app's task
 * so OAuth2 flows (AppAuth-Android, MSAL, Firebase, etc.) can receive redirects via
 * custom schemes, `intent://`, or verified HTTPS App Links and return seamlessly to the caller.
 */
class CustomTabActivity : AppCompatActivity() {

    private lateinit var prefs: BrowserPrefs
    private lateinit var db: BrowserDatabaseHelper
    private lateinit var downloadHelper: DownloadHelper
    private lateinit var softkeyAdapter: SoftkeyBarAdapter
    private lateinit var navController: WebNavigationController
    private lateinit var featureHost: WebFeatureHost

    private lateinit var rootLayout: LinearLayout
    private lateinit var addressBar: AddressBarView
    private lateinit var webContainer: FrameLayout
    private lateinit var pointerOverlay: PointerOverlayView
    private lateinit var menuOverlay: OperaMenuOverlay
    private lateinit var softkeyBar: SoftkeyBarView

    private val webStack = ArrayDeque<T9WebView>()
    private var activeToast: Toast? = null
    private var activeUrl: String = ""
    private var activeTitle: String = ""
    private var activeLoading: Boolean = false
    private var activeProgress: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = BrowserPrefs(this)
        syncAppCompatNightMode()
        super.onCreate(savedInstanceState)

        val initialUrl = intent?.dataString
        if (initialUrl.isNullOrBlank() ||
            (!initialUrl.startsWith("http://", ignoreCase = true) &&
                !initialUrl.startsWith("https://", ignoreCase = true))
        ) {
            finish()
            return
        }

        db = BrowserDatabaseHelper(this)
        downloadHelper = DownloadHelper(this, db)
        softkeyAdapter = SoftkeyBarAdapterFactory.create(this, prefs.bottomBarMode)
        featureHost = WebFeatureHost(
            activity = this,
            isNightProvider = { isNightActive() },
            onToast = { toast(it) },
            onAfterFullscreenVideoChanged = { active ->
                if (!active) applySystemBarMode()
            }
        )

        buildViewHierarchy()
        setupSystemBarAdaptation()
        initNavigation()
        applyTheme()

        val initialWebView = createWebView()
        webStack.addLast(initialWebView)
        attachActiveWebView(initialWebView)
        activeUrl = initialUrl
        activeTitle = UrlNormalizer.displayHost(initialUrl)
        activeLoading = true
        activeProgress = 10
        syncAddressBar()
        refreshSoftkeys()
        initialWebView.loadUrl(initialUrl)
    }

    override fun onResume() {
        super.onResume()
        applySystemBarMode()
        activeWebView()?.onResume()
        refreshSoftkeys()
    }

    override fun onPause() {
        runCatching { CookieManager.getInstance().flush() }
        softkeyAdapter.onPause()
        activeWebView()?.onPause()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::softkeyAdapter.isInitialized) {
            applySystemBarMode()
            softkeyAdapter.onWindowFocusGained(rootLayout)
            refreshSoftkeys()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (prefs.nightMode == NightMode.SYSTEM && ::addressBar.isInitialized) {
            applyTheme()
        }
    }

    override fun onDestroy() {
        if (::featureHost.isInitialized) {
            featureHost.onDestroy()
        }
        while (webStack.isNotEmpty()) {
            val wv = webStack.removeLast()
            wv.stopLoading()
            wv.destroy()
        }
        if (::db.isInitialized) db.close()
        super.onDestroy()
    }

    private fun buildViewHierarchy() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
        }

        addressBar = AddressBarView(this).apply {
            onAddressClick = { showMenu() }
            onTabsClick = { openInMainBrowser() }
        }
        rootLayout.addView(addressBar)

        val contentHost = FrameLayout(this)
        webContainer = FrameLayout(this)
        pointerOverlay = PointerOverlayView(this)
        menuOverlay = OperaMenuOverlay(this).apply {
            onSelect = { item ->
                hide()
                handleMenuAction(item.id)
                refreshSoftkeys()
            }
            onRequestDismiss = {
                hide()
                refreshSoftkeys()
            }
        }

        val match = {
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        contentHost.addView(webContainer, match())
        contentHost.addView(pointerOverlay, match())
        contentHost.addView(menuOverlay, match())

        rootLayout.addView(
            contentHost,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        softkeyBar = SoftkeyBarView(this).apply {
            onLeftClick = { dispatchLogicalKey(LogicalKey.LEFT_SOFTKEY, KeyEvent.ACTION_DOWN) }
            onCenterClick = { dispatchLogicalKey(softkeyAdapter.centerTapKey, KeyEvent.ACTION_DOWN) }
            onRightClick = { dispatchLogicalKey(LogicalKey.RIGHT_SOFTKEY, KeyEvent.ACTION_DOWN) }
        }
        rootLayout.addView(softkeyBar)

        setContentView(rootLayout)
    }

    private fun setupSystemBarAdaptation() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val topInset = softkeyAdapter.computeTopInset(statusBars.top, fullscreen = false)
            val bottomInset = softkeyAdapter.computeBottomInset(navBars.bottom, ime.bottom, fullscreen = false)
            view.setPadding(
                maxOf(statusBars.left, navBars.left),
                topInset,
                maxOf(statusBars.right, navBars.right),
                bottomInset
            )
            insets
        }
        applySystemBarMode()
    }

    private fun applySystemBarMode() {
        softkeyAdapter.applyWindowMode(window, rootLayout, softkeyBar, fullscreen = false)
    }

    private fun initNavigation() {
        navController = WebNavigationController(
            pointerOverlay = pointerOverlay,
            onCenterLabelUpdate = { label ->
                if (!menuOverlay.isShowing()) {
                    softkeyAdapter.updateOkHint(softkeyBar, label)
                }
            },
            onContextMenuRequested = { showMenu() },
            onQuickZoomRequested = {},
            onTopBoundaryUp = {}
        )
        navController.setMode(prefs.navMode)
        navController.pageScrollKeysEnabled = prefs.pageScrollKeys
    }

    private fun createWebView(): T9WebView {
        return T9WebView(this).apply {
            applySettings(
                isNightActive(),
                prefs.zoomMode,
                prefs.zoomPercent,
                prefs.userAgentMode,
                prefs.blockImages,
                prefs.singleColumn
            )
            listener = createWebViewListener(this)
        }
    }

    private fun createWebViewListener(wv: T9WebView): T9WebView.Listener {
        return object : T9WebView.Listener {
            override fun onPageStarted(url: String) {
                if (wv !== activeWebView()) return
                activeUrl = url
                activeLoading = true
                activeProgress = 10
                navController.onPageStarted()
                syncAddressBar()
                refreshSoftkeys()
            }

            override fun onPageFinished(url: String, title: String) {
                if (wv !== activeWebView()) return
                activeUrl = url
                if (title.isNotBlank()) activeTitle = title
                activeLoading = false
                activeProgress = 0
                syncAddressBar()
                refreshSoftkeys()
                navController.onPageReady()
                if (!menuOverlay.isShowing()) wv.requestFocus()
            }

            override fun onProgressChanged(progress: Int) {
                if (wv !== activeWebView()) return
                activeProgress = progress
                addressBar.setProgress(progress)
            }

            override fun onTitleChanged(title: String) {
                if (wv !== activeWebView()) return
                activeTitle = title
                syncAddressBar()
            }

            override fun onEditingStateChanged(editing: Boolean) {
                if (wv === activeWebView()) refreshSoftkeys()
            }

            override fun onScrollChanged(scrollY: Int, oldScrollY: Int) {
                if (wv === activeWebView()) navController.onWebViewScrolled()
            }

            override fun onDownloadRequested(
                url: String,
                userAgent: String,
                contentDisposition: String,
                mimeType: String,
                referer: String?
            ) {
                val res = downloadHelper.enqueueDownload(
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                    isImage = mimeType.startsWith("image/", ignoreCase = true),
                    referer = referer
                )
                toast(res.message)
            }

            override fun onBlobDataReady(dataUri: String, suggestedFileName: String, mimeType: String) {
                val res = downloadHelper.saveDataUri(dataUri, suggestedFileName, mimeType)
                toast(res.message)
            }

            override fun onShouldOverrideUrlLoading(url: String, isRedirect: Boolean): Boolean {
                return featureHost.handleExternalNavigation(
                    webView = wv,
                    url = url,
                    isRedirect = isRedirect,
                    isCustomTab = true,
                    onOAuthCallbackDispatched = {
                        // Return control to the calling app cleanly after handing off OAuth2 callback
                        finish()
                    }
                )
            }

            override fun onSslError(handler: SslErrorHandler, error: SslError): Boolean =
                featureHost.handleSslError(handler, error)

            override fun onHttpAuthRequested(host: String, realm: String, handler: HttpAuthHandler): Boolean =
                featureHost.handleHttpAuth(host, realm, handler)

            override fun onCreateWindowRequested(
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message
            ): Boolean {
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                activeWebView()?.onPause()
                val popup = createWebView()
                webStack.addLast(popup)
                attachActiveWebView(popup)
                activeLoading = true
                activeProgress = 10
                syncAddressBar()
                refreshSoftkeys()
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindowRequested() {
                if (webStack.size > 1) {
                    closeTopPopup()
                } else {
                    finish()
                }
            }

            override fun onJsAlert(url: String?, message: String, result: JsResult): Boolean =
                featureHost.handleJsAlert(url, message, result)

            override fun onJsConfirm(url: String?, message: String, result: JsResult): Boolean =
                featureHost.handleJsConfirm(url, message, result, isBeforeUnload = false)

            override fun onJsPrompt(
                url: String?,
                message: String,
                defaultValue: String?,
                result: JsPromptResult
            ): Boolean = featureHost.handleJsPrompt(url, message, defaultValue, result)

            override fun onJsBeforeUnload(url: String?, message: String, result: JsResult): Boolean =
                featureHost.handleJsConfirm(url, message, result, isBeforeUnload = true)

            override fun onShowFileChooser(
                filePathCallback: ValueCallback<Array<Uri>>,
                params: WebChromeClient.FileChooserParams
            ): Boolean = featureHost.handleShowFileChooser(filePathCallback, params)

            override fun onWebPermissionRequested(request: PermissionRequest): Boolean =
                featureHost.handleWebPermissionRequest(request)

            override fun onGeolocationPermissionRequested(
                origin: String,
                callback: GeolocationPermissions.Callback
            ): Boolean = featureHost.handleGeolocationRequest(origin, callback)

            override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) =
                featureHost.showCustomView(view, callback)

            override fun onHideCustomView() = featureHost.hideCustomView()
        }
    }

    private fun attachActiveWebView(wv: T9WebView) {
        webContainer.removeAllViews()
        (wv.parent as? FrameLayout)?.removeView(wv)
        webContainer.addView(
            wv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        navController.attachWebView(wv, isSpeedDial = false)
        wv.onResume()
        wv.requestFocus()
    }

    private fun closeTopPopup() {
        if (webStack.size <= 1) {
            finish()
            return
        }
        val top = webStack.removeLast()
        top.stopLoading()
        top.destroy()
        val prev = webStack.last()
        attachActiveWebView(prev)
        activeUrl = prev.url.orEmpty()
        activeTitle = prev.title.orEmpty()
        activeLoading = false
        activeProgress = 0
        syncAddressBar()
        refreshSoftkeys()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val logical = KeyMapConfig.mapKeyCode(event.keyCode)
        if (logical == LogicalKey.CONSUME_NOOP) return true
        if (logical != LogicalKey.OTHER) {
            if (dispatchLogicalKey(logical, event.action, event.repeatCount)) {
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun dispatchLogicalKey(key: LogicalKey, action: Int, repeatCount: Int = 0): Boolean {
        if (featureHost.isFullscreenVideoActive) {
            if (key == LogicalKey.RIGHT_SOFTKEY) {
                if (action == KeyEvent.ACTION_DOWN) featureHost.exitFullscreenVideo()
                return true
            }
            return false
        }
        if (menuOverlay.isShowing()) {
            return if (action == KeyEvent.ACTION_DOWN) {
                menuOverlay.handleKeyDown(key)
            } else {
                true
            }
        }
        val wv = activeWebView() ?: return false
        if (wv.isEditingText) {
            if (key == LogicalKey.CENTER_SOFTKEY) return true
            if (action == KeyEvent.ACTION_DOWN && key == LogicalKey.RIGHT_SOFTKEY) {
                wv.exitTextInput()
                return true
            }
            if (action == KeyEvent.ACTION_UP && key == LogicalKey.RIGHT_SOFTKEY) return true
            return false
        }
        if (key == LogicalKey.LEFT_SOFTKEY) {
            if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) showMenu()
            return true
        }
        if (key == LogicalKey.CENTER_SOFTKEY) {
            if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) reloadOrStop()
            return true
        }
        if (key == LogicalKey.RIGHT_SOFTKEY) {
            if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) handleBack()
            return true
        }
        return navController.handleKeyEvent(key, action)
    }

    private fun showMenu() {
        val wv = activeWebView()
        val items = ArrayList<OperaMenuOverlay.MenuItem>()
        items.add(
            OperaMenuOverlay.MenuItem(
                "reload",
                if (activeLoading) "Stop" else "Reload",
                "",
                R.drawable.ic_refresh
            )
        )
        if (wv?.canGoForward() == true) {
            items.add(OperaMenuOverlay.MenuItem("forward", "Forward", "", R.drawable.ic_forward))
        }
        items.add(OperaMenuOverlay.MenuItem("open_browser", "Open in T9Mini", "", R.drawable.ic_globe))
        items.add(OperaMenuOverlay.MenuItem("copy_url", "Copy URL", "", R.drawable.ic_copy))
        items.add(OperaMenuOverlay.MenuItem("share", "Share Page", "", R.drawable.ic_forward))
        items.add(
            OperaMenuOverlay.MenuItem(
                "nav_mode",
                if (prefs.navMode == NavMode.POINTER) "Switch to Focus" else "Switch to Pointer",
                "",
                R.drawable.ic_settings
            )
        )
        items.add(OperaMenuOverlay.MenuItem("close", "Close", "", R.drawable.ic_exit))
        menuOverlay.show(items, isNightActive(), triggerKey = LogicalKey.LEFT_SOFTKEY)
        refreshSoftkeys()
    }

    private fun handleMenuAction(id: String) {
        val wv = activeWebView()
        when (id) {
            "reload" -> reloadOrStop()
            "forward" -> wv?.let { if (it.canGoForward()) it.goForward() }
            "open_browser" -> openInMainBrowser()
            "copy_url" -> {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("URL", activeUrl))
                toast("URL copied")
            }
            "share" -> featureHost.shareUrl(activeTitle, activeUrl)
            "nav_mode" -> {
                prefs.navMode = if (prefs.navMode == NavMode.POINTER) NavMode.FOCUS else NavMode.POINTER
                navController.setMode(prefs.navMode)
                toast("Mode: ${prefs.navMode.label}")
            }
            "close" -> finish()
        }
    }

    private fun openInMainBrowser() {
        if (activeUrl.isNotBlank()) {
            val intent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse(activeUrl)
                putExtra(MainActivity.EXTRA_EXTERNAL_URL, activeUrl)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
        finish()
    }

    private fun reloadOrStop() {
        val wv = activeWebView() ?: return
        if (activeLoading) {
            wv.stopLoading()
            activeLoading = false
            activeProgress = 0
            syncAddressBar()
            refreshSoftkeys()
        } else {
            wv.reload()
        }
    }

    private fun handleBack() {
        val wv = activeWebView()
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
            return
        }
        if (webStack.size > 1) {
            closeTopPopup()
            return
        }
        finish()
    }

    private fun syncAddressBar() {
        val display = activeTitle.ifBlank { UrlNormalizer.displayHost(activeUrl) }
        addressBar.setTitleOrUrl(
            text = display,
            isSecure = activeUrl.startsWith("https://", ignoreCase = true),
            isLoading = activeLoading,
            isHome = false
        )
        addressBar.setTabCount(webStack.size.coerceAtLeast(1))
        addressBar.setProgress(if (activeLoading) activeProgress else 0)
    }

    private fun applyTheme() {
        syncAppCompatNightMode()
        val night = isNightActive()
        addressBar.applyTheme(night)
        softkeyBar.applyTheme(night)
        for (wv in webStack) {
            wv.dispatchConfigurationChanged(resources.configuration)
            wv.applySettings(
                night,
                prefs.zoomMode,
                prefs.zoomPercent,
                prefs.userAgentMode,
                prefs.blockImages,
                prefs.singleColumn
            )
        }
    }

    private fun refreshSoftkeys() {
        val wv = activeWebView()
        val spec = when {
            menuOverlay.isShowing() -> SoftkeySpec(left = "", okHint = "Select", right = "Close")
            wv?.isEditingText == true -> SoftkeySpec(left = "Menu", okHint = "Type", right = "Done")
            else -> SoftkeySpec(
                left = "Menu",
                okHint = if (prefs.navMode == NavMode.POINTER) "Click" else "Select",
                centerShortcut = if (activeLoading) "Stop" else "Reload",
                right = "Back"
            )
        }
        softkeyAdapter.render(softkeyBar, spec)
    }

    private fun activeWebView(): T9WebView? = webStack.lastOrNull()

    private fun isNightActive(): Boolean = when (prefs.nightMode) {
        NightMode.ON -> true
        NightMode.OFF -> false
        NightMode.SYSTEM ->
            (applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    private fun syncAppCompatNightMode() {
        val targetMode = when (prefs.nightMode) {
            NightMode.ON -> AppCompatDelegate.MODE_NIGHT_YES
            NightMode.OFF -> AppCompatDelegate.MODE_NIGHT_NO
            NightMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (delegate.localNightMode != targetMode) {
            delegate.localNightMode = targetMode
        }
    }

    private fun toast(msg: String) {
        activeToast?.cancel()
        activeToast = Toast.makeText(this, msg, Toast.LENGTH_SHORT).also { it.show() }
    }
}
