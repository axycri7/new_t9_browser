package com.t9mini.browser.web

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.view.View
import android.view.ViewGroup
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
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.t9mini.browser.ui.NativeDialogs

/**
 * Shared modern browser capability host used by both `MainActivity` and `CustomTabActivity`:
 * - File chooser (`<input type="file">`, single & multi-select)
 * - Runtime web permissions (camera, microphone, DRM protected media, geolocation)
 * - HTML5 fullscreen video overlay with Back-to-exit
 * - JS alert/confirm/prompt/beforeunload, HTTP Basic Auth, SSL warning dialogs
 * - External URI / OAuth2 callback routing and Share Sheet
 */
class WebFeatureHost(
    private val activity: ComponentActivity,
    private val isNightProvider: () -> Boolean,
    private val onToast: (String) -> Unit,
    private val onAfterFullscreenVideoChanged: (Boolean) -> Unit = {}
) {
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingPermissionContinuation: ((Map<String, Boolean>) -> Unit)? = null

    private var customViewOverlay: FrameLayout? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    val isFullscreenVideoActive: Boolean
        get() = customViewOverlay != null

    private val fileChooserLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@registerForActivityResult

        val uris = if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            extractSelectedUris(result.data!!)
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    private val permissionLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val cont = pendingPermissionContinuation
        pendingPermissionContinuation = null
        cont?.invoke(grants)
    }

    fun handleExternalNavigation(
        webView: WebView,
        url: String,
        isRedirect: Boolean,
        isCustomTab: Boolean,
        onOAuthCallbackDispatched: () -> Unit
    ): Boolean {
        return ExternalUriRouter.handleExternalNavigation(
            activity = activity,
            webView = webView,
            url = url,
            isRedirect = isRedirect,
            isCustomTab = isCustomTab,
            onToast = onToast,
            onOAuthCallbackDispatched = onOAuthCallbackDispatched
        )
    }

    fun handleSslError(handler: SslErrorHandler, error: SslError): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            handler.cancel()
            return true
        }
        val host = ExternalUriRouter.extractHost(error.url.orEmpty()) ?: error.url.orEmpty()
        val reason = when (error.primaryError) {
            SslError.SSL_EXPIRED -> "Certificate has expired."
            SslError.SSL_IDMISMATCH -> "Hostname mismatch."
            SslError.SSL_NOTYETVALID -> "Certificate is not yet valid."
            SslError.SSL_UNTRUSTED -> "Certificate authority is not trusted."
            SslError.SSL_DATE_INVALID -> "Certificate date is invalid."
            else -> "SSL handshake error."
        }
        NativeDialogs.showSslError(activity, isNightProvider(), host, reason, handler)
        return true
    }

    fun handleHttpAuth(host: String, realm: String, handler: HttpAuthHandler): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            handler.cancel()
            return true
        }
        NativeDialogs.showHttpAuth(activity, isNightProvider(), host, realm, handler)
        return true
    }

    fun handleJsAlert(url: String?, message: String, result: JsResult): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            result.confirm()
            return true
        }
        val title = ExternalUriRouter.extractHost(url.orEmpty()) ?: "Page says"
        NativeDialogs.showJsAlert(activity, isNightProvider(), title, message, result)
        return true
    }

    fun handleJsConfirm(
        url: String?,
        message: String,
        result: JsResult,
        isBeforeUnload: Boolean = false
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            result.cancel()
            return true
        }
        val title = if (isBeforeUnload) {
            "Leave page?"
        } else {
            ExternalUriRouter.extractHost(url.orEmpty()) ?: "Confirm"
        }
        NativeDialogs.showJsConfirm(
            activity = activity,
            night = isNightProvider(),
            title = title,
            message = message.ifBlank { if (isBeforeUnload) "Changes may not be saved." else "" },
            result = result,
            positiveLabel = if (isBeforeUnload) "Leave" else "OK",
            negativeLabel = if (isBeforeUnload) "Stay" else "Cancel"
        )
        return true
    }

    fun handleJsPrompt(
        url: String?,
        message: String,
        defaultValue: String?,
        result: JsPromptResult
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            result.cancel()
            return true
        }
        val title = ExternalUriRouter.extractHost(url.orEmpty()) ?: "Prompt"
        NativeDialogs.showJsPrompt(activity, isNightProvider(), title, message, defaultValue, result)
        return true
    }

    fun handleShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        params: WebChromeClient.FileChooserParams
    ): Boolean {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = filePathCallback
        return try {
            val chooserIntent = params.createIntent()
            fileChooserLauncher.launch(chooserIntent)
            true
        } catch (_: Exception) {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            onToast("No file picker available")
            false
        }
    }

    fun handleWebPermissionRequest(request: PermissionRequest): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            request.deny()
            return true
        }
        val resources = request.resources ?: emptyArray()
        val host = request.origin?.host ?: request.origin?.toString().orEmpty()
        val requiredAndroidPerms = ArrayList<String>()
        val labels = ArrayList<String>()
        for (res in resources) {
            when (res) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                    requiredAndroidPerms.add(Manifest.permission.CAMERA)
                    labels.add("Camera")
                }
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                    requiredAndroidPerms.add(Manifest.permission.RECORD_AUDIO)
                    labels.add("Microphone")
                }
                PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> {
                    labels.add("Protected media")
                }
            }
        }
        if (labels.isEmpty()) {
            request.deny()
            return true
        }
        NativeDialogs.showWebPermissionPrompt(
            activity = activity,
            night = isNightProvider(),
            host = host,
            permissionSummary = labels.distinct().joinToString(", "),
            onAllow = {
                val missing = requiredAndroidPerms.distinct().filter {
                    ContextCompat.checkSelfPermission(activity, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) {
                    request.grant(resources)
                } else {
                    requestRuntimePermissions(missing) { grants ->
                        val allGranted = missing.all { grants[it] == true }
                        if (allGranted) request.grant(resources) else request.deny()
                    }
                }
            },
            onDeny = { request.deny() }
        )
        return true
    }

    fun handleGeolocationRequest(origin: String, callback: GeolocationPermissions.Callback): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            callback.invoke(origin, false, false)
            return true
        }
        val host = ExternalUriRouter.extractHost(origin) ?: origin
        NativeDialogs.showWebPermissionPrompt(
            activity = activity,
            night = isNightProvider(),
            host = host,
            permissionSummary = "Location",
            onAllow = {
                val perms = listOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
                val alreadyGranted = perms.any {
                    ContextCompat.checkSelfPermission(activity, it) == PackageManager.PERMISSION_GRANTED
                }
                if (alreadyGranted) {
                    callback.invoke(origin, true, false)
                } else {
                    requestRuntimePermissions(perms) { grants ->
                        val granted = perms.any { grants[it] == true }
                        callback.invoke(origin, granted, false)
                    }
                }
            },
            onDeny = { callback.invoke(origin, false, false) }
        )
        return true
    }

    fun showCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customViewOverlay != null) {
            callback.onCustomViewHidden()
            return
        }
        val decor = activity.window.decorView as? ViewGroup ?: run {
            callback.onCustomViewHidden()
            return
        }
        val overlay = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            addView(
                view,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        decor.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        customViewOverlay = overlay
        customViewCallback = callback

        val controller = WindowCompat.getInsetsController(activity.window, overlay)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onAfterFullscreenVideoChanged(true)
    }

    fun hideCustomView() {
        val overlay = customViewOverlay ?: return
        val callback = customViewCallback
        customViewOverlay = null
        customViewCallback = null
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
        runCatching { callback?.onCustomViewHidden() }
        onAfterFullscreenVideoChanged(false)
    }

    fun exitFullscreenVideo(): Boolean {
        if (!isFullscreenVideoActive) return false
        hideCustomView()
        return true
    }

    fun shareUrl(title: String, url: String) {
        if (url.isBlank() || url.startsWith("t9mini://")) {
            onToast("Nothing to share")
            return
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, url)
        }
        runCatching {
            activity.startActivity(Intent.createChooser(sendIntent, "Share page"))
        }.onFailure {
            onToast("No app available to share")
        }
    }

    fun onDestroy() {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        pendingPermissionContinuation = null
        hideCustomView()
    }

    private fun requestRuntimePermissions(
        permissions: List<String>,
        onResult: (Map<String, Boolean>) -> Unit
    ) {
        pendingPermissionContinuation?.invoke(emptyMap())
        pendingPermissionContinuation = onResult
        runCatching {
            permissionLauncher.launch(permissions.toTypedArray())
        }.onFailure {
            val cont = pendingPermissionContinuation
            pendingPermissionContinuation = null
            cont?.invoke(emptyMap())
        }
    }

    private fun extractSelectedUris(data: Intent): Array<Uri>? {
        val clip = data.clipData
        if (clip != null && clip.itemCount > 0) {
            val out = ArrayList<Uri>(clip.itemCount)
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { out.add(it) }
            }
            return if (out.isNotEmpty()) out.toTypedArray() else null
        }
        val single = data.data ?: return null
        return arrayOf(single)
    }
}
