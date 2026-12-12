package com.t9mini.browser

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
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
import com.t9mini.browser.data.SearchEngine
import com.t9mini.browser.data.SpeedDialItem
import com.t9mini.browser.data.UserAgentMode
import com.t9mini.browser.data.ZoomMode
import com.t9mini.browser.device.DeviceProfile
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
import com.t9mini.browser.ui.OperaMenuOverlay
import com.t9mini.browser.ui.ShortcutHintOverlay
import com.t9mini.browser.ui.SoftkeyBarView
import com.t9mini.browser.ui.SpeedDialView
import com.t9mini.browser.ui.UrlInputOverlay
import com.t9mini.browser.util.UrlNormalizer
import com.t9mini.browser.web.PointerOverlayView
import com.t9mini.browser.web.T9WebView
import com.t9mini.browser.web.WebNavigationController
import com.t9mini.browser.web.WebTargetInfo

/**
 * Main compact browser shell recreating Opera Mini 8 for Java on non-touch T9 Android phones.
 * Engineered for 480x854 px / sw225dp (~225x400dp viewport).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: BrowserPrefs
    private lateinit var db: BrowserDatabaseHelper
    private lateinit var downloadHelper: DownloadHelper
    private lateinit var faviconManager: FaviconManager
    private lateinit var tabManager: TabManager
    private lateinit var chordController: ShortcutChordController
    private lateinit var navController: WebNavigationController
    private lateinit var softkeyAdapter: SoftkeyBarAdapter
    private var activeBottomBarMode: BottomBarMode? = null

    private lateinit var rootLayout: LinearLayout
    private lateinit var addressBar: AddressBarView
    private lateinit var contentHost: FrameLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var pointerOverlay: PointerOverlayView
    private lateinit var speedDialView: SpeedDialView
    private lateinit var listOverlay: ListOverlayView
    private lateinit var urlInputOverlay: UrlInputOverlay
    private lateinit var menuOverlay: OperaMenuOverlay
    private lateinit var shortcutHintOverlay: ShortcutHintOverlay
    private lateinit var findBar: FindInPageBarView
    private lateinit var softkeyBar: SoftkeyBarView

    private enum class LibraryTab(val index: Int, val label: String) {
        BOOKMARKS(0, "Bookmarks"),
        HISTORY(1, "History"),
        DOWNLOADS(2, "Downloads");

        companion object {
            fun fromIndex(idx: Int): LibraryTab = entries.firstOrNull { it.index == idx } ?: BOOKMARKS
        }
    }

    private var editingSpeedDialSlot: Int = -1
    private var lastLibraryTab: LibraryTab = LibraryTab.BOOKMARKS
    private val hasDedicatedCenterSoftkey: Boolean by lazy {
        DeviceProfile.hasDedicatedCenterSoftkey()
    }
    private var contextMenuTarget: WebTargetInfo? = null
    private var lastBackPressMs: Long = 0L
    private var isFullscreenLocked: Boolean = false
    private var topBarHiddenByScroll: Boolean = false
    private var lastTopBoundaryUpMs: Long = 0L
    private var activeToast: Toast? = null

    private val uiHandler = Handler(Looper.getMainLooper())
    private val destructiveGuard = TwoStepConfirmGuard(timeoutMs = 2500L)
    private var currentListLeftLabel: String = ""
    private var currentListCenterLabel: String = ""
    private var currentListRightLabel: String = ""
    private val resetDestructiveSoftkeyRunnable = Runnable {
        destructiveGuard.reset()
        if (listOverlay.isShowing() && currentListLeftLabel.isNotEmpty()) {
            setSoftkeys(currentListLeftLabel, currentListCenterLabel, currentListRightLabel)
        }
    }

    private var backPressedOnWeb: Boolean = false
    private var backLongPressFired: Boolean = false
    private val backLongPressRunnable = Runnable {
        if (backPressedOnWeb && !isAnyOverlayShowing() && activeTabIsWeb()) {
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
        super.onCreate(savedInstanceState)

        prefs = BrowserPrefs(this)
        db = BrowserDatabaseHelper(this)
        downloadHelper = DownloadHelper(this, db)
        faviconManager = FaviconManager(this)
        chordController = ShortcutChordController()
        softkeyAdapter = SoftkeyBarAdapterFactory.create(this, prefs.bottomBarMode)
        activeBottomBarMode = prefs.bottomBarMode

        buildViewHierarchy()
        setupSystemBarAdaptation()
        initControllers()
        applyGlobalThemeAndSettings()

        val initialUrl = intent?.dataString
        tabManager.createTab(initialUrl)
        syncActiveTabUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.dataString
        if (!url.isNullOrBlank()) {
            tabManager.createTab(url)
            syncActiveTabUi()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::softkeyAdapter.isInitialized) {
            applySystemBarMode()
            softkeyAdapter.onResume(rootLayout)
        }
    }

    override fun onPause() {
        if (::softkeyAdapter.isInitialized) {
            softkeyAdapter.onPause()
        }
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::softkeyAdapter.isInitialized) {
            applySystemBarMode()
            softkeyAdapter.onWindowFocusGained(rootLayout)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::tabManager.isInitialized && prefs.nightMode == NightMode.SYSTEM) {
            applyGlobalThemeAndSettings()
        }
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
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
            onTabsClick = { openTabSwitcher() }
        }
        rootLayout.addView(addressBar)

        contentHost = FrameLayout(this)
        webContainer = FrameLayout(this)
        pointerOverlay = PointerOverlayView(this)
        speedDialView = SpeedDialView(this)
        listOverlay = ListOverlayView(this)
        urlInputOverlay = UrlInputOverlay(this)
        menuOverlay = OperaMenuOverlay(this)
        shortcutHintOverlay = ShortcutHintOverlay(this)

        contentHost.addView(webContainer, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        contentHost.addView(pointerOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        contentHost.addView(speedDialView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        contentHost.addView(listOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        contentHost.addView(urlInputOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        contentHost.addView(menuOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        contentHost.addView(shortcutHintOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        rootLayout.addView(contentHost, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        findBar = FindInPageBarView(this)
        rootLayout.addView(findBar)

        softkeyBar = SoftkeyBarView(this).apply {
            onLeftClick = { dispatchLogicalKey(LogicalKey.LEFT_SOFTKEY, KeyEvent.ACTION_DOWN) }
            onCenterClick = {
                val centerKey = if (hasDedicatedCenterSoftkey) LogicalKey.CENTER_SOFTKEY else LogicalKey.CENTER
                dispatchLogicalKey(centerKey, KeyEvent.ACTION_DOWN)
            }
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
        isFullscreenLocked && activeTabIsWeb() && !isAnyOverlayShowing()

    private fun applySystemBarMode() {
        val desired = prefs.bottomBarMode
        if (activeBottomBarMode != desired) {
            softkeyAdapter.onDetach()
            softkeyAdapter = SoftkeyBarAdapterFactory.create(this, desired)
            activeBottomBarMode = desired
        }
        softkeyAdapter.applyWindowMode(window, rootLayout, softkeyBar, isEffectiveFullscreen())
    }

    private fun setSoftkeys(left: String, center: String, right: String) {
        softkeyAdapter.setLabels(softkeyBar, left, center, right)
    }

    private fun setCenterSoftkey(center: String) {
        softkeyAdapter.setCenterLabel(softkeyBar, center)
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
                // On 3-softkey hardware (e.g. Sonim), the center slot belongs to dedicated
                // CENTER_SOFTKEY (Reload/Stop), not D-pad OK pointer hover hints.
                if (!hasDedicatedCenterSoftkey && !isAnyOverlayShowing() && activeTabIsWeb()) {
                    setCenterSoftkey(centerLabel)
                }
            },
            onContextMenuRequested = { target ->
                if (!isAnyOverlayShowing() && activeTabIsWeb()) {
                    openLinkContextMenu(target)
                }
            },
            onQuickZoomRequested = {
                if (!isAnyOverlayShowing() && activeTabIsWeb()) {
                    cycleQuickZoom()
                }
            },
            onTopBoundaryUp = {
                if (!isAnyOverlayShowing() && activeTabIsWeb()) {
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
        urlInputOverlay.faviconManager = faviconManager

        menuOverlay.onSelect = { item -> handleMenuSelection(item.id) }
        menuOverlay.onDismiss = { updateSoftkeyLabels() }

        listOverlay.onSelectionChanged = { disarmDestructiveAction() }
        listOverlay.onDismiss = {
            disarmDestructiveAction()
            updateSoftkeyLabels()
        }

        urlInputOverlay.onQuerySuggestions = { q -> db.searchSuggestions(q) }
        urlInputOverlay.onSubmitUrl = { raw ->
            if (editingSpeedDialSlot in 1..9) {
                val slot = editingSpeedDialSlot
                editingSpeedDialSlot = -1
                if (raw.isBlank()) {
                    db.deleteSpeedDial(slot)
                } else {
                    val normalized = UrlNormalizer.normalize(raw, prefs.searchEngine)
                    db.upsertSpeedDial(slot, UrlNormalizer.displayHost(normalized), normalized)
                }
                speedDialView.setItems(db.getSpeedDialItems())
            } else {
                val normalized = UrlNormalizer.normalizeDetailed(raw, prefs.searchEngine)
                loadUrlInActiveTab(normalized.url, allowHttpFallback = normalized.autoUpgradedHttps)
            }
        }
        urlInputOverlay.onDismiss = {
            editingSpeedDialSlot = -1
            setBackgroundFocusBlocked(false)
            focusActiveWebViewIfNeeded()
            updateSoftkeyLabels()
        }

        findBar.onQueryChanged = { query ->
            activeTab()?.webView?.findAllAsync(query)
        }
        findBar.onFindNext = { forward ->
            activeTab()?.webView?.findNext(forward)
        }
        findBar.onClose = {
            activeTab()?.webView?.clearMatches()
            setBackgroundFocusBlocked(false)
            focusActiveWebViewIfNeeded()
            updateSoftkeyLabels()
        }
    }

    private fun createWebViewListener(wv: T9WebView): T9WebView.Listener {
        return object : T9WebView.Listener {
            override fun onPageStarted(url: String) {
                if (url == "about:blank") return
                val tab = tabForWebView(wv) ?: return
                if (tab.isSpeedDial) return
                tab.isLoading = true
                tab.url = url
                tab.progress = 10
                if (tab == activeTab()) {
                    syncAddressBar(tab)
                    updateSoftkeyLabels()
                }
            }

            override fun onPageFinished(url: String, title: String) {
                if (url == "about:blank") return
                val tab = tabForWebView(wv) ?: return
                if (tab.isSpeedDial) return
                tab.isLoading = false
                tab.url = url
                if (title.isNotBlank()) tab.title = title
                tab.progress = 100
                db.recordHistory(tab.title, url)
                if (tab == activeTab()) {
                    syncAddressBar(tab)
                    addressBar.setProgress(0)
                    updateSoftkeyLabels()
                }
            }

            override fun onProgressChanged(progress: Int) {
                val tab = tabForWebView(wv) ?: return
                if (tab.isSpeedDial) return
                tab.progress = progress
                if (tab == activeTab()) addressBar.setProgress(progress)
            }

            override fun onTitleChanged(title: String) {
                val tab = tabForWebView(wv) ?: return
                if (tab.isSpeedDial) return
                if (title.isNotBlank()) tab.title = title
                if (tab == activeTab()) syncAddressBar(tab)
            }

            override fun onFaviconReceived(url: String, icon: Bitmap) {
                faviconManager.cacheFromWebView(url, icon)
                if (speedDialView.visibility == View.VISIBLE) {
                    speedDialView.refreshFavicons()
                }
            }

            override fun onTouchIconUrlReceived(pageUrl: String, iconUrl: String) {
                faviconManager.cacheTouchIconUrl(pageUrl, iconUrl) {
                    if (speedDialView.visibility == View.VISIBLE) {
                        speedDialView.refreshFavicons()
                    }
                }
            }

            override fun onEditingStateChanged(editing: Boolean) {
                if (wv == activeTab()?.webView) {
                    updateSoftkeyLabels()
                }
            }

            override fun onFindMatches(activeOrdinal: Int, totalMatches: Int) {
                if (wv == activeTab()?.webView && findBar.isShowing()) {
                    findBar.setMatchCount(activeOrdinal, totalMatches)
                }
            }

            override fun onScrollChanged(scrollY: Int, oldScrollY: Int) {
                if (wv != activeTab()?.webView || !activeTabIsWeb() || isAnyOverlayShowing()) return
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
                mimeType: String
            ) {
                val res = downloadHelper.enqueueDownload(
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                    isImage = mimeType.startsWith("image/", ignoreCase = true)
                )
                toast(res.message)
            }

            override fun onExternalUriRequested(uri: Uri) {
                val opened = runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                }.isSuccess
                if (!opened) {
                    toast("No app for ${uri.scheme ?: "link"}")
                }
            }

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
        // 1. URL input overlay active: trap focus inside EditText, protect T9 IME Center word selection
        if (urlInputOverlay.isShowing()) {
            if (action == KeyEvent.ACTION_DOWN) {
                return urlInputOverlay.handleKeyDown(key)
            }
            if (urlInputOverlay.isWithinOpenGracePeriod()) {
                return true
            }
            return key == LogicalKey.RIGHT_SOFTKEY ||
                key == LogicalKey.LEFT_SOFTKEY ||
                key == LogicalKey.CENTER_SOFTKEY ||
                key == LogicalKey.UP ||
                key == LogicalKey.DOWN
        }

        // 2. Find-in-page bar active
        if (findBar.isShowing()) {
            if (action == KeyEvent.ACTION_DOWN) {
                when (key) {
                    LogicalKey.RIGHT_SOFTKEY -> {
                        findBar.close()
                        return true
                    }
                    LogicalKey.UP, LogicalKey.CENTER_SOFTKEY -> {
                        activeTab()?.webView?.findNext(false)
                        return true
                    }
                    LogicalKey.DOWN, LogicalKey.CENTER, LogicalKey.LEFT_SOFTKEY -> {
                        activeTab()?.webView?.findNext(true)
                        return true
                    }
                    else -> return false
                }
            }
            return key == LogicalKey.CENTER_SOFTKEY
        }

        // 3. Popup menu active
        if (menuOverlay.isShowing()) {
            return if (action == KeyEvent.ACTION_DOWN) menuOverlay.handleKeyDown(key) else true
        }

        // 4. Fullscreen list overlay active (Bookmarks / History / Tabs / Settings)
        if (listOverlay.isShowing()) {
            return if (action == KeyEvent.ACTION_DOWN) listOverlay.handleKeyDown(key) else true
        }

        // 5. Text input focused inside WebView: intercept Right Softkey (Done/blur) & absorb Center Softkey
        val isEditingWebInput = activeTabIsWeb() && (activeTab()?.webView?.isEditingText == true)
        if (isEditingWebInput) {
            if (key == LogicalKey.CENTER_SOFTKEY) {
                return true
            }
            if (action == KeyEvent.ACTION_DOWN && key == LogicalKey.RIGHT_SOFTKEY) {
                activeTab()?.webView?.exitTextInput()
                return true
            }
            if (action == KeyEvent.ACTION_UP && key == LogicalKey.RIGHT_SOFTKEY) {
                return true
            }
            return false
        }

        // 6. Global Opera Mini '#' and '*' chord shortcuts (long-press shows cheat-sheet)
        if (action == KeyEvent.ACTION_DOWN) {
            if ((key == LogicalKey.POUND || key == LogicalKey.STAR) && repeatCount > 0) {
                // Key repeat while holding '#' or '*' immediately shows the shortcut sheet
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

        // 7. Softkeys on main browser screen (long-press Back on webpage jumps straight to Speed Dial)
        if (key == LogicalKey.LEFT_SOFTKEY) {
            if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) {
                openMainMenu()
            }
            return true
        }
        if (key == LogicalKey.CENTER_SOFTKEY) {
            // Optional hardware shortcut key on 3-softkey phones (strictly mirrors Menu / chord actions)
            if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) {
                if (activeTabIsWeb()) {
                    reloadOrStopActiveTab()
                } else {
                    openUrlInput()
                }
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
                return true
            } else if (action == KeyEvent.ACTION_UP) {
                if (backPressedOnWeb) {
                    val firedLong = backLongPressFired
                    backPressedOnWeb = false
                    backLongPressFired = false
                    uiHandler.removeCallbacks(backLongPressRunnable)
                    if (!firedLong) {
                        handleBackNavigation()
                    }
                }
                return true
            }
            return true
        }

        // 8. Speed Dial grid navigation
        val tab = activeTab() ?: return false
        if (tab.isSpeedDial) {
            return if (action == KeyEvent.ACTION_DOWN) speedDialView.handleKeyDown(key) else true
        }

        // 9. WebView dual-mode navigation (Virtual Pointer / Focus Jump)
        return navController.handleKeyEvent(key, action, repeatCount)
    }

    private fun executeChordAction(action: ShortcutChordController.Action) {
        when (action) {
            ShortcutChordController.Action.OPEN_ADDRESS_BAR -> openUrlInput()
            ShortcutChordController.Action.OPEN_BOOKMARKS -> openBookmarks()
            ShortcutChordController.Action.OPEN_FIND_IN_PAGE -> openFindInPage()
            ShortcutChordController.Action.GO_SPEED_DIAL -> goSpeedDialInActiveTab()
            ShortcutChordController.Action.OPEN_HISTORY -> openHistory()
            ShortcutChordController.Action.SHOW_PAGE_INFO -> showPageInfo()
            ShortcutChordController.Action.OPEN_SETTINGS -> openSettings()
            ShortcutChordController.Action.TOGGLE_NAV_MODE -> toggleNavMode()
            ShortcutChordController.Action.TOGGLE_NIGHT_MODE -> toggleNightMode()
            ShortcutChordController.Action.RELOAD_OR_STOP -> reloadOrStopActiveTab()
            ShortcutChordController.Action.OPEN_TABS -> openTabSwitcher()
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
            ShortcutChordController.Action.OPEN_DOWNLOADS -> openDownloads()
        }
    }

    private fun clearChordHints() {
        holdingChordPrefix = ShortcutChordController.Prefix.NONE
        uiHandler.removeCallbacks(showChordHintRunnable)
        uiHandler.removeCallbacks(hideChordHintTimeoutRunnable)
        shortcutHintOverlay.hide()
        addressBar.setChordHint(null)
    }

    private fun disarmDestructiveAction() {
        uiHandler.removeCallbacks(resetDestructiveSoftkeyRunnable)
        if (destructiveGuard.isArmedFor("history_clear") || currentListLeftLabel.isNotEmpty()) {
            destructiveGuard.reset()
            if (listOverlay.isShowing() && currentListLeftLabel.isNotEmpty()) {
                setSoftkeys(currentListLeftLabel, currentListCenterLabel, currentListRightLabel)
            }
        } else {
            destructiveGuard.reset()
        }
    }

    private fun confirmDestructive(targetKey: String, hintToast: String): Boolean {
        val state = destructiveGuard.press(targetKey)
        uiHandler.removeCallbacks(resetDestructiveSoftkeyRunnable)
        if (state == TwoStepConfirmGuard.State.ARMED) {
            setSoftkeys("Confirm?", currentListCenterLabel, currentListRightLabel)
            toast(hintToast)
            uiHandler.postDelayed(resetDestructiveSoftkeyRunnable, 2500L)
            return false
        }
        setSoftkeys(currentListLeftLabel, currentListCenterLabel, currentListRightLabel)
        return true
    }

    private fun toggleFullscreen() {
        isFullscreenLocked = !isFullscreenLocked
        if (!isFullscreenLocked) topBarHiddenByScroll = false
        updateTopBarVisibility()
        toast(if (isFullscreenLocked) "Fullscreen ON (**)" else "Fullscreen OFF")
    }

    private fun handleTopBoundaryUp() {
        if (addressBar.visibility != View.VISIBLE) {
            isFullscreenLocked = false
            topBarHiddenByScroll = false
            updateTopBarVisibility()
            lastTopBoundaryUpMs = SystemClock.uptimeMillis()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastTopBoundaryUpMs < 1600L) {
            lastTopBoundaryUpMs = 0L
            openUrlInput()
        } else {
            lastTopBoundaryUpMs = now
            toast("Press ↑ again for Address")
        }
    }

    private fun updateTopBarVisibility() {
        val shouldShow = !activeTabIsWeb() ||
            isAnyOverlayShowing() ||
            (!isFullscreenLocked && !topBarHiddenByScroll)
        addressBar.visibility = if (shouldShow) View.VISIBLE else View.GONE
        if (::softkeyAdapter.isInitialized) {
            applySystemBarMode()
        }
    }

    private fun openMainMenu() {
        val tab = activeTab()
        val isSpeedDial = tab?.isSpeedDial != false
        val items = ArrayList<OperaMenuOverlay.MenuItem>()
        items.add(OperaMenuOverlay.MenuItem("url", "Enter Address", "#1", R.drawable.ic_search))
        if (!isSpeedDial) {
            val reloadLabel = if (tab?.isLoading == true) "Stop" else "Reload"
            items.add(OperaMenuOverlay.MenuItem("reload", reloadLabel, "#0", R.drawable.ic_refresh))
        }
        if (!isSpeedDial && tab?.webView?.canGoForward() == true) {
            items.add(OperaMenuOverlay.MenuItem("forward", "Forward", "→", R.drawable.ic_forward))
        }
        items.add(OperaMenuOverlay.MenuItem("tabs", "Tabs", "*#", R.drawable.ic_tabs))
        items.add(OperaMenuOverlay.MenuItem("library", "Library", "#2", R.drawable.ic_library))
        if (isSpeedDial) {
            items.add(OperaMenuOverlay.MenuItem("edit_sd", "Edit Dial #${speedDialView.getSelectedSlot()}", "", R.drawable.ic_edit))
            items.add(OperaMenuOverlay.MenuItem("new_tab", "New Tab", "*1", R.drawable.ic_add))
        } else {
            items.add(OperaMenuOverlay.MenuItem("add_bm", "Bookmark Page", "", R.drawable.ic_add))
            items.add(OperaMenuOverlay.MenuItem("find", "Find in Page", "#3", R.drawable.ic_search))
        }
        items.add(OperaMenuOverlay.MenuItem("settings", "Settings", "#7", R.drawable.ic_settings))
        items.add(OperaMenuOverlay.MenuItem("exit", "Exit", "", R.drawable.ic_exit))

        menuOverlay.show(items, isNightActive(), triggerKey = LogicalKey.LEFT_SOFTKEY)
        updateTopBarVisibility()
        // Anti-mispress: Left softkey no longer confirms item #1; leave center blank on 3-softkey hardware
        setSoftkeys("", if (hasDedicatedCenterSoftkey) "" else "Select", "Close")
    }

    private fun openLinkContextMenu(target: WebTargetInfo?) {
        contextMenuTarget = target
        val items = ArrayList<OperaMenuOverlay.MenuItem>()
        if (target?.hasLink == true) {
            items.add(OperaMenuOverlay.MenuItem("ctx_open_new", "Open in New Tab", "", R.drawable.ic_add))
            items.add(OperaMenuOverlay.MenuItem("ctx_open_bg", "Open in Bg Tab", "", R.drawable.ic_tabs))
            items.add(OperaMenuOverlay.MenuItem("ctx_copy_link", "Copy Link", "", R.drawable.ic_copy))
            items.add(OperaMenuOverlay.MenuItem("ctx_bm_link", "Bookmark Link", "", R.drawable.ic_star))
        }
        if (target?.hasImage == true) {
            items.add(OperaMenuOverlay.MenuItem("ctx_save_img", "Save Image", "", R.drawable.ic_download))
            items.add(OperaMenuOverlay.MenuItem("ctx_open_img", "Open Image", "", R.drawable.ic_image))
            items.add(OperaMenuOverlay.MenuItem("ctx_copy_img", "Copy Image URL", "", R.drawable.ic_copy))
        }
        if (items.isEmpty()) {
            // No specific link/image under pointer: show clean page-level actions
            items.add(OperaMenuOverlay.MenuItem("ctx_reload", "Reload Page", "#0", R.drawable.ic_refresh))
            items.add(OperaMenuOverlay.MenuItem("ctx_copy_page", "Copy Page URL", "", R.drawable.ic_copy))
            items.add(OperaMenuOverlay.MenuItem("add_bm", "Bookmark Page", "", R.drawable.ic_star))
            items.add(OperaMenuOverlay.MenuItem("find", "Find in Page", "#3", R.drawable.ic_search))
            items.add(OperaMenuOverlay.MenuItem("settings", "Settings", "#7", R.drawable.ic_settings))
        }

        menuOverlay.show(items, isNightActive(), triggerKey = LogicalKey.DIGIT_1)
        updateTopBarVisibility()
        setSoftkeys("", if (hasDedicatedCenterSoftkey) "" else "Select", "Close")
    }

    private fun handleMenuSelection(id: String) {
        val target = contextMenuTarget
        when (id) {
            "url" -> openUrlInput()
            "reload" -> reloadOrStopActiveTab()
            "forward" -> activeTab()?.webView?.let { if (it.canGoForward()) it.goForward() }
            "tabs" -> openTabSwitcher()
            "new_tab" -> {
                tabManager.createTab(null)
                syncActiveTabUi()
            }
            "library" -> openLibrary(lastLibraryTab)
            "bookmarks" -> openBookmarks()
            "add_bm" -> {
                val tab = activeTab()
                if (tab != null && !tab.isSpeedDial) {
                    db.addBookmark(tab.title, tab.url)
                    toast("Bookmarked")
                }
            }
            "edit_sd" -> openSpeedDialEditor(speedDialView.getSelectedSlot(), speedDialView.getSelectedItem())
            "history" -> openHistory()
            "downloads" -> openDownloads()
            "find" -> openFindInPage()
            "nav_mode" -> toggleNavMode()
            "night" -> toggleNightMode()
            "settings" -> openSettings()
            "exit" -> confirmExit()
            "ctx_open_new" -> {
                if (target?.hasLink == true) {
                    val parentId = activeTab()?.id
                    tabManager.createTab(target.href, parentTabId = parentId)
                    syncActiveTabUi()
                }
            }
            "ctx_open_bg" -> {
                if (target?.hasLink == true) {
                    val parentId = activeTab()?.id
                    tabManager.createBackgroundTab(target.href, parentTabId = parentId)
                    addressBar.setTabCount(tabManager.count())
                    toast("Opened in bg tab [${tabManager.count()}]")
                }
            }
            "ctx_copy_link" -> {
                if (target?.hasLink == true) copyToClipboard("Link", target.href)
            }
            "ctx_bm_link" -> {
                if (target?.hasLink == true) {
                    db.addBookmark(target.text.ifBlank { UrlNormalizer.displayHost(target.href) }, target.href)
                    toast("Link bookmarked")
                }
            }
            "ctx_save_img" -> {
                if (target?.hasImage == true) {
                    val ua = activeTab()?.webView?.settings?.userAgentString
                    val res = downloadHelper.enqueueDownload(
                        url = target.imgSrc,
                        userAgent = ua,
                        isImage = true
                    )
                    toast(res.message)
                }
            }
            "ctx_open_img" -> {
                if (target?.hasImage == true) {
                    val parentId = activeTab()?.id
                    tabManager.createTab(target.imgSrc, parentTabId = parentId)
                    syncActiveTabUi()
                }
            }
            "ctx_copy_img" -> {
                if (target?.hasImage == true) copyToClipboard("Image URL", target.imgSrc)
            }
            "ctx_zoom" -> cycleQuickZoom()
            "ctx_reflow" -> {
                prefs.singleColumn = !prefs.singleColumn
                applyGlobalThemeAndSettings()
                toast(if (prefs.singleColumn) "Single Column ON" else "Single Column OFF")
            }
            "ctx_reload" -> reloadOrStopActiveTab()
            "ctx_copy_page" -> {
                activeTab()?.url?.let { copyToClipboard("Page URL", it) }
            }
        }
    }

    private fun cycleQuickZoom() {
        prefs.zoomPercent = ZoomMode.nextZoomPercent(prefs.zoomPercent)
        applyGlobalThemeAndSettings()
        toast("${prefs.zoomMode.shortLabel} Zoom: ${prefs.zoomPercent}%")
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        toast("$label copied")
    }

    private fun openUrlInput() {
        editingSpeedDialSlot = -1
        setBackgroundFocusBlocked(true)
        urlInputOverlay.show(activeTab()?.url.orEmpty(), isNightActive())
        updateTopBarVisibility()
        setSoftkeys("Go", "", "Cancel")
    }

    private fun openSpeedDialEditor(slot: Int, existing: SpeedDialItem?) {
        editingSpeedDialSlot = slot
        setBackgroundFocusBlocked(true)
        urlInputOverlay.show(
            existing?.url.orEmpty(),
            isNightActive(),
            "EDIT SPEED DIAL #$slot (Empty=Clear)"
        )
        setSoftkeys("Save", "", "Cancel")
    }

    private fun openFindInPage() {
        if (!activeTabIsWeb()) {
            toast("Open a webpage first")
            return
        }
        setBackgroundFocusBlocked(true)
        findBar.open()
        setSoftkeys("Next", if (hasDedicatedCenterSoftkey) "Prev" else "", "Close")
    }

    private fun focusActiveWebViewIfNeeded() {
        val tab = activeTab()
        if (tab != null && !tab.isSpeedDial) {
            tab.webView.requestFocus()
        } else {
            rootLayout.requestFocus()
        }
    }

    private fun setBackgroundFocusBlocked(blocked: Boolean) {
        val mode = if (blocked) {
            ViewGroup.FOCUS_BLOCK_DESCENDANTS
        } else {
            ViewGroup.FOCUS_AFTER_DESCENDANTS
        }
        webContainer.descendantFocusability = mode
        speedDialView.descendantFocusability = mode
    }

    private fun openBookmarks() = openLibrary(LibraryTab.BOOKMARKS)

    private fun openHistory() = openLibrary(LibraryTab.HISTORY)

    private fun openDownloads() = openLibrary(LibraryTab.DOWNLOADS)

    /**
     * Unified 3-tab Library overlay (Bookmarks | History | Downloads) navigated with Left/Right keys.
     * Existing chord shortcuts (#2, #5, *8) jump straight to their corresponding tab.
     */
    private fun openLibrary(initialTab: LibraryTab) {
        val tabTitles = LibraryTab.entries.map { it.label }

        fun buildRowsFor(tab: LibraryTab): List<ListOverlayView.RowItem> = when (tab) {
            LibraryTab.BOOKMARKS -> db.getBookmarks().map {
                ListOverlayView.RowItem(
                    id = it.id.toString(),
                    title = it.title,
                    subtitle = UrlNormalizer.displayHost(it.url),
                    faviconUrl = it.url,
                    fallbackIconRes = R.drawable.ic_star
                )
            }
            LibraryTab.HISTORY -> db.getHistory().map {
                ListOverlayView.RowItem(
                    id = it.id.toString(),
                    title = it.title,
                    subtitle = UrlNormalizer.displayHost(it.url),
                    faviconUrl = it.url,
                    fallbackIconRes = R.drawable.ic_globe
                )
            }
            LibraryTab.DOWNLOADS -> db.getDownloads().map { item ->
                ListOverlayView.RowItem(
                    id = item.id.toString(),
                    title = item.fileName,
                    subtitle = UrlNormalizer.displayHost(item.url),
                    valueRight = downloadHelper.queryStatusLabel(item.systemDownloadId),
                    faviconUrl = item.url,
                    fallbackIconRes = R.drawable.ic_download
                )
            }
        }

        fun selectHandlerFor(tab: LibraryTab): (ListOverlayView.RowItem, Int) -> Unit = when (tab) {
            LibraryTab.BOOKMARKS -> { row, _ ->
                val bm = db.getBookmarks().firstOrNull { it.id.toString() == row.id }
                listOverlay.hide()
                if (bm != null) loadUrlInActiveTab(bm.url)
            }
            LibraryTab.HISTORY -> { row, _ ->
                val item = db.getHistory().firstOrNull { it.id.toString() == row.id }
                listOverlay.hide()
                if (item != null) loadUrlInActiveTab(item.url)
            }
            LibraryTab.DOWNLOADS -> { row, _ ->
                val item = db.getDownloads().firstOrNull { it.id.toString() == row.id }
                if (item != null && !downloadHelper.openDownload(item)) {
                    toast("File not ready or no viewer")
                }
            }
        }

        fun secondaryHandlerFor(tab: LibraryTab): (ListOverlayView.RowItem?, Int) -> Unit = when (tab) {
            LibraryTab.BOOKMARKS -> { row, _ ->
                if (row != null && confirmDestructive("bm_${row.id}", "Press Del again to remove")) {
                    db.deleteBookmark(row.id.toLong())
                    listOverlay.updateRows(buildRowsFor(LibraryTab.BOOKMARKS))
                }
            }
            LibraryTab.HISTORY -> { _, _ ->
                if (db.getHistory().isNotEmpty() && confirmDestructive("history_clear", "Press Clear again to wipe all")) {
                    db.clearHistory()
                    listOverlay.updateRows(emptyList())
                    toast("History cleared")
                }
            }
            LibraryTab.DOWNLOADS -> { row, _ ->
                if (row != null && confirmDestructive("dl_${row.id}", "Press Del again to remove")) {
                    db.deleteDownload(row.id.toLong())
                    listOverlay.updateRows(buildRowsFor(LibraryTab.DOWNLOADS))
                }
            }
        }

        fun syncSoftkeysFor(tab: LibraryTab) {
            currentListLeftLabel = if (tab == LibraryTab.HISTORY) "Clear" else "Del"
            currentListCenterLabel = if (hasDedicatedCenterSoftkey) "" else "Open"
            currentListRightLabel = "Back"
            destructiveGuard.reset()
            setSoftkeys(currentListLeftLabel, currentListCenterLabel, currentListRightLabel)
        }

        lastLibraryTab = initialTab
        listOverlay.show(
            title = "LIBRARY",
            rows = buildRowsFor(initialTab),
            night = isNightActive(),
            onSelect = selectHandlerFor(initialTab),
            onSecondary = secondaryHandlerFor(initialTab),
            tabs = tabTitles,
            activeTab = initialTab.index,
            onTabChanged = { newIdx ->
                val targetTab = LibraryTab.fromIndex(newIdx)
                lastLibraryTab = targetTab
                listOverlay.updateTabContent(
                    activeTab = targetTab.index,
                    rows = buildRowsFor(targetTab),
                    onSelect = selectHandlerFor(targetTab),
                    onSecondary = secondaryHandlerFor(targetTab)
                )
                syncSoftkeysFor(targetTab)
            }
        )
        updateTopBarVisibility()
        syncSoftkeysFor(initialTab)
    }

    private fun openTabSwitcher() {
        fun buildRows(): List<ListOverlayView.RowItem> {
            val rows = ArrayList<ListOverlayView.RowItem>()
            rows.add(ListOverlayView.RowItem("NEW", "New Tab", fallbackIconRes = R.drawable.ic_add))
            tabManager.allTabs().forEachIndexed { idx, t ->
                val marker = if (idx == tabManager.activeIndex) "▶ " else ""
                rows.add(
                    ListOverlayView.RowItem(
                        id = "TAB_$idx",
                        title = "$marker${t.title}",
                        subtitle = UrlNormalizer.displayHost(t.url),
                        faviconUrl = if (t.isSpeedDial) "" else t.url,
                        fallbackIconRes = if (t.isSpeedDial) R.drawable.ic_home else R.drawable.ic_globe
                    )
                )
            }
            return rows
        }

        currentListLeftLabel = "Close"
        currentListCenterLabel = if (hasDedicatedCenterSoftkey) "New Tab" else "Open"
        currentListRightLabel = "Back"
        destructiveGuard.reset()

        listOverlay.show(
            title = "TABS (${tabManager.count()}/8)",
            rows = buildRows(),
            night = isNightActive(),
            initialSelection = tabManager.activeIndex + 1,
            onSelect = { row, _ ->
                listOverlay.hide()
                if (row.id == "NEW") {
                    tabManager.createTab(null)
                } else {
                    val idx = row.id.removePrefix("TAB_").toIntOrNull() ?: 0
                    tabManager.switchTo(idx)
                }
                syncActiveTabUi()
            },
            onSecondary = { row, _ ->
                if (row != null && row.id.startsWith("TAB_")) {
                    val idx = row.id.removePrefix("TAB_").toIntOrNull() ?: return@show
                    tabManager.closeTab(idx)
                    syncActiveTabUi()
                    listOverlay.updateRows(buildRows())
                }
            },
            onCenterShortcut = {
                listOverlay.hide()
                tabManager.createTab(null)
                syncActiveTabUi()
            }
        )
        updateTopBarVisibility()
        setSoftkeys(currentListLeftLabel, currentListCenterLabel, currentListRightLabel)
    }

    private fun openSettings(initialSelection: Int = 0) {
        fun buildRows(): List<ListOverlayView.RowItem> = listOf(
            ListOverlayView.RowItem("nav", "Nav Mode", valueRight = if (prefs.navMode == NavMode.POINTER) "Pointer" else "Focus"),
            ListOverlayView.RowItem("night", "Night Mode", valueRight = prefs.nightMode.label),
            ListOverlayView.RowItem("zoom_mode", "Zoom Mode", valueRight = prefs.zoomMode.label),
            ListOverlayView.RowItem("zoom", "Zoom Level", valueRight = "${prefs.zoomPercent}%"),
            ListOverlayView.RowItem("reflow", "Single Column", valueRight = if (prefs.singleColumn) "ON" else "OFF"),
            ListOverlayView.RowItem("autohide", "Auto-Hide Bar", valueRight = if (prefs.autoHideTopBar) "ON" else "OFF"),
            ListOverlayView.RowItem("img", "Load Images", valueRight = if (prefs.blockImages) "OFF" else "ON"),
            ListOverlayView.RowItem("ua", "User-Agent", valueRight = when (prefs.userAgentMode) {
                UserAgentMode.MOBILE -> "Mobile"
                UserAgentMode.DESKTOP -> "Desktop"
                UserAgentMode.OPERA_MINI -> "Opera Mini"
            }),
            ListOverlayView.RowItem("search", "Search Engine", valueRight = "${prefs.searchEngine.label} ›"),
            ListOverlayView.RowItem("scroll28", "2/8/4/6 Scroll", valueRight = if (prefs.pageScrollKeys) "ON" else "OFF"),
            ListOverlayView.RowItem("sysnav", "Bottom Bar", valueRight = SoftkeyBarAdapterFactory.labelFor(prefs.bottomBarMode)),
            ListOverlayView.RowItem(
                "clear_data",
                "Clear Data",
                valueRight = if (destructiveGuard.isArmedFor("clear_all_data")) "Confirm?" else "Run"
            )
        )

        currentListLeftLabel = ""
        currentListCenterLabel = if (hasDedicatedCenterSoftkey) "" else "Toggle"
        currentListRightLabel = "Done"
        destructiveGuard.reset()

        listOverlay.show(
            title = "SETTINGS",
            rows = buildRows(),
            night = isNightActive(),
            initialSelection = initialSelection,
            onSelect = { row, idx ->
                if (row.id != "clear_data") {
                    destructiveGuard.reset()
                }
                if (row.id == "search") {
                    openSearchEnginePicker(returnSelectionIdx = idx)
                    return@show
                }
                var themeChanged = false
                when (row.id) {
                    "nav" -> {
                        prefs.navMode = if (prefs.navMode == NavMode.POINTER) NavMode.FOCUS else NavMode.POINTER
                    }
                    "night" -> {
                        prefs.nightMode = NightMode.next(prefs.nightMode)
                        themeChanged = true
                    }
                    "zoom_mode" -> {
                        prefs.zoomMode = if (prefs.zoomMode == ZoomMode.TEXT) ZoomMode.PAGE else ZoomMode.TEXT
                    }
                    "zoom" -> {
                        prefs.zoomPercent = ZoomMode.nextZoomPercent(prefs.zoomPercent)
                    }
                    "reflow" -> prefs.singleColumn = !prefs.singleColumn
                    "autohide" -> {
                        prefs.autoHideTopBar = !prefs.autoHideTopBar
                        if (!prefs.autoHideTopBar) topBarHiddenByScroll = false
                        updateTopBarVisibility()
                    }
                    "ua" -> {
                        val modes = UserAgentMode.entries
                        val nextIdx = (modes.indexOf(prefs.userAgentMode) + 1) % modes.size
                        prefs.userAgentMode = modes[nextIdx]
                    }
                    "img" -> prefs.blockImages = !prefs.blockImages
                    "scroll28" -> prefs.pageScrollKeys = !prefs.pageScrollKeys
                    "sysnav" -> {
                        val modes = SoftkeyBarAdapterFactory.availableModes()
                        val nextIdx = (modes.indexOf(prefs.bottomBarMode) + 1) % modes.size
                        prefs.bottomBarMode = modes[nextIdx]
                        applySystemBarMode()
                        setSoftkeys("", currentListCenterLabel, "Done")
                    }
                    "clear_data" -> {
                        val state = destructiveGuard.press("clear_all_data")
                        if (state == TwoStepConfirmGuard.State.ARMED) {
                            toast("Press OK again to clear cache, cookies & history")
                        } else {
                            clearAllBrowsingData()
                        }
                    }
                }
                applyGlobalThemeAndSettings()
                if (themeChanged) {
                    openSettings(initialSelection = idx)
                } else {
                    listOverlay.updateRows(buildRows(), keepSelection = true)
                }
            }
        )
        updateTopBarVisibility()
        // Anti-mispress: Left Softkey unbound; D-Pad OK toggles, Right exits
        setSoftkeys("", currentListCenterLabel, "Done")
    }

    /**
     * Dedicated sub-list for selecting the search engine (also structured to support future
     * custom search engine entries). Pressing Back returns cleanly to Settings.
     */
    private fun openSearchEnginePicker(returnSelectionIdx: Int) {
        val engines = SearchEngine.entries
        val activeIdx = engines.indexOf(prefs.searchEngine).coerceAtLeast(0)
        val rows = engines.map { engine ->
            val selected = engine == prefs.searchEngine
            ListOverlayView.RowItem(
                id = engine.code,
                title = engine.label,
                subtitle = UrlNormalizer.displayHost(engine.queryUrlPrefix.substringBefore("?")),
                valueRight = if (selected) "✓" else "",
                faviconUrl = engine.queryUrlPrefix,
                fallbackIconRes = R.drawable.ic_search
            )
        }

        currentListLeftLabel = ""
        currentListCenterLabel = if (hasDedicatedCenterSoftkey) "" else "Select"
        currentListRightLabel = "Back"
        destructiveGuard.reset()

        listOverlay.show(
            title = "SEARCH ENGINE",
            rows = rows,
            night = isNightActive(),
            initialSelection = activeIdx,
            onSelect = { row, _ ->
                prefs.searchEngine = SearchEngine.fromCode(row.id)
                toast("Search: ${prefs.searchEngine.label}")
                openSettings(initialSelection = returnSelectionIdx)
            },
            onBack = {
                openSettings(initialSelection = returnSelectionIdx)
            }
        )
        updateTopBarVisibility()
        setSoftkeys("", currentListCenterLabel, "Back")
    }

    private fun clearAllBrowsingData() {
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

    private fun showPageInfo() {
        val tab = activeTab() ?: return
        val canShare = !tab.isSpeedDial && (tab.url.startsWith("http://") || tab.url.startsWith("https://"))
        val rows = listOf(
            ListOverlayView.RowItem("t", "Title", tab.title),
            ListOverlayView.RowItem("u", "URL", tab.url),
            ListOverlayView.RowItem("s", "Security", if (tab.url.startsWith("https://")) "HTTPS" else "HTTP")
        )
        currentListLeftLabel = if (canShare) "Share" else ""
        currentListCenterLabel = if (hasDedicatedCenterSoftkey) "" else "Copy"
        currentListRightLabel = "Back"
        destructiveGuard.reset()

        listOverlay.show(
            title = "PAGE INFO",
            rows = rows,
            night = isNightActive(),
            onSelect = { row, _ ->
                when (row.id) {
                    "t" -> copyToClipboard("Title", tab.title)
                    "u" -> copyToClipboard("URL", tab.url)
                    else -> listOverlay.hide()
                }
            },
            onSecondary = if (canShare) {
                { _, _ ->
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, tab.title)
                        putExtra(Intent.EXTRA_TEXT, tab.url)
                    }
                    runCatching { startActivity(Intent.createChooser(share, "Share URL")) }
                }
            } else {
                null
            }
        )
        updateTopBarVisibility()
        setSoftkeys(currentListLeftLabel, currentListCenterLabel, currentListRightLabel)
    }

    private fun toggleNavMode() {
        prefs.navMode = if (prefs.navMode == NavMode.POINTER) NavMode.FOCUS else NavMode.POINTER
        applyGlobalThemeAndSettings()
        toast("Mode: ${prefs.navMode.label}")
    }

    private fun toggleNightMode() {
        prefs.nightMode = NightMode.next(prefs.nightMode)
        applyGlobalThemeAndSettings()
        toast("Night Mode: ${prefs.nightMode.label}")
    }

    private fun isNightActive(): Boolean = when (prefs.nightMode) {
        NightMode.ON -> true
        NightMode.OFF -> false
        NightMode.SYSTEM ->
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    private fun reloadOrStopActiveTab() {
        val tab = activeTab() ?: return
        if (tab.isSpeedDial) return
        if (tab.isLoading) {
            tab.webView.stopLoading()
            tab.isLoading = false
            syncAddressBar(tab)
            addressBar.setProgress(0)
            updateSoftkeyLabels()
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

    private fun loadUrlInActiveTab(url: String, allowHttpFallback: Boolean = false) {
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
        // Attach WebView to window BEFORE loadUrl so Chromium never drops or stalls navigation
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

    private fun syncActiveTabUi() {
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
            webContainer.addView(tab.webView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
            navController.attachWebView(tab.webView, isSpeedDial = false)
            if (!isAnyOverlayShowing()) {
                tab.webView.requestFocus()
            }
        }
        syncAddressBar(tab)
        addressBar.setTabCount(tabManager.count())
        addressBar.setProgress(if (tab.isLoading) tab.progress else 0)
        topBarHiddenByScroll = false
        updateTopBarVisibility()
        updateSoftkeyLabels()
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

    private fun applyGlobalThemeAndSettings() {
        val night = isNightActive()
        addressBar.applyTheme(night)
        softkeyBar.applyTheme(night)
        speedDialView.applyTheme(night)
        findBar.applyTheme(night)

        navController.pageScrollKeysEnabled = prefs.pageScrollKeys
        navController.setMode(prefs.navMode)

        for (tab in tabManager.allTabs()) {
            tab.webView.applySettings(
                night,
                prefs.zoomMode,
                prefs.zoomPercent,
                prefs.userAgentMode,
                prefs.blockImages,
                prefs.singleColumn
            )
        }
        updateSoftkeyLabels()
    }

    private fun updateSoftkeyLabels() {
        updateTopBarVisibility()
        if (isAnyOverlayShowing()) return
        val tab = activeTab()
        if (tab == null || tab.isSpeedDial) {
            setSoftkeys("Menu", if (hasDedicatedCenterSoftkey) "URL" else "Open", "Exit")
        } else if (tab.webView.isEditingText) {
            setSoftkeys("Menu", if (hasDedicatedCenterSoftkey) "" else "Type", "Done")
        } else {
            val center = if (hasDedicatedCenterSoftkey) {
                if (tab.isLoading) "Stop" else "Reload"
            } else {
                if (prefs.navMode == NavMode.POINTER) "Click" else "Select"
            }
            setSoftkeys("Menu", center, "Back")
        }
    }

    private fun isAnyOverlayShowing(): Boolean =
        menuOverlay.isShowing() || listOverlay.isShowing() || urlInputOverlay.isShowing() || findBar.isShowing()

    private fun activeTab(): BrowserTab? =
        if (::tabManager.isInitialized) tabManager.activeTab() else null

    private fun activeTabIsWeb(): Boolean = activeTab()?.isSpeedDial == false

    private fun tabForWebView(wv: T9WebView): BrowserTab? =
        tabManager.allTabs().firstOrNull { it.webView === wv }

    private fun toast(msg: String) {
        activeToast?.cancel()
        activeToast = Toast.makeText(this, msg, Toast.LENGTH_SHORT).also { it.show() }
    }

    /**
     * Uses platform [AlertDialog] with DeviceDefault alert theme so OEM frameworks (e.g. Sonim /
     * Keitai) automatically bind Yes/Cancel buttons to their native bottom softkey navigation bar.
     */
    private fun confirmExit() {
        val themeRes = if (isNightActive()) {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        }
        AlertDialog.Builder(this, themeRes)
            .setTitle("Exit T9Mini")
            .setMessage("Close browser and all open tabs?")
            .setPositiveButton("Yes") { _, _ -> finish() }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
