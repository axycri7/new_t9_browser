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
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.t9mini.browser.R

/**
 * 26dp Opera Mini 8 style compact top bar engineered for sw225dp screens.
 * Displays vector status icon (HTTPS lock / HTTP globe / Home / Loading), larger 12.5sp title,
 * transient chord prefix indicator (#_ / *_), boxed tab counter, and 2dp loading progress strip.
 */
class AddressBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val row = LinearLayout(context)
    private val statusIcon = ImageView(context)
    private val titleView = TextView(context)
    private val chordBadge = TextView(context)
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

        val iconSize = dp(13)
        statusIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        statusIcon.setImageResource(R.drawable.ic_home)
        val iconLp = LinearLayout.LayoutParams(iconSize, iconSize).apply {
            rightMargin = dp(3)
        }

        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        titleView.isSingleLine = true
        titleView.ellipsize = TextUtils.TruncateAt.END
        titleView.includeFontPadding = false
        titleView.gravity = Gravity.CENTER_VERTICAL
        titleView.setPadding(dp(4), dp(1), dp(4), dp(1))
        titleView.setOnClickListener { onAddressClick?.invoke() }
        titleView.isFocusable = false
        titleView.isFocusableInTouchMode = false

        chordBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        chordBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        chordBadge.setPadding(dp(3), 0, dp(2), 0)
        chordBadge.visibility = View.GONE

        tabBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        tabBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        tabBadge.includeFontPadding = false
        tabBadge.gravity = Gravity.CENTER
        tabBadge.minWidth = dp(17)
        tabBadge.setPadding(dp(3), dp(1), dp(3), dp(1))
        tabBadge.text = "1"
        tabBadge.setOnClickListener { onTabsClick?.invoke() }
        tabBadge.isFocusable = false
        tabBadge.isFocusableInTouchMode = false

        row.addView(statusIcon, iconLp)
        row.addView(titleView, LinearLayout.LayoutParams(0, dp(20), 1f))
        row.addView(chordBadge, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        val tabLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(17)
        ).apply {
            leftMargin = dp(3)
        }
        row.addView(tabBadge, tabLp)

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

        setBackgroundColor(bg)
        titleView.background = GradientDrawable().apply {
            setColor(urlBg)
            cornerRadius = dp(2).toFloat()
        }
        titleView.setTextColor(urlText)
        tabBadge.setTextColor(chromeText)
        tabBadge.background = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(dp(1), chromeText)
            cornerRadius = dp(2).toFloat()
        }
        chordBadge.setTextColor(ContextCompat.getColor(context, R.color.focus_highlight))
    }

    fun setTitleOrUrl(text: String, isSecure: Boolean, isLoading: Boolean, isHome: Boolean = false) {
        titleView.text = text
        UiTypography.applyCompactHeadingWeight(titleView, text)
        val (resId, tint) = when {
            isLoading -> R.drawable.ic_refresh to ContextCompat.getColor(context, R.color.progress_accent)
            isHome -> R.drawable.ic_home to ContextCompat.getColor(context, R.color.chrome_text_light)
            isSecure -> R.drawable.ic_lock to Color.parseColor("#5CD685")
            else -> R.drawable.ic_globe to ContextCompat.getColor(context, R.color.chrome_subtext_light)
        }
        statusIcon.setImageResource(resId)
        statusIcon.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
    }

    fun setTabCount(count: Int) {
        tabBadge.text = count.toString()
    }

    fun setChordHint(prefix: String?) {
        if (prefix != null) {
            chordBadge.text = prefix
            chordBadge.visibility = View.VISIBLE
        } else {
            chordBadge.visibility = View.GONE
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
