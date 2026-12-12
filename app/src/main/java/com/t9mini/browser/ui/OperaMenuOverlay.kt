package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import com.t9mini.browser.input.KeyMapConfig
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Classic Opera Mini 8 bottom-left compact popup menu.
 * Supports D-pad up/down + center AND instant 1-9 numeric selection.
 */
class OperaMenuOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    data class MenuItem(
        val id: String,
        val label: String,
        val shortcutHint: String = ""
    )

    private val panel = LinearLayout(context)
    private val rowViews = ArrayList<LinearLayout>()
    private var items: List<MenuItem> = emptyList()
    private var selectedIndex: Int = 0
    private var nightMode: Boolean = false

    var onSelect: ((MenuItem) -> Unit)? = null
    var onDismiss: (() -> Unit)? = null

    init {
        visibility = View.GONE
        setBackgroundColor(Color.parseColor("#66000000"))
        setOnClickListener { hide() }
        isFocusable = false
        isFocusableInTouchMode = false

        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(2), dp(2), dp(2), dp(2))

        val lp = LayoutParams(dp(168), LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START)
        lp.leftMargin = dp(2)
        lp.bottomMargin = dp(2)
        addView(panel, lp)
    }

    fun show(menuItems: List<MenuItem>, night: Boolean) {
        items = menuItems
        selectedIndex = 0
        nightMode = night
        rebuildRows()
        visibility = View.VISIBLE
    }

    fun hide() {
        if (visibility == View.VISIBLE) {
            visibility = View.GONE
            onDismiss?.invoke()
        }
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

    fun handleKeyDown(key: LogicalKey): Boolean {
        if (!isShowing()) return false
        val digit = KeyMapConfig.digitValue(key)
        if (digit in 1..items.size) {
            val chosen = items[digit - 1]
            hide()
            onSelect?.invoke(chosen)
            return true
        }
        return when (key) {
            LogicalKey.UP -> {
                if (items.isNotEmpty()) {
                    selectedIndex = (selectedIndex - 1 + items.size) % items.size
                    updateRowStyles()
                }
                true
            }
            LogicalKey.DOWN -> {
                if (items.isNotEmpty()) {
                    selectedIndex = (selectedIndex + 1) % items.size
                    updateRowStyles()
                }
                true
            }
            LogicalKey.CENTER, LogicalKey.LEFT_SOFTKEY -> {
                items.getOrNull(selectedIndex)?.let { chosen ->
                    hide()
                    onSelect?.invoke(chosen)
                }
                true
            }
            LogicalKey.RIGHT_SOFTKEY -> {
                hide()
                true
            }
            else -> true
        }
    }

    private fun rebuildRows() {
        panel.removeAllViews()
        rowViews.clear()

        val bg = ContextCompat.getColor(context, if (nightMode) R.color.chrome_bg_night else R.color.chrome_bg_light)
        val border = ContextCompat.getColor(context, R.color.focus_highlight)
        panel.background = GradientDrawable().apply {
            setColor(bg)
            setStroke(dp(1), border)
        }

        val rowHeight = dp(22)
        items.forEachIndexed { idx, item ->
            val row = LinearLayout(context)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(4), 0, dp(4), 0)
            row.setOnClickListener {
                hide()
                onSelect?.invoke(item)
            }
            row.isFocusable = false
            row.isFocusableInTouchMode = false

            val num = TextView(context)
            num.text = if (idx < 9) "${idx + 1}." else "•"
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            num.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            num.setPadding(0, 0, dp(4), 0)

            val label = TextView(context)
            label.text = item.label
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            label.isSingleLine = true

            val hint = TextView(context)
            hint.text = item.shortcutHint
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            hint.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)

            row.addView(num, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(hint, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))

            panel.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rowHeight))
            rowViews.add(row)
        }
        updateRowStyles()
    }

    private fun updateRowStyles() {
        val selBg = ContextCompat.getColor(context, R.color.selection_bg)
        val normalFg = ContextCompat.getColor(context, if (nightMode) R.color.chrome_text_night else R.color.chrome_text_light)
        val subFg = ContextCompat.getColor(context, R.color.chrome_subtext_light)
        val accent = ContextCompat.getColor(context, R.color.focus_highlight)

        rowViews.forEachIndexed { idx, row ->
            val selected = idx == selectedIndex
            row.setBackgroundColor(if (selected) selBg else Color.TRANSPARENT)
            (row.getChildAt(0) as TextView).setTextColor(if (selected) accent else subFg)
            (row.getChildAt(1) as TextView).setTextColor(if (selected) Color.WHITE else normalFg)
            (row.getChildAt(2) as TextView).setTextColor(if (selected) Color.parseColor("#DCE7F8") else subFg)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
