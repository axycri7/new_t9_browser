package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R

/**
 * 24dp Find-in-Page bar triggered by '#3'.
 */
class FindInPageBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    val input = EditText(context)
    private val countView = TextView(context)
    private val prevBtn = TextView(context)
    private val nextBtn = TextView(context)

    var onQueryChanged: ((String) -> Unit)? = null
    var onFindNext: ((Boolean) -> Unit)? = null
    var onClose: (() -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        val barHeight = resources.getDimensionPixelSize(R.dimen.find_bar_height)
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, barHeight)
        setPadding(dp(4), dp(1), dp(4), dp(1))

        input.id = View.generateViewId()
        input.nextFocusUpId = input.id
        input.nextFocusDownId = input.id
        input.nextFocusLeftId = input.id
        input.nextFocusRightId = input.id
        input.isEnabled = false
        input.isFocusable = false
        input.isFocusableInTouchMode = false
        input.hint = context.getString(R.string.find_hint)
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        input.isSingleLine = true
        input.imeOptions = EditorInfo.IME_ACTION_SEARCH
        input.setPadding(dp(4), 0, dp(4), 0)
        input.setOnEditorActionListener { _, _, _ ->
            if (isShowing()) onFindNext?.invoke(true)
            true
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                onQueryChanged?.invoke(s?.toString().orEmpty())
            }
        })

        countView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        countView.setPadding(dp(4), 0, dp(4), 0)
        countView.text = "0/0"

        prevBtn.text = "▲"
        prevBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        prevBtn.setPadding(dp(4), 0, dp(4), 0)
        prevBtn.setOnClickListener { onFindNext?.invoke(false) }
        prevBtn.isFocusable = false

        nextBtn.text = "▼"
        nextBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        nextBtn.setPadding(dp(4), 0, dp(4), 0)
        nextBtn.setOnClickListener { onFindNext?.invoke(true) }
        nextBtn.isFocusable = false

        addView(input, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(countView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(prevBtn, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(nextBtn, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        applyTheme(false)
    }

    fun applyTheme(night: Boolean) {
        val bg = ContextCompat.getColor(context, if (night) R.color.chrome_bg_night else R.color.chrome_bg_light)
        val inputBg = ContextCompat.getColor(context, if (night) R.color.url_box_bg_night else R.color.url_box_bg_light)
        val inputFg = ContextCompat.getColor(context, if (night) R.color.url_box_text_night else R.color.url_box_text_light)
        val fg = ContextCompat.getColor(context, if (night) R.color.chrome_text_night else R.color.chrome_text_light)

        setBackgroundColor(bg)
        input.setBackgroundColor(inputBg)
        input.setTextColor(inputFg)
        input.setHintTextColor(Color.GRAY)
        countView.setTextColor(fg)
        prevBtn.setTextColor(fg)
        nextBtn.setTextColor(fg)
    }

    fun open() {
        input.isEnabled = true
        input.isFocusable = true
        input.isFocusableInTouchMode = true
        visibility = View.VISIBLE
        input.setText("")
        countView.text = "0/0"
        input.requestFocus()
        input.post {
            if (isShowing()) {
                input.requestFocus()
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    fun close() {
        if (visibility == View.VISIBLE) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(input.windowToken, 0)
            input.clearFocus()
            input.isEnabled = false
            input.isFocusable = false
            input.isFocusableInTouchMode = false
            visibility = View.GONE
        }
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

    fun setMatchCount(active: Int, total: Int) {
        countView.text = if (total == 0) "0/0" else "${active + 1}/$total"
    }

    private fun dp(value: Int): Int =
        UiMetrics.dpToPx(value, resources.displayMetrics.density)
}
