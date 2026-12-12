package com.t9mini.browser.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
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
 * 24dp Opera Mini 8 style compact top bar engineered for 225dp wide screens.
 * Displays status badge, single-line title/URL, chord indicator, tab count badge,
 * and a 2dp bottom loading progress strip.
 */
class AddressBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val row = LinearLayout(context)
    private val statusIcon = TextView(context)
    private val titleView = TextView(context)
    private val modeBadge = TextView(context)
    private val tabBadge = TextView(context)
    private val progressTrack = View(context)
    private val progressFill = View(context)

    private var currentProgress: Int = 0
    private var isNightMode: Boolean = false

    var onAddressClick: (() -> Unit)? = null
    var onTabsClick: (() -> Unit)? = null

    init {
        val barHeight = resources.getDimensionPixelSize(R.dimen.top_bar_height)
        val progHeight = resources.getDimensionPixelSize(R.dimen.progress_height)
        val padH = resources.getDimensionPixelSize(R.dimen.compact_padding_h)

        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, barHeight)
        isFocusable = false

        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(padH, 0, padH, progHeight)

        statusIcon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        statusIcon.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        statusIcon.setPadding(0, 0, dp(3), 0)
        statusIcon.text = "●"

        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        titleView.isSingleLine = true
        titleView.ellipsize = TextUtils.TruncateAt.END
        titleView.setPadding(dp(4), dp(1), dp(4), dp(1))
        titleView.setOnClickListener { onAddressClick?.invoke() }
        titleView.isFocusable = false
        titleView.isFocusableInTouchMode = false

        modeBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        modeBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        modeBadge.setPadding(dp(3), 0, dp(3), 0)
        modeBadge.text = "PTR"

        tabBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        tabBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        tabBadge.setPadding(dp(3), dp(1), dp(3), dp(1))
        tabBadge.text = "[1]"
        tabBadge.setOnClickListener { onTabsClick?.invoke() }
        tabBadge.isFocusable = false
        tabBadge.isFocusableInTouchMode = false

        row.addView(statusIcon, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        row.addView(titleView, LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        ))
        row.addView(modeBadge, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        row.addView(tabBadge, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        progressTrack.setBackgroundColor(Color.TRANSPARENT)
        addView(progressTrack, LayoutParams(LayoutParams.MATCH_PARENT, progHeight, Gravity.BOTTOM))

        progressFill.setBackgroundColor(ContextCompat.getColor(context, R.color.progress_accent))
        addView(progressFill, LayoutParams(0, progHeight, Gravity.BOTTOM or Gravity.START))

        applyTheme(false)
    }

    fun applyTheme(night: Boolean) {
        isNightMode = night
        val bg = ContextCompat.getColor(context, if (night) R.color.chrome_bg_night else R.color.chrome_bg_light)
        val urlBg = ContextCompat.getColor(context, if (night) R.color.url_box_bg_night else R.color.url_box_bg_light)
        val urlText = ContextCompat.getColor(context, if (night) R.color.url_box_text_night else R.color.url_box_text_light)
        val chromeText = ContextCompat.getColor(context, if (night) R.color.chrome_text_night else R.color.chrome_text_light)
        val subText = ContextCompat.getColor(context, R.color.chrome_subtext_light)

        setBackgroundColor(bg)
        titleView.setBackgroundColor(urlBg)
        titleView.setTextColor(urlText)
        statusIcon.setTextColor(subText)
        modeBadge.setTextColor(subText)
        tabBadge.setTextColor(chromeText)
    }

    fun setTitleOrUrl(text: String, isSecure: Boolean, isLoading: Boolean) {
        titleView.text = text
        UiTypography.applyCompactHeadingWeight(titleView, text)
        statusIcon.text = when {
            isLoading -> "↻"
            isSecure -> "S"
            else -> "•"
        }
        statusIcon.setTextColor(
            when {
                isLoading -> ContextCompat.getColor(context, R.color.progress_accent)
                isSecure -> Color.parseColor("#5CD685")
                else -> ContextCompat.getColor(context, R.color.chrome_subtext_light)
            }
        )
    }

    fun setTabCount(count: Int) {
        tabBadge.text = "[$count]"
    }

    fun setModeIndicator(label: String) {
        modeBadge.text = label
    }

    fun setChordHint(prefix: String?) {
        if (prefix != null) {
            modeBadge.text = prefix
            modeBadge.setTextColor(ContextCompat.getColor(context, R.color.focus_highlight))
        } else {
            modeBadge.setTextColor(ContextCompat.getColor(context, R.color.chrome_subtext_light))
        }
    }

    fun setProgress(progress: Int) {
        currentProgress = progress.coerceIn(0, 100)
        val lp = progressFill.layoutParams
        lp.width = if (currentProgress in 1..99) {
            (width * currentProgress) / 100
        } else {
            0
        }
        progressFill.layoutParams = lp
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        setProgress(currentProgress)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
