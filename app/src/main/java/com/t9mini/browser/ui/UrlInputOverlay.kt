package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Compact URL/Search input overlay triggered by '#1' or clicking the top bar.
 * Shows live suggestions from Bookmarks + History selectable via D-pad down/up.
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

    var onQuerySuggestions: ((String) -> List<Pair<String, String>>)? = null
    var onSubmitUrl: ((String) -> Unit)? = null
    var onDismiss: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        visibility = View.GONE
        setPadding(dp(4), dp(4), dp(4), dp(4))

        header.text = "GO TO ADDRESS / SEARCH"
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        header.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        header.setPadding(dp(2), 0, dp(2), dp(3))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        editText.hint = context.getString(R.string.url_hint)
        editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        editText.isSingleLine = true
        editText.imeOptions = EditorInfo.IME_ACTION_GO
        editText.setPadding(dp(4), dp(4), dp(4), dp(4))
        editText.setOnEditorActionListener { _, _, _ ->
            submitCurrent()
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
        editText.setText(clean)
        editText.setSelection(clean.length)

        visibility = View.VISIBLE
        editText.requestFocus()
        refreshSuggestions(clean)

        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hide() {
        if (visibility == View.VISIBLE) {
            visibility = View.GONE
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(editText.windowToken, 0)
            editText.clearFocus()
            onDismiss?.invoke()
        }
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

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
        return when (key) {
            LogicalKey.DOWN -> {
                if (suggestions.isNotEmpty()) {
                    selectedSuggestion = (selectedSuggestion + 1).coerceAtMost(suggestions.lastIndex)
                    renderSuggestions()
                    true
                } else false
            }
            LogicalKey.UP -> {
                if (selectedSuggestion >= 0) {
                    selectedSuggestion--
                    renderSuggestions()
                    true
                } else false
            }
            LogicalKey.CENTER, LogicalKey.LEFT_SOFTKEY -> {
                submitCurrent()
                true
            }
            LogicalKey.RIGHT_SOFTKEY -> {
                hide()
                true
            }
            else -> false // Let T9 keys / letters flow directly into EditText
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
            row.orientation = VERTICAL
            row.setPadding(dp(4), dp(2), dp(4), dp(2))
            row.setBackgroundColor(if (selected) selBg else tileBg)
            row.setOnClickListener {
                hide()
                onSubmitUrl?.invoke(url)
            }

            val t = TextView(context)
            t.text = title
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            t.setTextColor(if (selected) Color.WHITE else fg)
            t.isSingleLine = true
            t.ellipsize = TextUtils.TruncateAt.END

            val u = TextView(context)
            u.text = url
            u.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
            u.setTextColor(if (selected) Color.parseColor("#D8E6FA") else subFg)
            u.isSingleLine = true
            u.ellipsize = TextUtils.TruncateAt.END

            row.addView(t)
            row.addView(u)
            val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(2)
            suggestionsBox.addView(row, lp)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
