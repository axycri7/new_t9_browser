package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R

/**
 * 24dp Opera Mini 8 style 3-slot bottom softkey bar (Left / Center / Right).
 * Keeps labels legible on 225dp-wide screens with crisp contrast and zero wasted whitespace.
 */
class SoftkeyBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private val divider = View(context)
    private val slotsRow = LinearLayout(context)
    private val sepLeft = View(context)
    private val sepRight = View(context)
    private val leftText = TextView(context)
    private val centerText = TextView(context)
    private val rightText = TextView(context)

    var onLeftClick: (() -> Unit)? = null
    var onCenterClick: (() -> Unit)? = null
    var onRightClick: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        val barHeight = resources.getDimensionPixelSize(R.dimen.softkey_bar_height)
        val padH = resources.getDimensionPixelSize(R.dimen.compact_padding_h)
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, barHeight)
        isFocusable = false

        addView(divider, LayoutParams(LayoutParams.MATCH_PARENT, dp(1)))

        slotsRow.orientation = HORIZONTAL
        slotsRow.gravity = Gravity.CENTER_VERTICAL
        slotsRow.setPadding(padH, 0, padH, 0)

        configureSlot(leftText, Gravity.START or Gravity.CENTER_VERTICAL, bold = true)
        configureSlot(centerText, Gravity.CENTER, bold = true)
        configureSlot(rightText, Gravity.END or Gravity.CENTER_VERTICAL, bold = true)

        leftText.setOnClickListener { onLeftClick?.invoke() }
        centerText.setOnClickListener { onCenterClick?.invoke() }
        rightText.setOnClickListener { onRightClick?.invoke() }
        leftText.isFocusable = false
        centerText.isFocusable = false
        rightText.isFocusable = false

        slotsRow.addView(leftText, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        slotsRow.addView(sepLeft, LayoutParams(dp(1), dp(12)))
        slotsRow.addView(centerText, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        slotsRow.addView(sepRight, LayoutParams(dp(1), dp(12)))
        slotsRow.addView(rightText, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        addView(slotsRow, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        setLabels("Menu", "Select", "Back")
        applyTheme(false)
    }

    private fun configureSlot(tv: TextView, gravity: Int, bold: Boolean) {
        tv.gravity = gravity
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        tv.isSingleLine = true
        tv.ellipsize = TextUtils.TruncateAt.END
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    fun setLabels(left: String, center: String, right: String) {
        leftText.text = left
        centerText.text = center
        rightText.text = right
    }

    fun setCenterLabel(center: String) {
        centerText.text = center
    }

    fun applyTheme(night: Boolean) {
        val bg = ContextCompat.getColor(context, if (night) R.color.chrome_bg_night else R.color.chrome_bg_light)
        val border = ContextCompat.getColor(context, if (night) R.color.chrome_border_night else R.color.chrome_border_light)
        val fg = ContextCompat.getColor(context, if (night) R.color.chrome_text_night else R.color.chrome_text_light)
        val accent = ContextCompat.getColor(context, R.color.focus_highlight)

        setBackgroundColor(bg)
        divider.setBackgroundColor(border)
        val slotSepColor = if (night) android.graphics.Color.parseColor("#252A33") else ContextCompat.getColor(context, R.color.chrome_bg_light_pressed)
        sepLeft.setBackgroundColor(slotSepColor)
        sepRight.setBackgroundColor(slotSepColor)
        leftText.setTextColor(fg)
        centerText.setTextColor(accent)
        rightText.setTextColor(fg)
    }

    private fun dp(value: Int): Int =
        UiMetrics.dpToPx(value, resources.displayMetrics.density)
}
