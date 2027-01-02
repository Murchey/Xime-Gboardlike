package com.kingzcheung.xime.service

/**
 * 一次滑动退格造成的局部编辑：只删除光标前若干字符，或在光标处回填原快照片段。
 * [restoreRange] 是原快照中的 UTF-16 下标区间，用于保留被删文字的原始样式。
 */
internal data class DeleteSlideEdit(
    val toCount: Int,
    val caret: Int,
    val deleteBeforeCaret: Int,
    val restoreRange: IntRange?,
    val expectedSnapshot: EditorSnapshot,
)

/**
 * 滑动退格会话的纯状态机。
 *
 * boundaries[0] 是按下时的光标，boundaries[n] 是向左第 n 个字素的起点。
 * 进度只在当前光标处局部改文本，光标后缀不动；expected 始终是宿主应有的完整状态，
 * 外部改写或切换目标后任何写入都会被拒绝。
 */
internal class DeleteSlideSession {
    private var token = 0L
    private var boundaries = IntArray(0)
    private var original: EditorSnapshot? = null
    private var prefix = ""
    private var suffix = ""
    private var expected: EditorSnapshot? = null
    private var applied = 0
    private val carets = mutableSetOf<Int>()

    val active: Boolean get() = token != 0L
    val session: Long get() = token
    val appliedCount: Int get() = applied
    val maxCount: Int get() = if (active) boundaries.lastIndex else 0
    val before: EditorSnapshot? get() = original
    val expectedSnapshot: EditorSnapshot? get() = expected

    fun begin(token: Long, snapshot: EditorSnapshot, boundaries: IntArray): Boolean {
        if (token == 0L || boundaries.size < 2 || !snapshot.valid) return false
        if (snapshot.selectionStart != snapshot.selectionEnd) return false
        val anchor = snapshot.selectionStart
        if (anchor <= 0 || anchor > snapshot.text.length) return false
        if (boundaries[0] != anchor || boundaries.last() != 0) return false
        for (i in 1 until boundaries.size) {
            if (boundaries[i] < 0 || boundaries[i] >= boundaries[i - 1]) return false
        }
        this.token = token
        this.boundaries = boundaries.copyOf()
        original = snapshot
        prefix = snapshot.text.substring(0, anchor)
        suffix = snapshot.text.substring(anchor)
        applied = 0
        expected = collapsedSnapshot(snapshot.text, anchor)
        carets.clear()
        carets.add(anchor)
        return true
    }

    /** 校验宿主当前快照等于预期后，返回从当前进度到 [count] 的局部编辑计划。 */
    fun plan(count: Int, actual: EditorSnapshot?): DeleteSlideEdit? {
        if (!active || actual == null || actual != expected) return null
        val target = count.coerceIn(0, maxCount)
        if (target == applied) return null
        val from = boundaries[applied]
        val to = boundaries[target]
        val targetText = prefix.substring(0, to) + suffix
        return DeleteSlideEdit(
            toCount = target,
            caret = to,
            deleteBeforeCaret = if (to < from) from - to else 0,
            restoreRange = if (to > from) from until to else null,
            expectedSnapshot = collapsedSnapshot(targetText, to),
        )
    }

    fun apply(edit: DeleteSlideEdit): Boolean {
        if (!active || edit.toCount !in 0..maxCount || edit.caret != boundaries[edit.toCount]) return false
        applied = edit.toCount
        expected = edit.expectedSnapshot
        carets.add(edit.caret)
        return true
    }

    /** 预览期间宿主回报的选区是否来自自身写入（含较早进度的延迟回调）。 */
    fun isExpectedSelection(selectionStart: Int, selectionEnd: Int): Boolean =
        active && selectionStart == selectionEnd && selectionStart in carets

    fun reset() {
        token = 0L
        boundaries = IntArray(0)
        original = null
        prefix = ""
        suffix = ""
        expected = null
        applied = 0
        carets.clear()
    }

    private fun collapsedSnapshot(text: String, caret: Int): EditorSnapshot =
        EditorSnapshot(text, caret, caret)
}
