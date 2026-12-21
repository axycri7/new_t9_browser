package com.t9mini.browser

import android.app.Activity
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.t9mini.browser.data.BottomBarMode
import com.t9mini.browser.data.BrowserDatabaseHelper
import com.t9mini.browser.data.BrowserPrefs
import com.t9mini.browser.data.DownloadHelper
import com.t9mini.browser.data.FaviconManager
import com.t9mini.browser.data.NavMode
import com.t9mini.browser.data.NightMode
import com.t9mini.browser.data.SpeedDialItem
import com.t9mini.browser.data.ZoomMode
import com.t9mini.browser.device.SoftkeyBarAdapter
import com.t9mini.browser.device.SoftkeyBarAdapterFactory
import com.t9mini.browser.input.KeyMapConfig
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.input.ShortcutChordController
import com.t9mini.browser.input.TwoStepConfirmGuard
import com.t9mini.browser.tabs.BrowserTab
import com.t9mini.browser.tabs.TabManager
import com.t9mini.browser.ui.AddressBarView
import com.t9mini.browser.ui.FindInPageBarView
import com.t9mini.browser.ui.ListOverlayView
import com.t9mini.browser.ui.NativeDialogs
import com.t9mini.browser.ui.OperaMenuOverlay
import com.t9mini.browser.ui.ShortcutHintOverlay
import com.t9mini.browser.ui.SoftkeyBarView
import com.t9mini.browser.ui.SpeedDialView
import com.t9mini.browser.ui.UrlInputOverlay
import com.t9mini.browser.ui.navigation.SoftkeySpec
import com.t9mini.browser.ui.navigation.UiScreen
import com.t9mini.browser.ui.navigation.UiScreenStack
import com.t9mini.browser.ui.screens.AddressInputScreen
import com.t9mini.browser.ui.screens.BrowserHost
import com.t9mini.browser.ui.screens.FindInPageScreen
import com.t9mini.browser.ui.screens.LibraryScreen
import com.t9mini.browser.ui.screens.LibraryTab
import com.t9mini.browser.ui.screens.MenuScreen
import com.t9mini.browser.ui.screens.PageInfoScreen
import com.t9mini.browser.ui.screens.SettingsScreen
import com.t9mini.browser.ui.screens.TabsScreen
import com.t9mini.browser.util.UrlNormalizer
import com.t9mini.browser.web.PointerOverlayView
import com.t9mini.browser.web.T9WebView
import com.t9mini.browser.web.WebFeatureHost
import com.t9mini.browser.web.WebNavigationController
import com.t9mini.browser.web.WebTargetInfo

/**
 * Compact browser shell for non-touch Android T9 phones (Keitai, Sonim XP3 / XP3 Plus 5G,
 * and compact portrait/landscape screens).
 *
 * Modal screens (Menu, Tabs, Library, Settings, Search Engine, Page Info, Address, Find)
 * are managed by [screenStack] with centralized native focus isolation and softkey specs.
 */
class MainActivity : AppCompatActivity(), BrowserHost {

    override val activity: Activity get() = this
    override lateinit var prefs: BrowserPrefs
    override lateinit var db: BrowserDatabaseHelper
    override lateinit var downloadHelper: DownloadHelper
    override lateinit var tabManager: TabManager
    override lateinit var screenStack: UiScreenStack

    private lateinit var faviconManager: FaviconManager
    private lateinit var chordController: ShortcutChordController
    private lateinit var navController: WebNavigationController
    private lateinit var softkeyAdapter: SoftkeyBarAdapter
    private lateinit var featureHost: WebFeatureHost
    private var activeBottomBarMode: BottomBarMode? = null

    private val defaultBrowserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (::screenStack.isInitialized && screenStack.current() is SettingsScreen) {
            screenStack.refreshCurrentTheme()
        }
    }

    private lateinit var rootLayout: LinearLayout
    private lateinit var addressBar: AddressBarView
    private lateinit var contentHost: FrameLayout
    private lateinit var baseLayerHost: FrameLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var pointerOverlay: PointerOverlayView
    private lateinit var speedDialView: SpeedDialView
    override lateinit var listOverlay: ListOverlayView
    override lateinit var urlInputOverlay: UrlInputOverlay
    override lateinit var menuOverlay: OperaMenuOverlay
    private lateinit var shortcutHintOverlay: ShortcutHintOverlay
    override lateinit var findBar: FindInPageBarView
    private lateinit var softkeyBar: SoftkeyBarView

    override var lastLibraryTab: LibraryTab = LibraryTab.BOOKMARKS

    private var lastBackPressMs: Long = 0L
    private var isFullscreenLocked: Boolean = false
    private var topBarHiddenByScroll: Boolean = false
    private var lastTopBoundaryUpMs: Long = 0L
    private var activeToast: Toast? = null

    private val uiHandler = Handler(Looper.getMainLooper())
    private val destructiveGuard = TwoStepConfirmGuard(timeoutMs = 2500L)
    private var destructiveArmed: Boolean = false
    private val resetDestructiveSoftkeyRunnable = Runnable {
        destructiveGuard.reset()
        destructiveArmed = false
        refreshSoftkeys()
    }

    private var backPressedOnWeb: Boolean = false
    private var backLongPressFired: Boolean = false
    private val backLongPressRunnable = Runnable {
        if (backPressedOnWeb && screenStack.isEmpty() && activeTabIsWeb()) {
            backLongPressFired = true
            goSpeedDialInActiveTab()
            toast("Speed Dial")
        }
    }

    private var holdingChordPrefix: ShortcutChordController.Prefix = ShortcutChordController.Prefix.NONE
    private val showChordHintRunnable = Runnable {
        when (holdingChordPrefix) {
            ShortcutChordController.Prefix.POUND -> shortcutHintOverlay.showPoundSheet(isNightActive())
            ShortcutChordController.Prefix.STAR -> shortcutHintOverlay.showStarSheet(isNightActive())
            ShortcutChordController.Prefix.NONE -> Unit
        }
    }
    private val hideChordHintTimeoutRunnable = Runnable {
        shortcutHintOverlay.hide()
        addressBar.setChordHint(null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = BrowserPrefs(this)
        syncAppCompatNightMode()
        super.onCreate(savedInstanceState)

        db = BrowserDatabaseHelper(this)
        downloadHelper = DownloadHelper(this, db)
        faviconManager = FaviconManager(this)
        chordController = ShortcutChordController()
        softkeyAdapter = SoftkeyBarAdapterFactory.create(this, prefs.bottomBarMode)
        activeBottomBarMode = prefs.bottomBarMode
        screenStack = UiScreenStack(
            isNightProvider = { isNightActive() },
            onTopChanged = { _, current -> onTopScreenChanged(current) }
        )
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
        initControllers()
        applyGlobalThemeAndSettings()

        val initialUrl = extractIncomingUrl(intent)
        val initialTab = tabManager.createTab(initialUrl)
        if (!initialUrl.isNullOrBlank()) {
            initialTab.openedFromExternalIntent = true
        }
        syncActiveTabUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val rawUrl = extractIncomingUrl(intent)
        if (!rawUrl.isNullOrBlank()) {
            val normalized = UrlNormalizer.normalize(rawUrl, prefs.searchEngine)
            screenStack.clear()
            if (activeTabIsWeb()) {
                val tab = tabManager.createTab(normalized, parentTabId = null)
                tab.openedFromExternalIntent = true
                syncActiveTabUi()
            } else {
                loadUrlInActiveTab(normalized)
                activeTab()?.openedFromExternalIntent = true
            }
        }
    }

    private fun extractIncomingUrl(intent: Intent?): String? {
        if (intent == null) return null
        return intent.getStringExtra(EXTRA_EXTERNAL_URL)?.takeIf { it.isNotBlank() }
            ?: intent.dataString?.takeIf { it.isNotBlank() }
    }

    override fun onResume() {
        super.onResume()
        applySystemBarMode()
        activeTab()?.webView?.onResume()
        refreshSoftkeys()
        if (screenStack.current() is SettingsScreen) {
            screenStack.refreshCurrentTheme()
        }
    }

    override fun onPause() {
        cancelTransientGestures()
        runCatching { CookieManager.getInstance().flush() }
        if (::softkeyAdapter.isInitialized) {
            softkeyAdapter.onPause()
        }
        activeTab()?.webView?.onPause()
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
        if (::tabManager.isInitialized && prefs.nightMode == NightMode.SYSTEM) {
            applyGlobalThemeAndSettings()
            screenStack.refreshCurrentTheme()
        }
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        if (::featureHost.isInitialized) {
            featureHost.onDestroy()
        }
        tabManager.destroyAll()
        faviconManager.shutdown()
        db.close()
        super.onDestroy()
    }

    private fun buildViewHierarchy() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
        }

        addressBar = AddressBarView(this).apply {
            onAddressClick = { openUrlInput() }
            onTabsClick = { screenStack.push(TabsScreen(this@MainActivity)) }
        }
        rootLayout.addView(addressBar)

        contentHost = FrameLayout(this)
        baseLayerHost = FrameLayout(this)
        webContainer = FrameLayout(this)
        pointerOverlay = PointerOverlayView(this)
        speedDialView = SpeedDialView(this)
        listOverlay = ListOverlayView(this)
        urlInputOverlay = UrlInputOverlay(this)
        menuOverlay = OperaMenuOverlay(this)
        shortcutHintOverlay = ShortcutHintOverlay(this)

        val match = {
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        baseLayerHost.addView(webContainer, match())
        baseLayerHost.addView(pointerOverlay, match())
        baseLayerHost.addView(speedDialView, match())

        contentHost.addView(baseLayerHost, match())
        contentHost.addView(listOverlay, match())
        contentHost.addView(urlInputOverlay, match())
        contentHost.addView(menuOverlay, match())
        contentHost.addView(shortcutHintOverlay, match())

        rootLayout.addView(
            contentHost,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        findBar = FindInPageBarView(this)
        rootLayout.addView(findBar)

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
            val fullscreenNow = isEffectiveFullscreen()

            val topInset = softkeyAdapter.computeTopInset(statusBars.top, fullscreenNow)
            val bottomInset = softkeyAdapter.computeBottomInset(navBars.bottom, ime.bottom, fullscreenNow)
            view.setPadding(
                if (fullscreenNow) 0 else maxOf(statusBars.left, navBars.left),
                topInset,
                if (fullscreenNow) 0 else maxOf(statusBars.right, navBars.right),
                bottomInset
            )
            insets
        }
        applySystemBarMode()
    }

    private fun isEffectiveFullscreen(): Boolean =
        isFullscreenLocked && screenStack.isEmpty() && activeTabIsWeb()

    override fun applySystemBarMode() {
        val targetMode = prefs.bottomBarMode
        if (activeBottomBarMode != targetMode) {
            softkeyAdapter.onDetach()
            softkeyAdapter = SoftkeyBarAdapterFactory.create(this, targetMode)
            activeBottomBarMode = targetMode
        }
        softkeyAdapter.applyWindowMode(window, rootLayout, softkeyBar, isEffectiveFullscreen())
    }

    private fun setSoftkeys(spec: SoftkeySpec) {
        softkeyAdapter.render(softkeyBar, spec)
    }

    private fun updateOkHint(okHint: String) {
        softkeyAdapter.updateOkHint(softkeyBar, okHint)
    }

    private fun initControllers() {
        tabManager = TabManager(this) { ctx ->
            T9WebView(ctx).apply {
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

        navController = WebNavigationController(
            pointerOverlay = pointerOverlay,
            onCenterLabelUpdate = { centerLabel ->
                if (screenStack.isEmpty() && activeTabIsWeb()) {
                    updateOkHint(centerLabel)
                }
            },
            onContextMenuRequested = { target ->
                if (screenStack.isEmpty() && activeTabIsWeb()) {
                    openLinkContextMenu(target)
                }
            },
            onQuickZoomRequested = {
                if (screenStack.isEmpty() && activeTabIsWeb()) {
                    cycleQuickZoom()
                }
            },
            onTopBoundaryUp = {
                if (screenStack.isEmpty() && activeTabIsWeb()) {
                    handleTopBoundaryUp()
                }
            }
        )
        navController.setMode(prefs.navMode)
        navController.pageScrollKeysEnabled = prefs.pageScrollKeys

        speedDialView.faviconManager = faviconManager
        speedDialView.setItems(db.getSpeedDialItems())
        speedDialView.onOpenUrl = { url -> loadUrlInActiveTab(url) }
        speedDialView.onEditSlot = { slot, existing -> openSpeedDialEditor(slot, existing) }

        listOverlay.faviconManager = faviconManager
        listOverlay.onSelectionChanged = { disarmDestructiveAction() }

        urlInputOverlay.faviconManager = faviconManager
        urlInputOverlay.onQuerySuggestions = { q -> db.searchSuggestions(q) }

        findBar.onQueryChanged = { query ->
            activeTab()?.webView?.findAllAsync(query)
            if (query.isEmpty()) findBar.setMatchCount(0, 0)
        }
        findBar.onFindNext = { forward -> activeTab()?.webView?.findNext(forward) }
    }

    private fun onTopScreenChanged(current: UiScreen?) {
        cancelTransientGestures()
        val blockBase = current?.blocksBaseFocus == true
        setBaseFocusBlocked(blockBase)
        if (current == null) {
            focusActiveWebViewIfNeeded()
        }
        updateTopBarVisibility()
        refreshSoftkeys()
    }

    private fun setBaseFocusBlocked(blocked: Boolean) {
        val mode = if (blocked) {
            ViewGroup.FOCUS_BLOCK_DESCENDANTS
        } else {
            ViewGroup.FOCUS_AFTER_DESCENDANTS
        }
        baseLayerHost.descendantFocusability = mode
        addressBar.descendantFocusability = mode
        softkeyBar.descendantFocusability = mode
        rootLayout.isFocusable = !blocked
        rootLayout.isFocusableInTouchMode = !blocked
    }

    private fun cancelTransientGestures() {
        backPressedOnWeb = false
        backLongPressFired = false
        uiHandler.removeCallbacks(backLongPressRunnable)
        clearChordHints()
        chordController.reset()
        disarmDestructiveAction()
    }

    private fun createWebViewListener(wv: T9WebView): T9WebView.Listener {
        return object : T9WebView.Listener {
            override fun onPageStarted(url: String) {
                val tab = tabForWebView(wv) ?: return
                tab.url = url
                tab.isSpeedDial = false
                tab.isLoading = true
                tab.progress = 10
                if (tab === activeTab()) {
                    navController.onPageStarted()
                    syncAddressBar(tab)
                    addressBar.setProgress(10)
                    refreshSoftkeys()
                }
            }

            override fun onPageFinished(url: String, title: String) {
                val tab = tabForWebView(wv) ?: return
                tab.url = url
                if (title.isNotBlank()) tab.title = title
                tab.isLoading = false
                tab.progress = 100
                db.recordHistory(tab.title, tab.url)
                if (tab === activeTab()) {
                    syncAddressBar(tab)
                    addressBar.setProgress(0)
                    refreshSoftkeys()
                    navController.onPageReady()
                    if (screenStack.isEmpty()) wv.requestFocus()
                }
            }

            override fun onProgressChanged(progress: Int) {
                val tab = tabForWebView(wv) ?: return
                tab.progress = progress
                if (tab === activeTab()) addressBar.setProgress(progress)
            }

            override fun onTitleChanged(title: String) {
                val tab = tabForWebView(wv) ?: return
                tab.title = title
                if (tab === activeTab()) syncAddressBar(tab)
            }

            override fun onFaviconReceived(url: String, icon: Bitmap) {
                faviconManager.cacheFromWebView(url, icon)
                if (speedDialView.visibility == View.VISIBLE) {
                    speedDialView.refreshFavicons()
                }
            }

            override fun onTouchIconUrlReceived(pageUrl: String, iconUrl: String) {
                if (pageUrl.isNotBlank() && iconUrl.isNotBlank()) {
                    faviconManager.cacheTouchIconUrl(pageUrl, iconUrl) {
                        if (!activeTabIsWeb()) speedDialView.refreshFavicons()
                    }
                }
            }

            override fun onEditingStateChanged(editing: Boolean) {
                if (wv === activeTab()?.webView) {
                    refreshSoftkeys()
                }
            }

            override fun onFindMatches(activeOrdinal: Int, totalMatches: Int) {
                if (wv === activeTab()?.webView && findBar.isShowing()) {
                    findBar.setMatchCount(activeOrdinal, totalMatches)
                }
            }

            override fun onScrollChanged(scrollY: Int, oldScrollY: Int) {
                if (wv != activeTab()?.webView || !activeTabIsWeb()) return
                navController.onWebViewScrolled()
                if (screenStack.isNotEmpty()) return
                if (!prefs.autoHideTopBar || isFullscreenLocked) return
                val dy = scrollY - oldScrollY
                if (scrollY <= 12) {
                    if (topBarHiddenByScroll) {
                        topBarHiddenByScroll = false
                        updateTopBarVisibility()
                    }
                } else if (dy > 14 && scrollY > 48) {
                    if (!topBarHiddenByScroll) {
                        topBarHiddenByScroll = true
                        updateTopBarVisibility()
                    }
                } else if (dy < -14) {
                    if (topBarHiddenByScroll) {
                        topBarHiddenByScroll = false
                        updateTopBarVisibility()
                    }
                }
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
                val tab = tabForWebView(wv)
                return featureHost.handleExternalNavigation(
                    webView = wv,
                    url = url,
                    isRedirect = isRedirect,
                    isCustomTab = false,
                    onOAuthCallbackDispatched = {
                        if (tab != null && tab.openedFromExternalIntent) {
                            tabManager.closeTabById(tab.id, preferParent = true)
                            syncActiveTabUi()
                        }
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
                val parentId = tabForWebView(wv)?.id
                val popupTab = tabManager.createPopupTab(parentTabId = parentId)
                transport.webView = popupTab.webView
                resultMsg.sendToTarget()
                syncActiveTabUi()
                return true
            }

            override fun onCloseWindowRequested() {
                val tab = tabForWebView(wv) ?: return
                if (tabManager.closeTabById(tab.id, preferParent = true)) {
                    syncActiveTabUi()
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

            override fun onHttpsFallbackToHttp(httpUrl: String) {
                toast("HTTPS unavailable, trying HTTP")
            }
        }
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
        // 0. Fullscreen HTML5 video owns screen; Back exits fullscreen cleanly.
        if (featureHost.isFullscreenVideoActive) {
            if (key == LogicalKey.RIGHT_SOFTKEY) {
                if (action == KeyEvent.ACTION_DOWN) featureHost.exitFullscreenVideo()
                return true
            }
            return false
        }

        // 1. Active modal screen on stack owns keys (returning false flows natively to EditText/IME)
        screenStack.current()?.let { top ->
            return top.handleKeyEvent(key, action, repeatCount)
        }

        // 2. Text input focused inside WebView: intercept Right Softkey (Done/blur) & absorb Center Softkey
        val isEditingWebInput = activeTabIsWeb() && (activeTab()?.webView?.isEditingText == true)
        if (isEditingWebInput) {
            if (key == LogicalKey.CENTER_SOFTKEY) return true
            if (action == KeyEvent.ACTION_DOWN && key == LogicalKey.RIGHT_SOFTKEY) {
                activeTab()?.webView?.exitTextInput()
                return true
            }
            if (action == KeyEvent.ACTION_UP && key == LogicalKey.RIGHT_SOFTKEY) return true
            return false
        }

        // 3. Global '#' and '*' shortcut chords (hold to show cheat-sheet)
        if (action == KeyEvent.ACTION_DOWN) {
            if ((key == LogicalKey.POUND || key == LogicalKey.STAR) && repeatCount > 0) {
                if (!shortcutHintOverlay.isShowing() && holdingChordPrefix != ShortcutChordController.Prefix.NONE) {
                    uiHandler.removeCallbacks(showChordHintRunnable)
                    showChordHintRunnable.run()
                }
                return true
            }
            when (val res = chordController.onKeyDown(key, isTextInputActive = false)) {
                is ShortcutChordController.Result.WaitingForSecondKey -> {
                    val hint = if (res.prefix == ShortcutChordController.Prefix.POUND) "#_" else "*_"
                    addressBar.setChordHint(hint)
                    holdingChordPrefix = res.prefix
                    uiHandler.removeCallbacks(showChordHintRunnable)
                    uiHandler.removeCallbacks(hideChordHintTimeoutRunnable)
                    uiHandler.postDelayed(showChordHintRunnable, 480L)
                    uiHandler.postDelayed(hideChordHintTimeoutRunnable, 1600L)
                    return true
                }
                is ShortcutChordController.Result.Triggered -> {
                    clearChordHints()
                    executeChordAction(res.action)
                    return true
                }
                ShortcutChordController.Result.Cancelled -> {
                    clearChordHints()
                    return true
                }
                ShortcutChordController.Result.NotConsumed -> Unit
            }
        } else if (action == KeyEvent.ACTION_UP && (key == LogicalKey.POUND || key == LogicalKey.STAR)) {
            uiHandler.removeCallbacks(showChordHintRunnable)
            holdingChordPrefix = ShortcutChordController.Prefix.NONE
            return true
        }

        // 4. Base browser softkeys (long-press Back on webpage jumps straight to Speed Dial)
        if (key == LogicalKey.LEFT_SOFTKEY) {
            if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) {
                screenStack.push(MenuScreen(this, triggerKey = LogicalKey.LEFT_SOFTKEY))
            }
            return true
        }
        if (key == LogicalKey.CENTER_SOFTKEY) {
            if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) {
                if (activeTabIsWeb()) reloadOrStopActiveTab() else openUrlInput()
            }
            return true
        }
        if (key == LogicalKey.RIGHT_SOFTKEY) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (repeatCount == 0) {
                    if (activeTabIsWeb()) {
                        backPressedOnWeb = true
                        backLongPressFired = false
                        uiHandler.removeCallbacks(backLongPressRunnable)
                        uiHandler.postDelayed(backLongPressRunnable, 550L)
                    } else {
                        handleBackNavigation()
                    }
                }
            } else if (action == KeyEvent.ACTION_UP && backPressedOnWeb) {
                val firedLong = backLongPressFired
                backPressedOnWeb = false
                backLongPressFired = false
                uiHandler.removeCallbacks(backLongPressRunnable)
                if (!firedLong) handleBackNavigation()
            }
            return true
        }

        // 5. Base browser content: Speed Dial grid or WebView pointer/focus navigation
        val tab = activeTab() ?: return false
        if (tab.isSpeedDial) {
            return if (action == KeyEvent.ACTION_DOWN) speedDialView.handleKeyDown(key) else true
        }
        return navController.handleKeyEvent(key, action)
    }

    private fun executeChordAction(action: ShortcutChordController.Action) {
        when (action) {
            ShortcutChordController.Action.OPEN_ADDRESS_BAR -> openUrlInput()
            ShortcutChordController.Action.OPEN_BOOKMARKS -> screenStack.push(LibraryScreen(this, LibraryTab.BOOKMARKS))
            ShortcutChordController.Action.OPEN_FIND_IN_PAGE -> openFindInPage()
            ShortcutChordController.Action.GO_SPEED_DIAL -> goSpeedDialInActiveTab()
            ShortcutChordController.Action.OPEN_HISTORY -> screenStack.push(LibraryScreen(this, LibraryTab.HISTORY))
            ShortcutChordController.Action.SHOW_PAGE_INFO -> activeTab()?.let { screenStack.push(PageInfoScreen(this, it)) }
            ShortcutChordController.Action.OPEN_SETTINGS -> screenStack.push(SettingsScreen(this))
            ShortcutChordController.Action.TOGGLE_NAV_MODE -> toggleNavMode()
            ShortcutChordController.Action.TOGGLE_NIGHT_MODE -> toggleNightMode()
            ShortcutChordController.Action.RELOAD_OR_STOP -> reloadOrStopActiveTab()
            ShortcutChordController.Action.OPEN_TABS -> screenStack.push(TabsScreen(this))
            ShortcutChordController.Action.TOGGLE_FULLSCREEN -> toggleFullscreen()
            ShortcutChordController.Action.NEW_TAB -> {
                tabManager.createTab(null)
                syncActiveTabUi()
            }
            ShortcutChordController.Action.PREV_TAB -> {
                if (tabManager.count() > 1) {
                    tabManager.switchRelative(-1)
                    syncActiveTabUi()
                    toast("Tab ${tabManager.activeIndex + 1}/${tabManager.count()}")
                }
            }
            ShortcutChordController.Action.NEXT_TAB -> {
                if (tabManager.count() > 1) {
                    tabManager.switchRelative(1)
                    syncActiveTabUi()
                    toast("Tab ${tabManager.activeIndex + 1}/${tabManager.count()}")
                }
            }
            ShortcutChordController.Action.OPEN_DOWNLOADS -> screenStack.push(LibraryScreen(this, LibraryTab.DOWNLOADS))
        }
    }

    private fun clearChordHints() {
        holdingChordPrefix = ShortcutChordController.Prefix.NONE
        uiHandler.removeCallbacks(showChordHintRunnable)
        uiHandler.removeCallbacks(hideChordHintTimeoutRunnable)
        shortcutHintOverlay.hide()
        addressBar.setChordHint(null)
    }

    override fun disarmDestructiveAction() {
        uiHandler.removeCallbacks(resetDestructiveSoftkeyRunnable)
        destructiveGuard.reset()
        if (destructiveArmed) {
            destructiveArmed = false
            refreshSoftkeys()
        }
    }

    override fun confirmDestructive(targetKey: String, hintToast: String): Boolean {
        val state = destructiveGuard.press(targetKey)
        uiHandler.removeCallbacks(resetDestructiveSoftkeyRunnable)
        if (state == TwoStepConfirmGuard.State.ARMED) {
            destructiveArmed = true
            toast(hintToast)
            val currentSpec = screenStack.current()?.softkeys() ?: SoftkeySpec()
            setSoftkeys(currentSpec.copy(left = "Confirm?"))
            uiHandler.postDelayed(resetDestructiveSoftkeyRunnable, 2500L)
            return false
        }
        destructiveArmed = false
        refreshSoftkeys()
        return true
    }

    private fun toggleFullscreen() {
        isFullscreenLocked = !isFullscreenLocked
        if (!isFullscreenLocked) topBarHiddenByScroll = false
        updateTopBarVisibility()
        toast(if (isFullscreenLocked) "Fullscreen ON (** to exit)" else "Fullscreen OFF")
    }

    private fun handleTopBoundaryUp() {
        if (addressBar.visibility != View.VISIBLE) {
            topBarHiddenByScroll = false
            isFullscreenLocked = false
            updateTopBarVisibility()
            lastTopBoundaryUpMs = System.currentTimeMillis()
            toast("Press Up again for URL")
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastTopBoundaryUpMs < 1400L) {
            lastTopBoundaryUpMs = 0L
            openUrlInput()
        } else {
            lastTopBoundaryUpMs = now
            toast("Press Up again for URL")
        }
    }

    private fun updateTopBarVisibility() {
        val shouldShow = !activeTabIsWeb() ||
            screenStack.isNotEmpty() ||
            (!isFullscreenLocked && !topBarHiddenByScroll)
        addressBar.visibility = if (shouldShow) View.VISIBLE else View.GONE
        if (::softkeyAdapter.isInitialized) {
            applySystemBarMode()
        }
    }

    private fun openLinkContextMenu(target: WebTargetInfo?) {
        screenStack.push(
            MenuScreen(
                host = this,
                contextTarget = target,
                isContextMenu = true,
                triggerKey = LogicalKey.DIGIT_1
            )
        )
    }

    override fun cycleQuickZoom() {
        prefs.zoomPercent = ZoomMode.nextZoomPercent(prefs.zoomPercent)
        applyGlobalThemeAndSettings()
        toast("${prefs.zoomMode.shortLabel} Zoom: ${prefs.zoomPercent}%")
    }

    override fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        toast("$label copied")
    }

    override fun shareCurrentPage() {
        val tab = activeTab() ?: return
        if (tab.isSpeedDial || tab.url.isBlank()) {
            toast("Open a webpage first")
            return
        }
        featureHost.shareUrl(tab.title, tab.url)
    }

    override fun isDefaultBrowser(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(RoleManager::class.java)
                rm?.isRoleHeld(RoleManager.ROLE_BROWSER) == true
            } else {
                val testIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                val resolved = packageManager.resolveActivity(testIntent, PackageManager.MATCH_DEFAULT_ONLY)
                resolved?.activityInfo?.packageName == packageName
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun requestSetDefaultBrowser() {
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    val rm = getSystemService(RoleManager::class.java)
                    if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                        if (rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                            toast("T9Mini is already default browser")
                        } else {
                            defaultBrowserLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                        }
                        return
                    }
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.N -> {
                    startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                    return
                }
            }
            toast("Change default browser in system Settings")
        } catch (_: Exception) {
            toast("Cannot open default browser settings")
        }
    }

    override fun openUrlInput() {
        screenStack.push(AddressInputScreen(this, activeTab()?.url.orEmpty()))
    }

    override fun openSpeedDialEditor(slot: Int, existing: SpeedDialItem?) {
        NativeDialogs.showEditSpeedDial(
            activity = this,
            night = isNightActive(),
            slot = slot,
            existing = existing,
            onSave = { title, rawUrl ->
                val normalized = UrlNormalizer.normalize(rawUrl, prefs.searchEngine)
                db.upsertSpeedDial(slot, title, normalized)
                speedDialView.setItems(db.getSpeedDialItems())
                toast("Saved Dial #$slot")
            },
            onClear = {
                db.deleteSpeedDial(slot)
                speedDialView.setItems(db.getSpeedDialItems())
                toast("Cleared Dial #$slot")
            }
        )
    }

    override fun openFindInPage() {
        if (!activeTabIsWeb()) {
            toast("Open a webpage first")
            return
        }
        screenStack.push(FindInPageScreen(this))
    }

    private fun focusActiveWebViewIfNeeded() {
        val tab = activeTab()
        if (tab != null && !tab.isSpeedDial) {
            tab.webView.requestFocus()
        } else {
            rootLayout.requestFocus()
        }
    }

    override fun clearAllBrowsingData() {
        for (tab in tabManager.allTabs()) {
            tab.webView.clearCache(true)
            tab.webView.clearFormData()
        }
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
        db.clearHistory()
        faviconManager.clearCache()
        speedDialView.refreshFavicons()
        toast("Cache, cookies & history cleared")
    }

    override fun toggleNavMode() {
        prefs.navMode = if (prefs.navMode == NavMode.POINTER) NavMode.FOCUS else NavMode.POINTER
        applyGlobalThemeAndSettings()
        toast("Mode: ${prefs.navMode.label}")
    }

    override fun toggleNightMode() {
        prefs.nightMode = NightMode.next(prefs.nightMode)
        applyGlobalThemeAndSettings()
        screenStack.refreshCurrentTheme()
        toast("Night Mode: ${prefs.nightMode.label}")
    }

    override fun isNightActive(): Boolean = when (prefs.nightMode) {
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

    override fun reloadOrStopActiveTab() {
        val tab = activeTab() ?: return
        if (tab.isSpeedDial) return
        if (tab.isLoading) {
            tab.webView.stopLoading()
            tab.isLoading = false
            syncAddressBar(tab)
            addressBar.setProgress(0)
            refreshSoftkeys()
        } else {
            tab.webView.reload()
        }
    }

    private fun handleBackNavigation() {
        val tab = activeTab() ?: return
        if (!tab.isSpeedDial) {
            if (tab.webView.canGoBack()) {
                tab.webView.goBack()
                return
            }
            if (tabManager.closeActiveTabToParent()) {
                syncActiveTabUi()
                return
            }
            goSpeedDialInActiveTab()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastBackPressMs < 1500L) {
            finish()
        } else {
            lastBackPressMs = now
            toast("Press Back again to exit")
        }
    }

    override fun loadUrlInActiveTab(url: String, allowHttpFallback: Boolean) {
        val tab = activeTab() ?: tabManager.createTab(null)
        if (url == UrlNormalizer.SPEED_DIAL_URL) {
            goSpeedDialInActiveTab()
            return
        }
        tab.isSpeedDial = false
        tab.isLoading = true
        tab.url = url
        tab.title = UrlNormalizer.displayHost(url)
        tab.progress = 10
        syncActiveTabUi()
        tab.webView.loadUrlWithFallback(url, allowHttpFallback)
    }

    private fun goSpeedDialInActiveTab() {
        val tab = activeTab() ?: return
        tab.isSpeedDial = true
        tab.parentTabId = null
        tab.isLoading = false
        tab.url = UrlNormalizer.SPEED_DIAL_URL
        tab.title = "Speed Dial"
        tab.progress = 0
        tab.webView.resetForSpeedDial()
        syncActiveTabUi()
    }

    override fun syncActiveTabUi() {
        val tab = activeTab() ?: return
        webContainer.removeAllViews()
        if (tab.isSpeedDial) {
            speedDialView.visibility = View.VISIBLE
            speedDialView.refreshFavicons()
            webContainer.visibility = View.GONE
            navController.attachWebView(null, isSpeedDial = true)
        } else {
            speedDialView.visibility = View.GONE
            webContainer.visibility = View.VISIBLE
            (tab.webView.parent as? FrameLayout)?.removeView(tab.webView)
            webContainer.addView(
                tab.webView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            navController.attachWebView(tab.webView, isSpeedDial = false)
            if (screenStack.isEmpty()) tab.webView.requestFocus()
        }
        syncAddressBar(tab)
        updateTabCountBadge()
        addressBar.setProgress(if (tab.isLoading) tab.progress else 0)
        topBarHiddenByScroll = false
        updateTopBarVisibility()
        refreshSoftkeys()
    }

    override fun updateTabCountBadge() {
        addressBar.setTabCount(tabManager.count())
    }

    private fun syncAddressBar(tab: BrowserTab) {
        val display = if (tab.isSpeedDial) {
            "Speed Dial"
        } else {
            tab.title.ifBlank { UrlNormalizer.displayHost(tab.url) }
        }
        addressBar.setTitleOrUrl(
            text = display,
            isSecure = tab.url.startsWith("https://"),
            isLoading = tab.isLoading,
            isHome = tab.isSpeedDial
        )
    }

    override fun applyGlobalThemeAndSettings() {
        syncAppCompatNightMode()
        val night = isNightActive()
        addressBar.applyTheme(night)
        softkeyBar.applyTheme(night)
        speedDialView.applyTheme(night)
        findBar.applyTheme(night)

        if (!prefs.autoHideTopBar) topBarHiddenByScroll = false
        navController.pageScrollKeysEnabled = prefs.pageScrollKeys
        navController.setMode(prefs.navMode)

        for (tab in tabManager.allTabs()) {
            // Propagate updated DayNight uiMode configuration to every tab (including detached
            // background tabs) so Chromium WebView updates `prefers-color-scheme` immediately.
            tab.webView.dispatchConfigurationChanged(resources.configuration)
            tab.webView.applySettings(
                night,
                prefs.zoomMode,
                prefs.zoomPercent,
                prefs.userAgentMode,
                prefs.blockImages,
                prefs.singleColumn
            )
        }
        updateTopBarVisibility()
        refreshSoftkeys()
    }

    override fun refreshSoftkeys() {
        val top = screenStack.current()
        if (top != null) {
            setSoftkeys(top.softkeys())
            return
        }
        val tab = activeTab()
        val spec = when {
            tab == null || tab.isSpeedDial -> SoftkeySpec(
                left = "Menu",
                okHint = "Open",
                centerShortcut = "URL",
                right = "Exit"
            )
            tab.webView.isEditingText -> SoftkeySpec(
                left = "Menu",
                okHint = "Type",
                right = "Done"
            )
            else -> SoftkeySpec(
                left = "Menu",
                okHint = if (prefs.navMode == NavMode.POINTER) "Click" else "Select",
                centerShortcut = if (tab.isLoading) "Stop" else "Reload",
                right = "Back"
            )
        }
        setSoftkeys(spec)
    }

    override fun activeTab(): BrowserTab? =
        if (::tabManager.isInitialized) tabManager.activeTab() else null

    override fun activeTabIsWeb(): Boolean = activeTab()?.isSpeedDial == false

    override fun selectedSpeedDialSlot(): Int = speedDialView.getSelectedSlot()

    override fun selectedSpeedDialItem(): SpeedDialItem? = speedDialView.getSelectedItem()

    private fun tabForWebView(wv: T9WebView): BrowserTab? =
        tabManager.allTabs().firstOrNull { it.webView === wv }

    override fun toast(msg: String) {
        activeToast?.cancel()
        activeToast = Toast.makeText(this, msg, Toast.LENGTH_SHORT).also { it.show() }
    }

    override fun confirmExit() {
        NativeDialogs.showConfirmExit(this, isNightActive()) { finish() }
    }

    override fun confirmClearData() {
        NativeDialogs.showConfirmClearData(this, isNightActive()) { clearAllBrowsingData() }
    }

    companion object {
        const val EXTRA_EXTERNAL_URL = "com.t9mini.browser.extra.EXTERNAL_URL"
    }
}
