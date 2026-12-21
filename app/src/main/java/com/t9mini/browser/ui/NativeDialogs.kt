package com.t9mini.browser.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.util.TypedValue
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.SslErrorHandler
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.t9mini.browser.data.SpeedDialItem
import com.t9mini.browser.util.UrlNormalizer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Platform [AlertDialog] helpers using DeviceDefault alert themes so OEM frameworks
 * (e.g. Sonim / Keitai) automatically bind positive/negative buttons to their native bottom bar
 * and provide isolated window focus + standard EditText/IME behavior.
 */
object NativeDialogs {

    private fun alertTheme(night: Boolean): Int = if (night) {
        android.R.style.Theme_DeviceDefault_Dialog_Alert
    } else {
        android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
    }

    fun showConfirmExit(activity: Activity, night: Boolean, onConfirm: () -> Unit) {
        AlertDialog.Builder(activity, alertTheme(night))
            .setTitle("Exit T9Mini")
            .setMessage("Close browser and all open tabs?")
            .setPositiveButton("Yes") { _, _ -> onConfirm() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun showConfirmClearData(activity: Activity, night: Boolean, onConfirm: () -> Unit) {
        AlertDialog.Builder(activity, alertTheme(night))
            .setTitle("Clear Browsing Data")
            .setMessage("Clear cache, cookies, web storage, and history?")
            .setPositiveButton("Clear") { _, _ -> onConfirm() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Native two-field Speed Dial editor (Title + URL). When editing an existing slot, adds the
     * standard Android AlertDialog Neutral "Clear" button (automatically bound to the center
     * softkey on 3-softkey OEM bars like Sonim and to the standard button row on other devices).
     */
    fun showEditSpeedDial(
        activity: Activity,
        night: Boolean,
        slot: Int,
        existing: SpeedDialItem?,
        onSave: (title: String, url: String) -> Unit,
        onClear: () -> Unit
    ) {
        val builder = AlertDialog.Builder(activity, alertTheme(night))
        // Use the dialog's own themed context (NOT activity) so TextView/EditText inherit
        // the exact native light/dark dialog text, hint, and underline colors with zero hardcoding.
        val dialogCtx = builder.context
        val density = dialogCtx.resources.displayMetrics.density
        val padH = UiMetrics.dpToPx(12, density)
        val padV = UiMetrics.dpToPx(6, density)

        val container = LinearLayout(dialogCtx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
        }

        val urlLabel = TextView(dialogCtx).apply {
            text = if (existing != null) "URL" else "URL (empty to clear)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        }
        val urlInput = EditText(dialogCtx).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
            hint = "https://example.com"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setText(existing?.url.orEmpty())
            setSelection(text?.length ?: 0)
        }

        val titleLabel = TextView(dialogCtx).apply {
            text = "Title (optional)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, UiMetrics.dpToPx(6, density), 0, 0)
        }
        val titleInput = EditText(dialogCtx).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            hint = "Auto from domain"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setText(existing?.title.orEmpty())
            setSelection(text?.length ?: 0)
        }

        container.addView(urlLabel)
        container.addView(urlInput)
        container.addView(titleLabel)
        container.addView(titleInput)

        builder
            .setTitle("Speed Dial #$slot")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val rawUrl = urlInput.text?.toString()?.trim().orEmpty()
                if (rawUrl.isBlank()) {
                    onClear()
                } else {
                    val rawTitle = titleInput.text?.toString()?.trim().orEmpty()
                    val resolvedTitle = rawTitle.ifBlank { UrlNormalizer.displayHost(rawUrl) }
                    onSave(resolvedTitle, rawUrl)
                }
            }
            .setNegativeButton("Cancel", null)

        if (existing != null) {
            builder.setNeutralButton("Clear") { _, _ -> onClear() }
        }

        builder.show()
    }

    fun showJsAlert(
        activity: Activity,
        night: Boolean,
        title: String,
        message: String,
        result: JsResult
    ) {
        val settled = AtomicBoolean(false)
        val confirmOnce = {
            if (settled.compareAndSet(false, true)) result.confirm()
        }
        AlertDialog.Builder(activity, alertTheme(night))
            .setTitle(title.ifBlank { "Page says" })
            .setMessage(message)
            .setPositiveButton("OK") { _, _ -> confirmOnce() }
            .setOnCancelListener { confirmOnce() }
            .setOnDismissListener { confirmOnce() }
            .show()
    }

    fun showJsConfirm(
        activity: Activity,
        night: Boolean,
        title: String,
        message: String,
        result: JsResult,
        positiveLabel: String = "OK",
        negativeLabel: String = "Cancel"
    ) {
        val settled = AtomicBoolean(false)
        val settle: (Boolean) -> Unit = { accepted ->
            if (settled.compareAndSet(false, true)) {
                if (accepted) result.confirm() else result.cancel()
            }
        }
        AlertDialog.Builder(activity, alertTheme(night))
            .setTitle(title.ifBlank { "Confirm" })
            .setMessage(message)
            .setPositiveButton(positiveLabel) { _, _ -> settle(true) }
            .setNegativeButton(negativeLabel) { _, _ -> settle(false) }
            .setOnCancelListener { settle(false) }
            .setOnDismissListener { settle(false) }
            .show()
    }

    fun showJsPrompt(
        activity: Activity,
        night: Boolean,
        title: String,
        message: String,
        defaultValue: String?,
        result: JsPromptResult
    ) {
        val settled = AtomicBoolean(false)
        val builder = AlertDialog.Builder(activity, alertTheme(night))
        val dialogCtx = builder.context
        val density = dialogCtx.resources.displayMetrics.density
        val padH = UiMetrics.dpToPx(12, density)
        val padV = UiMetrics.dpToPx(6, density)

        val container = LinearLayout(dialogCtx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
        }
        val input = EditText(dialogCtx).apply {
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setText(defaultValue.orEmpty())
            setSelection(text?.length ?: 0)
        }
        container.addView(input)

        val settleCancel = {
            if (settled.compareAndSet(false, true)) result.cancel()
        }

        builder
            .setTitle(title.ifBlank { "Prompt" })
            .setMessage(message)
            .setView(container)
            .setPositiveButton("OK") { _, _ ->
                if (settled.compareAndSet(false, true)) {
                    result.confirm(input.text?.toString().orEmpty())
                }
            }
            .setNegativeButton("Cancel") { _, _ -> settleCancel() }
            .setOnCancelListener { settleCancel() }
            .setOnDismissListener { settleCancel() }
            .show()
    }

    fun showHttpAuth(
        activity: Activity,
        night: Boolean,
        host: String,
        realm: String,
        handler: HttpAuthHandler
    ) {
        val settled = AtomicBoolean(false)
        val builder = AlertDialog.Builder(activity, alertTheme(night))
        val dialogCtx = builder.context
        val density = dialogCtx.resources.displayMetrics.density
        val padH = UiMetrics.dpToPx(12, density)
        val padV = UiMetrics.dpToPx(6, density)

        val container = LinearLayout(dialogCtx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
        }
        val userInput = EditText(dialogCtx).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            isSingleLine = true
            hint = "Username"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        val passInput = EditText(dialogCtx).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            hint = "Password"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        container.addView(userInput)
        container.addView(passInput)

        val settleCancel = {
            if (settled.compareAndSet(false, true)) handler.cancel()
        }

        val subtitle = if (realm.isNotBlank()) "$host ($realm)" else host
        builder
            .setTitle("Sign in required")
            .setMessage(subtitle)
            .setView(container)
            .setPositiveButton("Sign in") { _, _ ->
                if (settled.compareAndSet(false, true)) {
                    handler.proceed(
                        userInput.text?.toString().orEmpty(),
                        passInput.text?.toString().orEmpty()
                    )
                }
            }
            .setNegativeButton("Cancel") { _, _ -> settleCancel() }
            .setOnCancelListener { settleCancel() }
            .setOnDismissListener { settleCancel() }
            .show()
    }

    fun showSslError(
        activity: Activity,
        night: Boolean,
        host: String,
        reason: String,
        handler: SslErrorHandler
    ) {
        val settled = AtomicBoolean(false)
        val settle: (Boolean) -> Unit = { proceed ->
            if (settled.compareAndSet(false, true)) {
                if (proceed) handler.proceed() else handler.cancel()
            }
        }
        AlertDialog.Builder(activity, alertTheme(night))
            .setTitle("Security Warning")
            .setMessage("Certificate problem on $host:\n$reason\n\nGo back unless you trust this site.")
            .setNegativeButton("Go Back") { _, _ -> settle(false) }
            .setPositiveButton("Proceed") { _, _ -> settle(true) }
            .setOnCancelListener { settle(false) }
            .setOnDismissListener { settle(false) }
            .show()
    }

    fun showWebPermissionPrompt(
        activity: Activity,
        night: Boolean,
        host: String,
        permissionSummary: String,
        onAllow: () -> Unit,
        onDeny: () -> Unit
    ) {
        val settled = AtomicBoolean(false)
        val settle: (Boolean) -> Unit = { allowed ->
            if (settled.compareAndSet(false, true)) {
                if (allowed) onAllow() else onDeny()
            }
        }
        AlertDialog.Builder(activity, alertTheme(night))
            .setTitle("Permission Request")
            .setMessage("$host wants to use:\n$permissionSummary")
            .setPositiveButton("Allow") { _, _ -> settle(true) }
            .setNegativeButton("Deny") { _, _ -> settle(false) }
            .setOnCancelListener { settle(false) }
            .setOnDismissListener { settle(false) }
            .show()
    }
}
