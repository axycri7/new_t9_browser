package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.PorterDuff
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
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.t9mini.browser.R
import com.t9mini.browser.input.KeyMapConfig
import com.t9mini.browser.input.KeyMapConfig.LogicalKey
import com.t9mini.browser.input.SameKeyGuard

/**
 * Classic Opera Mini 8 bottom-left compact popup menu with vector icons, larger 13sp text,
 * and anti-mispress key guards (Left Softkey closes safely instead of confirming item #1).
 */
class OperaMenuOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    data class MenuItem(
        val id: String,
        val label: String,
        val shortcutHint: String = "",
        @DrawableRes val iconRes: Int = 0
    )

    private val menuScrollView = ScrollView(context)
    private val panel = LinearLayout(context)
    private val rowViews = ArrayList<LinearLayout>()
    private val sameKeyGuard = SameKeyGuard(windowMs = 240L)

    private var items: List<MenuItem> = emptyList()
    private var selectedIndex: Int = 0
    private var nightMode: Boolean = false

    var onSelect: ((MenuItem) -> Unit)? = null
    var onRequestDismiss: (() -> Unit)? = null

    init {
        visibility = View.GONE
        setBackgroundColor(Color.parseColor("#66000000"))
        setOnClickListener { onRequestDismiss?.invoke() }
        isFocusable = false
        isFocusableInTouchMode = false

        panel.orientation = LinearLayout.VERTICAL

        menuScrollView.isFocusable = false
        menuScrollView.isFocusableInTouchMode = false
        menuScrollView.isVerticalScrollBarEnabled = true
        menuScrollView.overScrollMode = View.OVER_SCROLL_NEVER
        menuScrollView.setPadding(dp(1), dp(1), dp(1), dp(1))
        menuScrollView.addView(
            panel,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        val lp = LayoutParams(dp(194), LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START)
        lp.leftMargin = dp(2)
        lp.topMargin = dp(2)
        lp.bottomMargin = dp(2)
        addView(menuScrollView, lp)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0) return
        val targetW = (w * 0.82f).toInt().coerceIn(dp(176), dp(224))
        val lp = menuScrollView.layoutParams as LayoutParams
        if (lp.width != targetW) {
            lp.width = targetW
            menuScrollView.layoutParams = lp
        }
    }

    fun show(menuItems: List<MenuItem>, night: Boolean, triggerKey: LogicalKey? = null) {
        items = menuItems
        selectedIndex = 0
        nightMode = night
        sameKeyGuard.arm(triggerKey)
        rebuildRows()
        visibility = View.VISIBLE
        bringToFront()
    }

    fun hide() {
        if (visibility == View.VISIBLE) {
            sameKeyGuard.clear()
            visibility = View.GONE
        }
    }

    fun isShowing(): Boolean = visibility == View.VISIBLE

    fun handleKeyDown(key: LogicalKey): Boolean {
        if (!isShowing()) return false
        if (sameKeyGuard.shouldIgnore(key)) {
            return true
        }
        val digit = KeyMapConfig.digitValue(key)
        if (digit in 1..9 && digit <= items.size) {
            val chosen = items[digit - 1]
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
            LogicalKey.CENTER -> {
                items.getOrNull(selectedIndex)?.let { chosen ->
                    onSelect?.invoke(chosen)
                }
                true
            }
            // Anti-mispress: Left Softkey never confirms item #1; safely dismisses menu instead
            LogicalKey.LEFT_SOFTKEY, LogicalKey.RIGHT_SOFTKEY -> {
                onRequestDismiss?.invoke()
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
        menuScrollView.background = GradientDrawable().apply {
            setColor(bg)
            setStroke(dp(1), border)
        }
        menuScrollView.scrollTo(0, 0)

        val rowHeight = dp(25)
        val iconSize = dp(13)
        items.forEachIndexed { idx, item ->
            val row = LinearLayout(context)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(4), 0, dp(4), 0)
            row.setOnClickListener {
                onSelect?.invoke(item)
            }
            row.isFocusable = false
            row.isFocusableInTouchMode = false

            val num = TextView(context)
            num.text = if (idx < 9) "${idx + 1}" else "•"
            num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            num.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            num.includeFontPadding = false
            num.minWidth = dp(11)
            num.setPadding(0, 0, dp(3), 0)

            val icon = ImageView(context)
            icon.scaleType = ImageView.ScaleType.FIT_CENTER
            if (item.iconRes != 0) {
                icon.setImageResource(item.iconRes)
                icon.visibility = View.VISIBLE
            } else {
                icon.visibility = View.GONE
            }

            val label = TextView(context)
            label.text = item.label
            UiTypography.applyCompactHeadingWeight(label, item.label)
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            label.includeFontPadding = false
            label.isSingleLine = true
            label.ellipsize = TextUtils.TruncateAt.END

            val hint = TextView(context)
            hint.text = item.shortcutHint
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            hint.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
            hint.includeFontPadding = false
            hint.setPadding(dp(4), 0, 0, 0)

            row.addView(num, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            row.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize).apply {
                rightMargin = dp(4)
            })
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
            (row.getChildAt(1) as ImageView).setColorFilter(
                if (selected) Color.WHITE else subFg,
                PorterDuff.Mode.SRC_IN
            )
            (row.getChildAt(2) as TextView).setTextColor(if (selected) Color.WHITE else normalFg)
            (row.getChildAt(3) as TextView).setTextColor(if (selected) Color.parseColor("#DCE7F8") else subFg)
        }

        rowViews.getOrNull(selectedIndex)?.let { target ->
            menuScrollView.post {
                val top = target.top
                val bottom = target.bottom
                val svTop = menuScrollView.scrollY
                val svBottom = svTop + menuScrollView.height - menuScrollView.paddingTop - menuScrollView.paddingBottom
                if (top < svTop) {
                    menuScrollView.smoothScrollTo(0, top)
                } else if (bottom > svBottom) {
                    menuScrollView.smoothScrollTo(0, bottom - (svBottom - svTop))
                }
            }
        }
    }

    private fun dp(value: Int): Int =
        UiMetrics.dpToPx(value, resources.displayMetrics.density)
}
