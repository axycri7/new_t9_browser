package com.t9mini.browser.input

import com.t9mini.browser.input.KeyMapConfig.LogicalKey

/**
 * Classic Opera Mini 8 '#' and '*' chord state machine.
 * Pure Kotlin with injectable clock so it can be deterministically unit-tested.
 */
class ShortcutChordController(
    private val timeoutMs: Long = 1500L,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    enum class Prefix { NONE, POUND, STAR }

    enum class Action {
        OPEN_ADDRESS_BAR,     // #1
        OPEN_BOOKMARKS,       // #2
        OPEN_FIND_IN_PAGE,    // #3
        GO_SPEED_DIAL,        // #4
        OPEN_HISTORY,         // #5
        SHOW_PAGE_INFO,       // #6
        OPEN_SETTINGS,        // #7
        TOGGLE_NAV_MODE,      // #8
        TOGGLE_NIGHT_MODE,    // #9
        RELOAD_OR_STOP,       // #0
        OPEN_TABS,            // *#
        TOGGLE_FULLSCREEN,    // **
        NEW_TAB,              // *1
        PREV_TAB,             // *4
        NEXT_TAB,             // *6
        OPEN_DOWNLOADS        // *8
    }

    sealed class Result {
        data object NotConsumed : Result()
        data class WaitingForSecondKey(val prefix: Prefix) : Result()
        data class Triggered(val action: Action) : Result()
        data object Cancelled : Result()
    }

    private var activePrefix: Prefix = Prefix.NONE
    private var prefixStartMs: Long = 0L

    fun isWaiting(): Boolean {
        expireIfNeeded()
        return activePrefix != Prefix.NONE
    }

    fun currentPrefix(): Prefix {
        expireIfNeeded()
        return activePrefix
    }

    fun reset() {
        activePrefix = Prefix.NONE
        prefixStartMs = 0L
    }

    fun onKeyDown(key: LogicalKey, isTextInputActive: Boolean): Result {
        if (isTextInputActive) {
            reset()
            return Result.NotConsumed
        }

        expireIfNeeded()

        if (activePrefix == Prefix.NONE) {
            return when (key) {
                LogicalKey.POUND -> {
                    activePrefix = Prefix.POUND
                    prefixStartMs = nowMs()
                    Result.WaitingForSecondKey(Prefix.POUND)
                }
                LogicalKey.STAR -> {
                    activePrefix = Prefix.STAR
                    prefixStartMs = nowMs()
                    Result.WaitingForSecondKey(Prefix.STAR)
                }
                else -> Result.NotConsumed
            }
        }

        val current = activePrefix
        reset()

        return when (current) {
            Prefix.POUND -> when (key) {
                LogicalKey.DIGIT_1 -> Result.Triggered(Action.OPEN_ADDRESS_BAR)
                LogicalKey.DIGIT_2 -> Result.Triggered(Action.OPEN_BOOKMARKS)
                LogicalKey.DIGIT_3 -> Result.Triggered(Action.OPEN_FIND_IN_PAGE)
                LogicalKey.DIGIT_4 -> Result.Triggered(Action.GO_SPEED_DIAL)
                LogicalKey.DIGIT_5 -> Result.Triggered(Action.OPEN_HISTORY)
                LogicalKey.DIGIT_6 -> Result.Triggered(Action.SHOW_PAGE_INFO)
                LogicalKey.DIGIT_7 -> Result.Triggered(Action.OPEN_SETTINGS)
                LogicalKey.DIGIT_8 -> Result.Triggered(Action.TOGGLE_NAV_MODE)
                LogicalKey.DIGIT_9 -> Result.Triggered(Action.TOGGLE_NIGHT_MODE)
                LogicalKey.DIGIT_0 -> Result.Triggered(Action.RELOAD_OR_STOP)
                else -> Result.Cancelled
            }
            Prefix.STAR -> when (key) {
                LogicalKey.POUND -> Result.Triggered(Action.OPEN_TABS)
                LogicalKey.STAR -> Result.Triggered(Action.TOGGLE_FULLSCREEN)
                LogicalKey.DIGIT_1 -> Result.Triggered(Action.NEW_TAB)
                LogicalKey.DIGIT_4 -> Result.Triggered(Action.PREV_TAB)
                LogicalKey.DIGIT_6 -> Result.Triggered(Action.NEXT_TAB)
                LogicalKey.DIGIT_8 -> Result.Triggered(Action.OPEN_DOWNLOADS)
                else -> Result.Cancelled
            }
            Prefix.NONE -> Result.NotConsumed
        }
    }

    private fun expireIfNeeded() {
        if (activePrefix != Prefix.NONE && (nowMs() - prefixStartMs) > timeoutMs) {
            reset()
        }
    }
}
