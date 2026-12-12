package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import com.t9mini.browser.input.KeyMapConfig
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Unified compact full-viewport overlay list for Bookmarks, History, Tabs, Downloads, and Settings.
 * Larger 13sp primary typography with minimal vertical whitespace for sw225dp screens.
 * Left Softkey ONLY triggers secondary action when provided (never duplicates Center confirm).
 */
class ListOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    data class RowItem(
        val id: String,
        val title: String,
        val subtitle: String = "",
        val valueRight: String = ""
    )

    private val headerText = TextView(context)
    private val scrollView = ScrollView(context)
    private val listContainer = LinearLayout(context)
    private val emptyView = TextView(context)

    private val rowViews = ArrayList<LinearLayout>()
    private var items: List<RowItem> = emptyList()
    private var selectedIndex: Int = 0
    private var nightMode: Boolean = false

    private var onSelectCallback: ((RowItem, Int) -> Unit)? = null
    private var onSecondaryCallback: ((RowItem?, Int) -> Unit)? = null
    var onSelectionChanged: (() -> Unit)? = null
    var onDismiss: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        visibility = View.GONE

        headerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        headerText.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        headerText.includeFontPadding = false
        headerText.setPadding(dp(4), dp(2), dp(4), dp(2))
        headerText.isSingleLine = true
        addView(headerText, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        listContainer.orientation = VERTICAL
        scrollView.addView(listContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(scrollView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        emptyView.gravity = Gravity.CENTER
        emptyView.setPadding(dp(8), dp(14), dp(8), dp(14))
        emptyView.text = "(Empty)"
        emptyView.visibility = View.GONE
        addView(emptyView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun show(
        title: String,
        rows: List<RowItem>,
        night: Boolean,
        initialSelection: Int = 0,
        onSelect: (RowItem, Int) -> Unit,
        onSecondary: ((RowItem?, Int) -> Unit)? = null
    ) {
        headerText.text = title
        UiTypography.applyCompactHeadingWeight(headerText, title)
        items = rows
        nightMode = night
        selectedIndex = if (rows.isEmpty()) 0 else initialSelection.coerceIn(0, rows.lastIndex)
        onSelectCallback = onSelect
        onSecondaryCallback = onSecondary

        rebuild()
        visibility = View.VISIBLE
        bringToFront()
    }

    fun updateRows(rows: List<RowItem>, keepSelection: Boolean = true) {
        items = rows
        selectedIndex = if (rows.isEmpty()) 0 else if (keepSelection) selectedIndex.coerceIn(0, rows.lastIndex) else 0
        rebuild()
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
        if (digit in 1..9 && digit <= items.size) {
            selectedIndex = digit - 1
            updateSelectionVisuals()
            onSelectionChanged?.invoke()
            onSelectCallback?.invoke(items[selectedIndex], selectedIndex)
            return true
        }
        return when (key) {
            LogicalKey.UP -> {
                if (items.isNotEmpty()) {
                    selectedIndex = (selectedIndex - 1 + items.size) % items.size
                    updateSelectionVisuals()
                    onSelectionChanged?.invoke()
                }
                true
            }
            LogicalKey.DOWN -> {
                if (items.isNotEmpty()) {
                    selectedIndex = (selectedIndex + 1) % items.size
                    updateSelectionVisuals()
                    onSelectionChanged?.invoke()
                }
                true
            }
            LogicalKey.CENTER -> {
                items.getOrNull(selectedIndex)?.let { onSelectCallback?.invoke(it, selectedIndex) }
                true
            }
            LogicalKey.LEFT_SOFTKEY -> {
                // Only invoke secondary action when explicitly bound; prevents accidental confirms
                onSecondaryCallback?.invoke(items.getOrNull(selectedIndex), selectedIndex)
                true
            }
            LogicalKey.RIGHT_SOFTKEY -> {
                hide()
                true
            }
            else -> true
        }
    }

    private fun rebuild() {
        val bg = ContextCompat.getColor(context, if (nightMode) R.color.content_bg_night else R.color.content_bg_light)
        val headerBg = ContextCompat.getColor(context, if (nightMode) R.color.chrome_bg_night else R.color.chrome_bg_light)
        val headerFg = ContextCompat.getColor(context, if (nightMode) R.color.chrome_text_night else R.color.chrome_text_light)

        setBackgroundColor(bg)
        headerText.setBackgroundColor(headerBg)
        headerText.setTextColor(headerFg)

        listContainer.removeAllViews()
        rowViews.clear()

        if (items.isEmpty()) {
            scrollView.visibility = View.GONE
            emptyView.visibility = View.VISIBLE
            emptyView.setTextColor(ContextCompat.getColor(context, R.color.chrome_subtext_light))
            return
        }

        scrollView.visibility = View.VISIBLE
        emptyView.visibility = View.GONE

        items.forEachIndexed { idx, item ->
            val row = LinearLayout(context)
            row.orientation = VERTICAL
            val padV = if (item.subtitle.isEmpty()) dp(4) else dp(2)
            row.setPadding(dp(4), padV, dp(4), padV)
            row.setOnClickListener {
                selectedIndex = idx
                updateSelectionVisuals()
                onSelectionChanged?.invoke()
                onSelectCallback?.invoke(item, idx)
            }
            row.isFocusable = false
            row.isFocusableInTouchMode = false

            val topLine = LinearLayout(context)
            topLine.orientation = HORIZONTAL
            topLine.gravity = Gravity.CENTER_VERTICAL

            val num = TextView(context)
            num.text = if (idx < 9) "${idx + 1}." else "•"
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            num.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            num.includeFontPadding = false
            num.setPadding(0, 0, dp(3), 0)

            val title = TextView(context)
            title.text = item.title
            UiTypography.applyCompactHeadingWeight(title, item.title)
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            title.includeFontPadding = false
            title.isSingleLine = true
            title.ellipsize = TextUtils.TruncateAt.END

            val valueRight = TextView(context)
            valueRight.text = item.valueRight
            valueRight.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            valueRight.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            valueRight.includeFontPadding = false
            valueRight.setPadding(dp(4), 0, 0, 0)

            topLine.addView(num, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            topLine.addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            if (item.valueRight.isNotEmpty()) {
                topLine.addView(valueRight, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            }
            row.addView(topLine, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

            if (item.subtitle.isNotEmpty()) {
                val sub = TextView(context)
                sub.text = item.subtitle
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                sub.includeFontPadding = false
                sub.isSingleLine = true
                sub.ellipsize = TextUtils.TruncateAt.END
                sub.setPadding(dp(14), dp(1), 0, 0)
                row.addView(sub, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }

            listContainer.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            rowViews.add(row)
        }

        updateSelectionVisuals()
    }

    private fun updateSelectionVisuals() {
        val selBg = ContextCompat.getColor(context, R.color.selection_bg)
        val tileBg = ContextCompat.getColor(context, if (nightMode) R.color.tile_bg_night else R.color.tile_bg_light)
        val altBg = ContextCompat.getColor(context, if (nightMode) R.color.content_bg_night else R.color.content_bg_light)
        val fg = ContextCompat.getColor(context, if (nightMode) R.color.tile_text_night else R.color.tile_text_light)
        val subFg = ContextCompat.getColor(context, R.color.chrome_subtext_light)
        val accent = ContextCompat.getColor(context, R.color.focus_highlight)

        rowViews.forEachIndexed { idx, row ->
            val selected = idx == selectedIndex
            row.setBackgroundColor(if (selected) selBg else if (idx % 2 == 0) tileBg else altBg)
            val topLine = row.getChildAt(0) as LinearLayout
            (topLine.getChildAt(0) as TextView).setTextColor(if (selected) accent else subFg)
            (topLine.getChildAt(1) as TextView).setTextColor(if (selected) Color.WHITE else fg)
            if (topLine.childCount > 2) {
                (topLine.getChildAt(2) as TextView).setTextColor(if (selected) Color.parseColor("#FFE0A3") else accent)
            }
            if (row.childCount > 1) {
                (row.getChildAt(1) as TextView).setTextColor(if (selected) Color.parseColor("#D8E6FA") else subFg)
            }
        }

        rowViews.getOrNull(selectedIndex)?.let { target ->
            scrollView.post {
                val top = target.top
                val bottom = target.bottom
                val svTop = scrollView.scrollY
                val svBottom = svTop + scrollView.height
                if (top < svTop) scrollView.smoothScrollTo(0, top)
                else if (bottom > svBottom) scrollView.smoothScrollTo(0, bottom - scrollView.height)
            }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
