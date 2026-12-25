package com.kingzcheung.xime.service

import android.text.InputType

/** 句首边界由 InputConnection.getCursorCapsMode 判定，应用只组合用户与编辑器权限。 */
internal object EnglishSentenceStartPolicy {
    fun shouldCapitalize(enabled: Boolean, editorSupports: Boolean, hasSelection: Boolean, cursorCapsMode: Int): Boolean =
        enabled && editorSupports && !hasSelection &&
            (cursorCapsMode and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0

    /** 句首预按 shift 的综合判定（光标/焦点刷新入口使用）。 */
    fun shouldAutoShift(
        enabled: Boolean,
        editorSupports: Boolean,
        hasSelection: Boolean,
        layoutEligible: Boolean,
        hasPendingComposition: Boolean,
        cursorCapsMode: Int,
    ): Boolean =
        !hasPendingComposition && layoutEligible &&
            shouldCapitalize(enabled, editorSupports, hasSelection, cursorCapsMode)
}
