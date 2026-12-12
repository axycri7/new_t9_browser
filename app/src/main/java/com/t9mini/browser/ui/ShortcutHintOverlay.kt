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

/**
 * Compact Opera Mini 8 shortcut cheat-sheet shown when long-pressing '#' (or '*' prefix).
 * Fits cleanly above the bottom softkey bar on 225dp-wide screens.
 */
class ShortcutHintOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val card = LinearLayout(context)
    private val titleView = TextView(context)
    private val bodyView = TextView(context)

    init {
        visibility = View.GONE
        isFocusable = false
        isClickable = false

        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(5), dp(4), dp(5), dp(4))

        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        titleView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        titleView.includeFontPadding = false

        bodyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        bodyView.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
        bodyView.includeFontPadding = false
        bodyView.setLineSpacing(dp(1).toFloat(), 1f)

        card.addView(titleView)
        card.addView(bodyView)

        val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        lp.leftMargin = dp(3)
        lp.rightMargin = dp(3)
        lp.bottomMargin = dp(3)
        addView(card, lp)
    }

    fun showPoundSheet(night: Boolean) {
        applyStyle(night)
        titleView.text = "SHORTCUTS (# + key)"
        bodyView.text =
            "#1 URL   #2 Marks  #3 Find\n" +
            "#4 Home  #5 Hist   #6 Info\n" +
            "#7 Set   #8 Mode   #9 Night\n" +
            "#0 Load  1 Ctx     5 Zoom"
        visibility = View.VISIBLE
        bringToFront()
    }

    fun showStarSheet(night: Boolean) {
        applyStyle(night)
        titleView.text = "TABS & VIEW (* + key)"
        bodyView.text =
            "*# Tabs   ** Full   *1 NewTab\n" +
            "*4 Prev   *6 Next   *8 Downld"
        visibility = View.VISIBLE
        bringToFront()
    }

    fun hide() {
        visibility = View.GONE
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

    private fun applyStyle(night: Boolean) {
        val bg = ContextCompat.getColor(context, if (night) R.color.chrome_bg_night else R.color.chrome_bg_light)
        val border = ContextCompat.getColor(context, R.color.focus_highlight)
        card.background = GradientDrawable().apply {
            setColor(bg)
            setStroke(dp(1), border)
            cornerRadius = dp(2).toFloat()
        }
        titleView.setTextColor(border)
        bodyView.setTextColor(Color.WHITE)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
