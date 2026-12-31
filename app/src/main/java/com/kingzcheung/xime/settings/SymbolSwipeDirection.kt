package com.kingzcheung.xime.settings

import com.kingzcheung.xime.keyboard.GestureAction

internal enum class SymbolSwipeDirection(val value: String) {
    LAYOUT("layout"), UP("up"), DOWN("down"), DISABLED("disabled");

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.value == value } ?: LAYOUT
    }
}

internal fun KeyAction?.isSymbolShortcut(): Boolean {
    if (this?.action != GestureAction.COMMIT) return false
    val text = value.ifEmpty { label }
    return text.isNotBlank() && text.all {
        it.isDigit() || when (it.category) {
            CharCategory.CONNECTOR_PUNCTUATION, CharCategory.DASH_PUNCTUATION, CharCategory.START_PUNCTUATION,
            CharCategory.END_PUNCTUATION, CharCategory.INITIAL_QUOTE_PUNCTUATION, CharCategory.FINAL_QUOTE_PUNCTUATION,
            CharCategory.OTHER_PUNCTUATION, CharCategory.MATH_SYMBOL, CharCategory.CURRENCY_SYMBOL,
            CharCategory.MODIFIER_SYMBOL, CharCategory.OTHER_SYMBOL -> true
            else -> false
        }
    }
}

private val blockedSwipe = KeyAction(action = GestureAction.NONE, bubble = false)

internal fun KeyBinding.withSymbolSwipeDirection(direction: SymbolSwipeDirection): KeyBinding {
    if (customBehavior || direction == SymbolSwipeDirection.LAYOUT) return this
    val up = swipeUp.isSymbolShortcut()
    val down = swipeDown.isSymbolShortcut()
    if (!up && !down) return this
    return when (direction) {
        SymbolSwipeDirection.UP -> if (down && (swipeUp == null || swipeUp.action == GestureAction.NONE)) {
            copy(swipeUp = swipeDown, swipeDown = swipeUp ?: blockedSwipe)
        } else if (down) copy(swipeDown = blockedSwipe) else this
        SymbolSwipeDirection.DOWN -> if (up && (swipeDown == null || swipeDown.action == GestureAction.NONE)) {
            copy(swipeUp = swipeDown ?: blockedSwipe, swipeDown = swipeUp)
        } else if (up) copy(swipeUp = blockedSwipe) else this
        SymbolSwipeDirection.DISABLED -> copy(
            swipeUp = if (up) blockedSwipe else swipeUp,
            swipeDown = if (down) blockedSwipe else swipeDown,
        )
        SymbolSwipeDirection.LAYOUT -> this
    }
}
