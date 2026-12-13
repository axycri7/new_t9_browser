package com.t9mini.browser.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.util.TypedValue
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.t9mini.browser.data.SpeedDialItem
import com.t9mini.browser.util.UrlNormalizer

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
     * Native two-field Speed Dial editor (Title + URL). Leaving URL blank and tapping Save
     * clears the slot on all phones; on 3-softkey hardware (e.g. Sonim), a Neutral "Clear"
     * button is also exposed on the dedicated center softkey for one-press clearing.
     */
    fun showEditSpeedDial(
        activity: Activity,
        night: Boolean,
        slot: Int,
        existing: SpeedDialItem?,
        hasDedicatedCenterSoftkey: Boolean = false,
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
            text = if (hasDedicatedCenterSoftkey) "URL" else "URL (empty to clear)"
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

        if (hasDedicatedCenterSoftkey && existing != null) {
            builder.setNeutralButton("Clear") { _, _ -> onClear() }
        }

        builder.show()
    }
}
