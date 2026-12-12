package com.t9mini.browser.ui

import android.graphics.Typeface
import android.widget.TextView
import java.util.Locale

/**
 * Inspired by Opera Mini 8's `no-bold-style-languages: zh-cn zh-hk zh-tw` rule in `mini.jar`:
 * on compact sw225dp screens (10-11sp), bold CJK strokes blur into solid blocks, so we keep
 * CJK headings normal weight while preserving crisp bold styling for Latin UI labels.
 */
object UiTypography {

    fun isCjkLocale(): Boolean {
        val lang = Locale.getDefault().language.lowercase(Locale.ROOT)
        return lang == "zh" || lang == "ja" || lang == "ko"
    }

    fun containsCjk(text: CharSequence?): Boolean {
        if (text.isNullOrEmpty()) return false
        for (i in 0 until text.length) {
            val ch = text[i]
            val block = Character.UnicodeBlock.of(ch)
            if (block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
                block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
                block == Character.UnicodeBlock.HIRAGANA ||
                block == Character.UnicodeBlock.KATAKANA ||
                block == Character.UnicodeBlock.HANGUL_SYLLABLES
            ) {
                return true
            }
        }
        return false
    }

    fun applyCompactHeadingWeight(tv: TextView, text: CharSequence? = tv.text) {
        val useBold = !containsCjk(text) && !isCjkLocale()
        tv.setTypeface(Typeface.DEFAULT, if (useBold) Typeface.BOLD else Typeface.NORMAL)
    }
}
