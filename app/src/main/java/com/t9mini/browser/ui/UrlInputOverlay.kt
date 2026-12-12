package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import com.t9mini.browser.data.FaviconManager
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Compact URL/Search input overlay triggered by '#1' or menu 'Enter Address'.
 * Traps D-pad focus strictly inside [editText] so background views (WebView / SpeedDial)
 * can never steal focus away from the input field or dismiss the T9 IME.
 */
class UrlInputOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val header = TextView(context)
    val editText = EditText(context)
    private val suggestionsBox = LinearLayout(context)

    private var suggestions: List<Pair<String, String>> = emptyList()
    private var selectedSuggestion: Int = -1
    private var nightMode: Boolean = false
    private var openedAtUptimeMs: Long = 0L

    var faviconManager: FaviconManager? = null
    var onQuerySuggestions: ((String) -> List<Pair<String, String>>)? = null
    var onSubmitUrl: ((String) -> Unit)? = null
    var onDismiss: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        visibility = View.GONE
        isClickable = true
        isFocusable = false
        setPadding(dp(3), dp(2), dp(3), dp(2))

        header.text = "GO TO ADDRESS / SEARCH"
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        header.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        header.includeFontPadding = false
        header.setPadding(dp(2), 0, dp(2), dp(2))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        editText.id = View.generateViewId()
        editText.nextFocusUpId = editText.id
        editText.nextFocusDownId = editText.id
        editText.nextFocusLeftId = editText.id
        editText.nextFocusRightId = editText.id
        editText.isEnabled = false
        editText.isFocusable = false
        editText.isFocusableInTouchMode = false
        editText.hint = context.getString(R.string.url_hint)
        editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        editText.isSingleLine = true
        editText.imeOptions = EditorInfo.IME_ACTION_GO
        editText.setPadding(dp(4), dp(3), dp(4), dp(3))
        editText.setOnEditorActionListener { _, _, _ ->
            if (isShowing()) submitCurrent()
            true
        }
        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                selectedSuggestion = -1
                refreshSuggestions(s?.toString().orEmpty())
            }
        })
        addView(editText, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        suggestionsBox.orientation = VERTICAL
        val sugLp = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        sugLp.topMargin = dp(4)
        addView(suggestionsBox, sugLp)
    }

    fun show(initialUrl: String, night: Boolean, customHeader: String = "GO TO ADDRESS / SEARCH") {
        nightMode = night
        header.text = customHeader
        selectedSuggestion = -1
        openedAtUptimeMs = SystemClock.uptimeMillis()

        val bg = ContextCompat.getColor(context, if (night) R.color.content_bg_night else R.color.content_bg_light)
        val fg = ContextCompat.getColor(context, if (night) R.color.tile_text_night else R.color.tile_text_light)
        val inputBg = ContextCompat.getColor(context, if (night) R.color.url_box_bg_night else R.color.url_box_bg_light)
        val inputFg = ContextCompat.getColor(context, if (night) R.color.url_box_text_night else R.color.url_box_text_light)

        setBackgroundColor(bg)
        header.setTextColor(fg)
        editText.setBackgroundColor(inputBg)
        editText.setTextColor(inputFg)
        editText.setHintTextColor(Color.GRAY)

        val clean = if (initialUrl.startsWith("t9mini://")) "" else initialUrl
        editText.isEnabled = true
        editText.isFocusable = true
        editText.isFocusableInTouchMode = true
        editText.setText(clean)
        if (clean.isNotEmpty()) {
            editText.selectAll()
        } else {
            editText.setSelection(0)
        }

        visibility = View.VISIBLE
        bringToFront()
        refreshSuggestions(clean)
        focusAndShowIme()
        // Re-assert focus & IME after layout pass so GONE->VISIBLE transition never drops focus
        editText.post {
            if (isShowing()) focusAndShowIme()
        }
    }

    fun focusAndShowIme() {
        editText.requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hide() {
        if (visibility == View.VISIBLE) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(editText.windowToken, 0)
            editText.clearFocus()
            editText.isEnabled = false
            editText.isFocusable = false
            editText.isFocusableInTouchMode = false
            visibility = View.GONE
            onDismiss?.invoke()
        }
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

    fun isWithinOpenGracePeriod(): Boolean =
        (SystemClock.uptimeMillis() - openedAtUptimeMs) < 180L

    fun submitCurrent() {
        val target = if (selectedSuggestion in suggestions.indices) {
            suggestions[selectedSuggestion].second
        } else {
            editText.text?.toString().orEmpty()
        }
        hide()
        onSubmitUrl?.invoke(target)
    }

    fun handleKeyDown(key: LogicalKey): Boolean {
        if (!isShowing()) return false
        if (!editText.hasFocus()) {
            focusAndShowIme()
        }
        return when (key) {
            LogicalKey.DOWN -> {
                if (suggestions.isNotEmpty()) {
                    selectedSuggestion = (selectedSuggestion + 1).coerceAtMost(suggestions.lastIndex)
                    renderSuggestions()
                }
                true // Always consume to prevent FocusFinder escaping overlay
            }
            LogicalKey.UP -> {
                if (selectedSuggestion >= 0) {
                    selectedSuggestion--
                    renderSuggestions()
                }
                true // Always consume to prevent FocusFinder escaping overlay
            }
            LogicalKey.LEFT -> {
                val len = editText.text?.length ?: 0
                val sel = editText.selectionStart
                // Consume at start boundary so FocusFinder cannot leave EditText
                len == 0 || sel <= 0
            }
            LogicalKey.RIGHT -> {
                val len = editText.text?.length ?: 0
                val sel = editText.selectionEnd
                // Consume at end boundary so FocusFinder cannot leave EditText
                len == 0 || sel >= len
            }
            LogicalKey.LEFT_SOFTKEY -> {
                submitCurrent()
                true
            }
            LogicalKey.CENTER_SOFTKEY -> true
            LogicalKey.CENTER -> {
                // Only hijack Center when user highlighted a suggestion; otherwise pass through to IME
                // so T9 keyboards (e.g. Traditional T9) can confirm candidate words cleanly.
                if (selectedSuggestion in suggestions.indices) {
                    submitCurrent()
                    true
                } else {
                    false
                }
            }
            LogicalKey.RIGHT_SOFTKEY -> {
                hide()
                true
            }
            else -> false // Let T9 keys / letters / Backspace flow into EditText & IME
        }
    }

    private fun refreshSuggestions(query: String) {
        suggestions = onQuerySuggestions?.invoke(query).orEmpty()
        renderSuggestions()
    }

    private fun renderSuggestions() {
        suggestionsBox.removeAllViews()
        val selBg = ContextCompat.getColor(context, R.color.selection_bg)
        val tileBg = ContextCompat.getColor(context, if (nightMode) R.color.tile_bg_night else R.color.tile_bg_light)
        val fg = ContextCompat.getColor(context, if (nightMode) R.color.tile_text_night else R.color.tile_text_light)
        val subFg = ContextCompat.getColor(context, R.color.chrome_subtext_light)

        suggestions.forEachIndexed { idx, (title, url) ->
            val selected = idx == selectedSuggestion
            val row = LinearLayout(context)
            row.orientation = HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(4), dp(3), dp(4), dp(3))
            row.setBackgroundColor(if (selected) selBg else tileBg)
            row.setOnClickListener {
                hide()
                onSubmitUrl?.invoke(url)
            }
            row.isFocusable = false
            row.isFocusableInTouchMode = false

            val icon = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                faviconManager?.bind(
                    imageView = this,
                    url = url,
                    fallbackRes = R.drawable.ic_globe,
                    fallbackTint = if (selected) Color.WHITE else subFg,
                    cacheOnly = true
                )
            }
            row.addView(icon, LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(5) })

            val textCol = LinearLayout(context).apply { orientation = VERTICAL }

            val t = TextView(context)
            t.text = title
            UiTypography.applyCompactHeadingWeight(t, title)
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            t.includeFontPadding = false
            t.setTextColor(if (selected) Color.WHITE else fg)
            t.isSingleLine = true
            t.ellipsize = TextUtils.TruncateAt.END
            textCol.addView(t, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

            val u = TextView(context)
            u.text = url
            u.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            u.includeFontPadding = false
            u.setTextColor(if (selected) Color.parseColor("#D8E6FA") else subFg)
            u.isSingleLine = true
            u.ellipsize = TextUtils.TruncateAt.END
            u.setPadding(0, dp(1), 0, 0)
            textCol.addView(u, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

            row.addView(textCol, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(2)
            suggestionsBox.addView(row, lp)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
