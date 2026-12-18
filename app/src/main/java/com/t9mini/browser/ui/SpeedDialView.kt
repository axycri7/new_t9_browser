package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import com.t9mini.browser.data.FaviconManager
import com.t9mini.browser.data.SpeedDialItem
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Opera Mini 8 style 3x3 Speed Dial grid maximizing vertical space and font legibility on sw225dp.
 * Removes redundant top/bottom hint banners (already in AddressBar & long-press '#' sheet).
 */
class SpeedDialView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val gridContainer = LinearLayout(context)
    private val tiles = ArrayList<TileHolder>(9)
    private var itemsBySlot: Map<Int, SpeedDialItem> = emptyMap()
    private var selectedSlot: Int = 1
    private var nightMode: Boolean = false
    /** 0 = normal, 1 = compact (short/landscape tile < 66dp), 2 = ultra-compact (< 44dp). */
    private var compactLevel: Int = 0

    var faviconManager: FaviconManager? = null
    var onOpenUrl: ((String) -> Unit)? = null
    var onEditSlot: ((Int, SpeedDialItem?) -> Unit)? = null

    private data class TileHolder(
        val slot: Int,
        val container: FrameLayout,
        val centerStack: LinearLayout,
        val accentStrip: View,
        val badge: TextView,
        val icon: ImageView,
        val label: TextView,
        val sub: TextView
    )

    init {
        orientation = VERTICAL
        setPadding(dp(3), dp(3), dp(3), dp(3))

        gridContainer.orientation = VERTICAL
        addView(gridContainer, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        for (rowIdx in 0 until 3) {
            val row = LinearLayout(context)
            row.orientation = HORIZONTAL
            val rowLp = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            if (rowIdx > 0) rowLp.topMargin = dp(2)
            gridContainer.addView(row, rowLp)

            for (colIdx in 0 until 3) {
                val slot = rowIdx * 3 + colIdx + 1
                val holder = createTile(slot)
                tiles.add(holder)
                val tileLp = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                if (colIdx > 0) tileLp.leftMargin = dp(2)
                row.addView(holder.container, tileLp)
            }
        }

        applyTheme(false)
        renderTiles()
    }

    private fun createTile(slot: Int): TileHolder {
        val box = FrameLayout(context)
        box.setPadding(dp(2), dp(2), dp(2), dp(2))
        box.setOnClickListener {
            selectedSlot = slot
            renderTiles()
            activateSlot(slot)
        }
        box.setOnLongClickListener {
            selectedSlot = slot
            renderTiles()
            onEditSlot?.invoke(slot, itemsBySlot[slot])
            true
        }
        box.isFocusable = false
        box.isFocusableInTouchMode = false

        val accentStrip = View(context)
        box.addView(accentStrip, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            dp(3),
            Gravity.TOP
        ))

        val badge = TextView(context)
        badge.text = slot.toString()
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        badge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        badge.includeFontPadding = false
        badge.setPadding(dp(2), dp(4), dp(2), 0)
        box.addView(badge, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        ))

        val centerStack = LinearLayout(context)
        centerStack.orientation = VERTICAL
        centerStack.gravity = Gravity.CENTER
        centerStack.setPadding(dp(2), dp(5), dp(2), dp(2))

        val icon = ImageView(context)
        icon.scaleType = ImageView.ScaleType.FIT_CENTER
        val iconLp = LayoutParams(dp(28), dp(28)).apply {
            bottomMargin = dp(4)
        }

        val label = TextView(context)
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        label.includeFontPadding = false
        label.gravity = Gravity.CENTER
        label.maxLines = 2
        label.ellipsize = TextUtils.TruncateAt.END

        val sub = TextView(context)
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        sub.includeFontPadding = false
        sub.gravity = Gravity.CENTER
        sub.isSingleLine = true
        sub.ellipsize = TextUtils.TruncateAt.END
        sub.setPadding(0, dp(1), 0, 0)

        centerStack.addView(icon, iconLp)
        centerStack.addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        centerStack.addView(sub, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        box.addView(centerStack, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        return TileHolder(slot, box, centerStack, accentStrip, badge, icon, label, sub)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h <= 0) return
        val density = resources.displayMetrics.density.coerceAtLeast(0.5f)
        val tileHeightDp = (h / 3f) / density
        val nextLevel = when {
            tileHeightDp < 44f -> 2
            tileHeightDp < 66f -> 1
            else -> 0
        }
        if (nextLevel != compactLevel) {
            compactLevel = nextLevel
            post {
                applyCompactMetrics()
                renderTiles()
            }
        }
    }

    private fun applyCompactMetrics() {
        val iconSizePx = when (compactLevel) {
            2 -> dp(14)
            1 -> dp(18)
            else -> dp(28)
        }
        val iconBottomMargin = when (compactLevel) {
            2 -> dp(1)
            1 -> dp(2)
            else -> dp(4)
        }
        val labelSp = when (compactLevel) {
            2 -> 10f
            1 -> 11f
            else -> 12f
        }
        val stackTopPad = if (compactLevel == 0) dp(5) else dp(3)
        val stackBottomPad = if (compactLevel == 0) dp(2) else dp(1)

        for (holder in tiles) {
            holder.centerStack.setPadding(dp(2), stackTopPad, dp(2), stackBottomPad)
            val lp = holder.icon.layoutParams as LayoutParams
            lp.width = iconSizePx
            lp.height = iconSizePx
            lp.bottomMargin = iconBottomMargin
            holder.icon.layoutParams = lp
            holder.label.setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSp)
            holder.label.maxLines = if (compactLevel == 0) 2 else 1
        }
    }

    fun setItems(items: List<SpeedDialItem>) {
        itemsBySlot = items.associateBy { it.slot }
        renderTiles()
    }

    /** Re-binds tile icons (e.g. after returning from browsing a site whose icon was passively cached). */
    fun refreshFavicons() {
        renderTiles()
    }

    fun getSelectedSlot(): Int = selectedSlot

    fun getSelectedItem(): SpeedDialItem? = itemsBySlot[selectedSlot]

    fun applyTheme(night: Boolean) {
        nightMode = night
        val bg = ContextCompat.getColor(context, if (night) R.color.content_bg_night else R.color.content_bg_light)
        setBackgroundColor(bg)
        renderTiles()
    }

    fun handleKeyDown(key: LogicalKey): Boolean {
        val digit = com.t9mini.browser.input.KeyMapConfig.digitValue(key)
        if (digit in 1..9) {
            selectedSlot = digit
            renderTiles()
            activateSlot(digit)
            return true
        }
        return when (key) {
            LogicalKey.LEFT -> {
                selectedSlot = if (selectedSlot % 3 == 1) selectedSlot + 2 else selectedSlot - 1
                renderTiles()
                true
            }
            LogicalKey.RIGHT -> {
                selectedSlot = if (selectedSlot % 3 == 0) selectedSlot - 2 else selectedSlot + 1
                renderTiles()
                true
            }
            LogicalKey.UP -> {
                selectedSlot = if (selectedSlot <= 3) selectedSlot + 6 else selectedSlot - 3
                renderTiles()
                true
            }
            LogicalKey.DOWN -> {
                selectedSlot = if (selectedSlot >= 7) selectedSlot - 6 else selectedSlot + 3
                renderTiles()
                true
            }
            LogicalKey.CENTER -> {
                activateSlot(selectedSlot)
                true
            }
            else -> false
        }
    }

    private fun activateSlot(slot: Int) {
        val item = itemsBySlot[slot]
        if (item != null && item.url.isNotBlank()) {
            onOpenUrl?.invoke(item.url)
        } else {
            onEditSlot?.invoke(slot, null)
        }
    }

    private fun renderTiles() {
        val tileBg = ContextCompat.getColor(context, if (nightMode) R.color.tile_bg_night else R.color.tile_bg_light)
        val tileBorder = ContextCompat.getColor(context, if (nightMode) R.color.tile_border_night else R.color.tile_border_light)
        val tileText = ContextCompat.getColor(context, if (nightMode) R.color.tile_text_night else R.color.tile_text_light)
        val focusBorder = ContextCompat.getColor(context, R.color.focus_highlight)
        val focusBg = ContextCompat.getColor(context, R.color.selection_bg)
        val subColor = ContextCompat.getColor(
            context,
            if (nightMode) R.color.content_subtext_night else R.color.content_subtext_light
        )

        for (holder in tiles) {
            val isSelected = holder.slot == selectedSlot
            val item = itemsBySlot[holder.slot]

            val bgDrawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(if (isSelected) focusBg else tileBg)
                setStroke(if (isSelected) dp(2) else dp(1), if (isSelected) focusBorder else tileBorder)
            }
            holder.container.background = bgDrawable

            holder.badge.setTextColor(if (isSelected) focusBorder else subColor)
            if (item != null && item.url.isNotBlank()) {
                // Suppress top accent bar on the focused tile so it never clashes with the 2dp orange frame
                holder.accentStrip.visibility = if (isSelected) View.INVISIBLE else View.VISIBLE
                holder.accentStrip.setBackgroundColor(accentForHost(item.url))
                holder.icon.visibility = View.VISIBLE
                val fallbackTint = if (isSelected) Color.WHITE else accentForHost(item.url)
                val fm = faviconManager
                if (fm != null) {
                    fm.bind(holder.icon, item.url, R.drawable.ic_globe, fallbackTint)
                } else {
                    holder.icon.setImageResource(R.drawable.ic_globe)
                }
                holder.label.text = item.title
                UiTypography.applyCompactHeadingWeight(holder.label, item.title)
                if (compactLevel == 0) {
                    holder.sub.visibility = View.VISIBLE
                    holder.sub.text = com.t9mini.browser.util.UrlNormalizer.displayHost(item.url)
                } else {
                    holder.sub.visibility = View.GONE
                }
                holder.label.setTextColor(if (isSelected) Color.WHITE else tileText)
                holder.sub.setTextColor(if (isSelected) Color.parseColor("#D8E6FA") else subColor)
            } else {
                holder.accentStrip.visibility = View.INVISIBLE
                holder.icon.visibility = View.GONE
                holder.label.text = "+"
                holder.sub.visibility = if (compactLevel < 2) View.VISIBLE else View.GONE
                holder.sub.text = "Empty"
                holder.label.setTextColor(if (isSelected) Color.WHITE else subColor)
                holder.sub.setTextColor(if (isSelected) Color.parseColor("#D8E6FA") else subColor)
            }
        }
    }

    private fun accentForHost(url: String): Int {
        val idx = (url.hashCode() and 0x7FFFFFFF) % TILE_ACCENTS.size
        return TILE_ACCENTS[idx]
    }

    private fun dp(value: Int): Int =
        UiMetrics.dpToPx(value, resources.displayMetrics.density)

    companion object {
        private val TILE_ACCENTS = intArrayOf(
            Color.parseColor("#DE5833"), // DDG / HN orange
            Color.parseColor("#3366CC"), // Wikipedia blue
            Color.parseColor("#2E8B57"), // Forest green
            Color.parseColor("#C62828"), // Opera red
            Color.parseColor("#6A4C93"), // Plum
            Color.parseColor("#00838F")  // Teal
        )
    }
}
