package com.kingzcheung.xime.service

/** 清除选区起点之前的内容，保留选区及其后的文字和样式。 */
internal fun EditorSnapshot.clearedBeforeCursor(): EditorSnapshot {
    if (!valid) return this
    val cut = minOf(selectionStart, selectionEnd)
    if (cut == 0) return this
    return EditorSnapshot(text.substring(cut), selectionStart - cut, selectionEnd - cut).also {
        it.styledText = styledText.subSequence(cut, styledText.length)
    }
}
