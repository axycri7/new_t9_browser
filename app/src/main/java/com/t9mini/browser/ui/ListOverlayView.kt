package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import com.t9mini.browser.data.FaviconManager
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
        val valueRight: String = "",
        val faviconUrl: String = "",
        @DrawableRes val fallbackIconRes: Int = 0
    )

    private val headerText = TextView(context)
    private val headerDivider = View(context)
    private val tabStrip = LinearLayout(context)
    private val scrollView = ScrollView(context)
    private val listContainer = LinearLayout(context)
    private val emptyView = TextView(context)

    private var tabTitles: List<String> = emptyList()
    private var activeTabIndex: Int = 0
    private var onTabChangedCallback: ((Int) -> Unit)? = null

    private data class RowBinding(
        val root: LinearLayout,
        val num: TextView,
        val icon: ImageView?,
        val title: TextView,
        val valueRight: TextView?,
        val subtitle: TextView?,
        val item: RowItem
    )

    private val rowBindings = ArrayList<RowBinding>()
    private var items: List<RowItem> = emptyList()
    private var selectedIndex: Int = 0
    private var nightMode: Boolean = false

    var faviconManager: FaviconManager? = null
    private var onSelectCallback: ((RowItem, Int) -> Unit)? = null
    private var onSecondaryCallback: ((RowItem?, Int) -> Unit)? = null
    private var onCenterShortcutCallback: (() -> Unit)? = null
    private var onRequestDismissCallback: (() -> Unit)? = null
    var onSelectionChanged: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        visibility = View.GONE

        headerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        headerText.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        headerText.includeFontPadding = false
        headerText.setPadding(dp(4), dp(3), dp(4), dp(3))
        headerText.isSingleLine = true
        addView(headerText, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        addView(headerDivider, LayoutParams(LayoutParams.MATCH_PARENT, dp(1)))

        tabStrip.orientation = HORIZONTAL
        tabStrip.visibility = View.GONE
        addView(tabStrip, LayoutParams(LayoutParams.MATCH_PARENT, dp(26)))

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
        onSecondary: ((RowItem?, Int) -> Unit)? = null,
        onCenterShortcut: (() -> Unit)? = null,
        onRequestDismiss: (() -> Unit)? = null,
        tabs: List<String> = emptyList(),
        activeTab: Int = 0,
        onTabChanged: ((Int) -> Unit)? = null
    ) {
        headerText.text = title
        UiTypography.applyCompactHeadingWeight(headerText, title)
        tabTitles = tabs
        activeTabIndex = if (tabs.isEmpty()) 0 else activeTab.coerceIn(0, tabs.lastIndex)
        onTabChangedCallback = onTabChanged
        items = rows
        nightMode = night
        selectedIndex = if (rows.isEmpty()) 0 else initialSelection.coerceIn(0, rows.lastIndex)
        onSelectCallback = onSelect
        onSecondaryCallback = onSecondary
        onCenterShortcutCallback = onCenterShortcut
        onRequestDismissCallback = onRequestDismiss

        rebuild()
        visibility = View.VISIBLE
        bringToFront()
    }

    fun getSelectedIndex(): Int = selectedIndex

    fun updateTabContent(
        activeTab: Int,
        rows: List<RowItem>,
        onSelect: (RowItem, Int) -> Unit,
        onSecondary: ((RowItem?, Int) -> Unit)? = null
    ) {
        activeTabIndex = if (tabTitles.isEmpty()) 0 else activeTab.coerceIn(0, tabTitles.lastIndex)
        onSelectCallback = onSelect
        onSecondaryCallback = onSecondary
        items = rows
        selectedIndex = 0
        rebuild()
        scrollView.scrollTo(0, 0)
    }

    fun updateRows(rows: List<RowItem>, keepSelection: Boolean = true) {
        items = rows
        selectedIndex = if (rows.isEmpty()) 0 else if (keepSelection) selectedIndex.coerceIn(0, rows.lastIndex) else 0
        rebuild()
    }

    fun hide() {
        if (visibility == View.VISIBLE) {
            visibility = View.GONE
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
            LogicalKey.LEFT -> {
                if (tabTitles.size > 1) {
                    val next = (activeTabIndex - 1 + tabTitles.size) % tabTitles.size
                    onSelectionChanged?.invoke()
                    onTabChangedCallback?.invoke(next)
                }
                true
            }
            LogicalKey.RIGHT -> {
                if (tabTitles.size > 1) {
                    val next = (activeTabIndex + 1) % tabTitles.size
                    onSelectionChanged?.invoke()
                    onTabChangedCallback?.invoke(next)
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
            LogicalKey.CENTER_SOFTKEY -> {
                // Optional shortcut key on 3-softkey hardware (never blocks D-pad CENTER selection)
                onCenterShortcutCallback?.invoke()
                true
            }
            LogicalKey.RIGHT_SOFTKEY -> {
                onRequestDismissCallback?.invoke()
                true
            }
            else -> true
        }
    }

    private fun rebuild() {
        val bg = ContextCompat.getColor(context, if (nightMode) R.color.content_bg_night else R.color.content_bg_light)
        val headerBg = ContextCompat.getColor(context, if (nightMode) R.color.chrome_bg_night else R.color.chrome_bg_light)
        val headerFg = ContextCompat.getColor(context, if (nightMode) R.color.chrome_text_night else R.color.chrome_text_light)
        val dividerColor = ContextCompat.getColor(context, if (nightMode) R.color.chrome_border_night else R.color.chrome_border_light)

        setBackgroundColor(bg)
        headerText.setBackgroundColor(headerBg)
        headerText.setTextColor(headerFg)
        headerDivider.setBackgroundColor(dividerColor)

        if (tabTitles.isNotEmpty()) {
            headerText.visibility = View.GONE
            tabStrip.visibility = View.VISIBLE
            rebuildTabStrip(headerBg, headerFg)
        } else {
            tabStrip.visibility = View.GONE
            headerText.visibility = View.VISIBLE
        }

        listContainer.removeAllViews()
        rowBindings.clear()

        val subFg = ContextCompat.getColor(
            context,
            if (nightMode) R.color.content_subtext_night else R.color.content_subtext_light
        )

        if (items.isEmpty()) {
            scrollView.visibility = View.GONE
            emptyView.visibility = View.VISIBLE
            emptyView.setTextColor(subFg)
            return
        }

        scrollView.visibility = View.VISIBLE
        emptyView.visibility = View.GONE

        val iconSlotSize = dp(24)

        items.forEachIndexed { idx, item ->
            val hasSubtitle = item.subtitle.isNotEmpty()
            val row = LinearLayout(context)
            row.orientation = HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val padV = if (hasSubtitle) dp(3) else dp(4)
            row.setPadding(dp(4), padV, dp(4), padV)
            row.setOnClickListener {
                selectedIndex = idx
                updateSelectionVisuals()
                onSelectionChanged?.invoke()
                onSelectCallback?.invoke(item, idx)
            }
            row.isFocusable = false
            row.isFocusableInTouchMode = false

            val num = TextView(context)
            num.text = if (idx < 9) "${idx + 1}." else "•"
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            num.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            num.includeFontPadding = false
            num.minWidth = dp(15)
            num.setPadding(0, 0, dp(3), 0)
            row.addView(num, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

            val hasIconSlot = item.faviconUrl.isNotEmpty() || item.fallbackIconRes != 0
            val iconView: ImageView? = if (hasIconSlot) {
                ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    // Two-line rows (Tabs/Bookmarks/History/Downloads) use the full 24dp height;
                    // single-line action rows (e.g. New Tab) inset to 18dp inside the same 24dp column
                    // so titles align vertically down the list.
                    if (!hasSubtitle) {
                        val inset = dp(3)
                        setPadding(inset, inset, inset, inset)
                    }
                    val fallback = if (item.fallbackIconRes != 0) item.fallbackIconRes else R.drawable.ic_globe
                    if (item.faviconUrl.isNotEmpty() && faviconManager != null) {
                        faviconManager?.bind(this, item.faviconUrl, fallback, subFg)
                    } else {
                        setImageResource(fallback)
                        setColorFilter(subFg, PorterDuff.Mode.SRC_IN)
                    }
                    row.addView(this, LayoutParams(iconSlotSize, iconSlotSize).apply {
                        rightMargin = dp(5)
                    })
                }
            } else {
                null
            }

            val textCol = LinearLayout(context)
            textCol.orientation = VERTICAL

            val topLine = LinearLayout(context)
            topLine.orientation = HORIZONTAL
            topLine.gravity = Gravity.CENTER_VERTICAL

            val title = TextView(context)
            title.text = item.title
            UiTypography.applyCompactHeadingWeight(title, item.title)
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            title.includeFontPadding = false
            title.isSingleLine = true
            title.ellipsize = TextUtils.TruncateAt.END
            topLine.addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

            val valueRight: TextView? = if (item.valueRight.isNotEmpty()) {
                TextView(context).apply {
                    text = item.valueRight
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                    includeFontPadding = false
                    setPadding(dp(4), 0, 0, 0)
                    topLine.addView(this, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                }
            } else {
                null
            }

            textCol.addView(topLine, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

            val sub: TextView? = if (hasSubtitle) {
                TextView(context).apply {
                    text = item.subtitle
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    includeFontPadding = false
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(1), 0, 0)
                    textCol.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                }
            } else {
                null
            }

            row.addView(textCol, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            listContainer.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            rowBindings.add(RowBinding(row, num, iconView, title, valueRight, sub, item))
        }

        updateSelectionVisuals()
    }

    private fun updateSelectionVisuals() {
        val selBg = ContextCompat.getColor(context, R.color.selection_bg)
        val tileBg = ContextCompat.getColor(context, if (nightMode) R.color.tile_bg_night else R.color.tile_bg_light)
        val altBg = ContextCompat.getColor(context, if (nightMode) R.color.content_bg_night else R.color.content_bg_light)
        val fg = ContextCompat.getColor(context, if (nightMode) R.color.tile_text_night else R.color.tile_text_light)
        val subFg = ContextCompat.getColor(
            context,
            if (nightMode) R.color.content_subtext_night else R.color.content_subtext_light
        )
        val accent = ContextCompat.getColor(context, R.color.focus_highlight)

        rowBindings.forEachIndexed { idx, b ->
            val selected = idx == selectedIndex
            b.root.setBackgroundColor(if (selected) selBg else if (idx % 2 == 0) tileBg else altBg)
            b.num.setTextColor(if (selected) accent else subFg)
            b.title.setTextColor(if (selected) Color.WHITE else fg)
            b.valueRight?.setTextColor(if (selected) Color.parseColor("#FFE0A3") else accent)
            b.subtitle?.setTextColor(if (selected) Color.parseColor("#D8E6FA") else subFg)
            val iconView = b.icon
            if (iconView != null) {
                iconView.background = null
                if (iconView.drawable !is BitmapDrawable) {
                    iconView.setColorFilter(if (selected) Color.WHITE else subFg, PorterDuff.Mode.SRC_IN)
                } else {
                    iconView.clearColorFilter()
                }
            }
        }

        rowBindings.getOrNull(selectedIndex)?.root?.let { target ->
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

    private fun rebuildTabStrip(headerBg: Int, headerFg: Int) {
        tabStrip.setBackgroundColor(headerBg)
        tabStrip.removeAllViews()
        val accent = ContextCompat.getColor(context, R.color.focus_highlight)
        val inactiveFg = ContextCompat.getColor(context, R.color.chrome_subtext_light)
        val activeBg = ContextCompat.getColor(context, R.color.selection_bg)

        tabTitles.forEachIndexed { idx, label ->
            val isActive = idx == activeTabIndex
            val tabCell = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(if (isActive) activeBg else Color.TRANSPARENT)
                isFocusable = false
                isFocusableInTouchMode = false
                setOnClickListener {
                    if (idx != activeTabIndex) {
                        onSelectionChanged?.invoke()
                        onTabChangedCallback?.invoke(idx)
                    }
                }
            }
            val tv = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(Typeface.DEFAULT, if (isActive) Typeface.BOLD else Typeface.NORMAL)
                includeFontPadding = false
                isSingleLine = true
                gravity = Gravity.CENTER
                setTextColor(if (isActive) Color.WHITE else inactiveFg)
                setPadding(dp(2), 0, dp(2), 0)
            }
            val indicator = View(context).apply {
                setBackgroundColor(if (isActive) accent else Color.TRANSPARENT)
            }
            tabCell.addView(tv, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            tabCell.addView(indicator, LayoutParams(LayoutParams.MATCH_PARENT, dp(2.5f)))
            tabStrip.addView(tabCell, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
    }

    private fun dp(value: Int): Int =
        UiMetrics.dpToPx(value, resources.displayMetrics.density)

    private fun dp(value: Float): Int =
        UiMetrics.dpToPx(value, resources.displayMetrics.density)
}
