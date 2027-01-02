package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 进度式滑动退格的纯逻辑：
 * - 字素边界由服务层用 Android ICU BreakIterator 提供，这里用等价的 UTF-16 边界面板验证。
 * - 每次进度只做局部删除/回填，预期快照不匹配时拒绝继续写入。
 * - 松手结算复用 EditorUndoHistory 时只产生一次可撤销事务。
 */
class DeleteSlideSessionTest {
    // "a😀e\u0301bcTAIL"：光标在 TAIL 前，左侧 5 个字素依次为 c、b、e\u0301、😀、a。
    private val text = "a😀e\u0301bcTAIL"
    private val anchor = 7
    private val boundaries = intArrayOf(7, 6, 5, 3, 1, 0)
    private val before = EditorSnapshot(text, anchor, anchor)

    private fun newSession(sessionToken: Long = 9L): DeleteSlideSession = DeleteSlideSession().apply {
        assertTrue(begin(sessionToken, this@DeleteSlideSessionTest.before, this@DeleteSlideSessionTest.boundaries.copyOf()))
    }

    @Test
    fun beginExposesMaxGraphemesAndOriginalSnapshot() {
        val session = newSession()
        assertTrue(session.active)
        assertEquals(5, session.maxCount)
        assertEquals(0, session.appliedCount)
        assertSame(before, session.before)
        assertEquals(before, session.expectedSnapshot)
        assertEquals(9L, session.session)
    }

    @Test
    fun beginRejectsInvalidSnapshotOrBoundaries() {
        val session = DeleteSlideSession()
        assertFalse(session.begin(0L, before, boundaries))
        assertFalse(session.begin(9L, EditorSnapshot(text, 2, 5), boundaries))
        assertFalse(session.begin(9L, EditorSnapshot(text, -1, -1), boundaries))
        assertFalse(session.begin(9L, EditorSnapshot(text, 0, 0), boundaries))
        assertFalse(session.begin(9L, before, intArrayOf(7)))
        assertFalse(session.begin(9L, before, intArrayOf(6, 5, 0)))
        assertFalse(session.begin(9L, before, intArrayOf(7, 6, 3)))
        assertFalse(session.begin(9L, before, intArrayOf(7, 5, 5, 0)))
        assertFalse(session.active)
        assertEquals(0, session.maxCount)
    }

    @Test
    fun increasingProgressDeletesOnlyNewCharsBeforeCaret() {
        val session = newSession()
        val first = session.plan(2, session.expectedSnapshot)
        assertNotNull(first)
        assertEquals(2, first!!.toCount)
        assertEquals(5, first.caret)
        assertEquals(2, first.deleteBeforeCaret)
        assertNull(first.restoreRange)
        assertEquals("a😀e\u0301TAIL", first.expectedSnapshot.text)
        assertEquals(5, first.expectedSnapshot.selectionStart)
        assertTrue(session.apply(first))

        val second = session.plan(3, session.expectedSnapshot)
        assertNotNull(second)
        assertEquals(3, second!!.toCount)
        assertEquals(3, second.caret)
        assertEquals(2, second.deleteBeforeCaret)
        assertNull(second.restoreRange)
        assertEquals("a😀TAIL", second.expectedSnapshot.text)
    }

    @Test
    fun pushingBackRestoresOriginalStyledSliceRanges() {
        val session = newSession()
        assertTrue(session.apply(session.plan(4, session.expectedSnapshot)!!))
        // 4 个字素已删：a + TAIL = "aTAIL"
        assertEquals("aTAIL", session.expectedSnapshot!!.text)

        // 回推到第 3 个字素：只回填 "😀"（原快照下标 1 until 3）
        val restoreEmoji = session.plan(3, session.expectedSnapshot)!!
        assertEquals(0, restoreEmoji.deleteBeforeCaret)
        assertEquals(1..2, restoreEmoji.restoreRange)
        assertEquals(3, restoreEmoji.caret)
        assertEquals("a😀TAIL", restoreEmoji.expectedSnapshot.text)
        assertEquals("😀", before.styledText.subSequence(1, 3).toString())
        assertTrue(session.apply(restoreEmoji))

        // 回推到第 2 个字素：回填组合字素 e\u0301（下标 3 until 5），不漏组合符
        val restoreCombining = session.plan(2, session.expectedSnapshot)!!
        assertEquals(0, restoreCombining.deleteBeforeCaret)
        assertEquals(3..4, restoreCombining.restoreRange)
        assertEquals("a😀e\u0301TAIL", restoreCombining.expectedSnapshot.text)
        assertTrue(session.apply(restoreCombining))

        // 归零恢复原文与原光标
        val restoreAll = session.plan(0, session.expectedSnapshot)!!
        assertEquals(0, restoreAll.toCount)
        assertEquals(0, restoreAll.deleteBeforeCaret)
        assertEquals(5..6, restoreAll.restoreRange)
        assertEquals(before, restoreAll.expectedSnapshot)
        assertTrue(session.apply(restoreAll))
        assertEquals(0, session.appliedCount)
        assertEquals(before, session.expectedSnapshot)
    }

    @Test
    fun sameProgressIsNoOpAndOutOfRangeClamps() {
        val session = newSession()
        assertNull(session.plan(0, session.expectedSnapshot))
        val all = session.plan(99, session.expectedSnapshot)!!
        assertEquals(5, all.toCount)
        assertEquals(0, all.caret)
        assertEquals(7, all.deleteBeforeCaret)
        assertEquals("TAIL", all.expectedSnapshot.text)
        assertTrue(session.apply(all))
        assertNull(session.plan(42, session.expectedSnapshot))
        val none = session.plan(-3, session.expectedSnapshot)!!
        assertEquals(0, none.toCount)
        assertEquals(0, none.deleteBeforeCaret)
        assertEquals(0..6, none.restoreRange)
        assertEquals(before, none.expectedSnapshot)
    }

    @Test
    fun externalTextOrSelectionChangeRejectsNextPlan() {
        val session = newSession()
        val edited = session.plan(2, session.expectedSnapshot)!!
        assertTrue(session.apply(edited))
        // 宿主文本被外部改写
        assertNull(session.plan(3, EditorSnapshot("a😀e\u0301TAIL!", 5, 5)))
        // 光标被外部移动
        assertNull(session.plan(3, EditorSnapshot("a😀e\u0301TAIL", 0, 0)))
        // 出现外部选区
        assertNull(session.plan(1, EditorSnapshot("a😀e\u0301TAIL", 0, 5)))
        // 缺少快照（读取失败）
        assertNull(session.plan(3, null))
    }

    @Test
    fun expectedSelectionAcceptsSelfWritesAndRejectsExternalChanges() {
        val session = newSession()
        assertTrue(session.isExpectedSelection(anchor, anchor))
        assertTrue(session.apply(session.plan(2, session.expectedSnapshot)!!))
        assertTrue(session.isExpectedSelection(5, 5))
        // 较早进度的延迟自写回调仍是自身写入
        assertTrue(session.isExpectedSelection(anchor, anchor))
        assertFalse(session.isExpectedSelection(4, 4))
        assertFalse(session.isExpectedSelection(5, 7))
        session.reset()
        assertFalse(session.active)
        assertFalse(session.isExpectedSelection(5, 5))
        assertEquals(0, session.maxCount)
        assertNull(session.expectedSnapshot)
        assertFalse(session.apply(DeleteSlideEdit(0, 0, 0, null, before)))
    }

    @Test
    fun settledDeletionIsExactlyOneUndoTransaction() {
        val session = newSession(sessionToken = 17L)
        assertTrue(session.apply(session.plan(4, session.expectedSnapshot)!!))
        val after = session.expectedSnapshot!!
        assertEquals("aTAIL", after.text)
        assertEquals(1, after.selectionStart)
        val history = EditorUndoHistory()
        history.record(17L, before, after, showPrompt = false)
        assertNull(history.prompt)
        var current = after
        val replace: (EditorSnapshot, EditorSnapshot) -> Boolean = { expected, target ->
            assertEquals(expected, current)
            current = target
            true
        }
        // 一次 undo 恢复整次滑动前的文本与光标，再 redo 回到结算后的删除结果
        assertTrue(history.apply(17L, current, false, replace))
        assertEquals(before, current)
        assertTrue(history.apply(17L, current, true, replace))
        assertEquals(after, current)
        // 会话变化后旧撤销不再生效
        val stale = EditorUndoHistory()
        stale.record(17L, before, after, showPrompt = true)
        assertFalse(stale.apply(18L, after, false) { _, _ -> error("wrong session") })
    }
}
