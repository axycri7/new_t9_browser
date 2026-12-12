package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import com.t9mini.browser.data.SpeedDialItem
import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Opera Mini 8 style 3x3 Speed Dial grid built for 225x352dp viewport.
 * Supports D-pad grid navigation and instant 1-9 keypad launch.
 */
class SpeedDialView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val headerBar = TextView(context)
    private val gridContainer = LinearLayout(context)
    private val hintFooter = TextView(context)

    private val tiles = ArrayList<TileHolder>(9)
    private var itemsBySlot: Map<Int, SpeedDialItem> = emptyMap()
    private var selectedSlot: Int = 1
    private var nightMode: Boolean = false

    var onOpenUrl: ((String) -> Unit)? = null
    var onEditSlot: ((Int, SpeedDialItem?) -> Unit)? = null

    private data class TileHolder(
        val slot: Int,
        val container: FrameLayout,
        val badge: TextView,
        val label: TextView,
        val sub: TextView
    )

    init {
        orientation = VERTICAL
        setPadding(dp(4), dp(3), dp(4), dp(3))

        headerBar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        headerBar.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        headerBar.text = "SPEED DIAL  [1-9: Open | #1: URL]"
        headerBar.setPadding(dp(2), 0, dp(2), dp(3))
        addView(headerBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        gridContainer.orientation = VERTICAL
        addView(gridContainer, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        for (rowIdx in 0 until 3) {
            val row = LinearLayout(context)
            row.orientation = HORIZONTAL
            val rowLp = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
            if (rowIdx > 0) rowLp.topMargin = dp(3)
            gridContainer.addView(row, rowLp)

            for (colIdx in 0 until 3) {
                val slot = rowIdx * 3 + colIdx + 1
                val holder = createTile(slot)
                tiles.add(holder)
                val tileLp = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                if (colIdx > 0) tileLp.leftMargin = dp(3)
                row.addView(holder.container, tileLp)
            }
        }

        hintFooter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        hintFooter.gravity = Gravity.CENTER_HORIZONTAL
        hintFooter.setPadding(0, dp(3), 0, 0)
        hintFooter.text = "#1 URL  #2 Marks  #5 Hist  #7 Set  *# Tabs"
        addView(hintFooter, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        applyTheme(false)
        renderTiles()
    }

    private fun createTile(slot: Int): TileHolder {
        val box = FrameLayout(context)
        box.setPadding(dp(3), dp(2), dp(3), dp(2))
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

        val badge = TextView(context)
        badge.text = slot.toString()
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        badge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        badge.setPadding(dp(2), 0, dp(2), 0)
        box.addView(badge, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        ))

        val centerStack = LinearLayout(context)
        centerStack.orientation = VERTICAL
        centerStack.gravity = Gravity.CENTER
        centerStack.setPadding(dp(1), dp(8), dp(1), dp(1))

        val label = TextView(context)
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        label.gravity = Gravity.CENTER
        label.maxLines = 2
        label.ellipsize = TextUtils.TruncateAt.END

        val sub = TextView(context)
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f)
        sub.gravity = Gravity.CENTER
        sub.isSingleLine = true
        sub.ellipsize = TextUtils.TruncateAt.END

        centerStack.addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        centerStack.addView(sub, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        box.addView(centerStack, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        return TileHolder(slot, box, badge, label, sub)
    }

    fun setItems(items: List<SpeedDialItem>) {
        itemsBySlot = items.associateBy { it.slot }
        renderTiles()
    }

    fun getSelectedSlot(): Int = selectedSlot

    fun getSelectedItem(): SpeedDialItem? = itemsBySlot[selectedSlot]

    fun applyTheme(night: Boolean) {
        nightMode = night
        val bg = ContextCompat.getColor(context, if (night) R.color.content_bg_night else R.color.content_bg_light)
        val text = ContextCompat.getColor(context, if (night) R.color.tile_text_night else R.color.tile_text_light)
        val sub = ContextCompat.getColor(context, R.color.chrome_subtext_light)

        setBackgroundColor(bg)
        headerBar.setTextColor(text)
        hintFooter.setTextColor(if (night) sub else Color.parseColor("#4F5A69"))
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
        val subColor = ContextCompat.getColor(context, R.color.chrome_subtext_light)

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
                holder.label.text = item.title
                UiTypography.applyCompactHeadingWeight(holder.label, item.title)
                holder.sub.text = com.t9mini.browser.util.UrlNormalizer.displayHost(item.url)
                holder.label.setTextColor(if (isSelected) Color.WHITE else tileText)
                holder.sub.setTextColor(if (isSelected) Color.parseColor("#D8E6FA") else subColor)
            } else {
                holder.label.text = "+"
                holder.sub.text = "Empty"
                holder.label.setTextColor(if (isSelected) Color.WHITE else subColor)
                holder.sub.setTextColor(if (isSelected) Color.parseColor("#D8E6FA") else subColor)
            }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
