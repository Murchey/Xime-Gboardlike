package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 滑动删除 UI 状态机测试：服务层回调次数、进度去重、松手提交/取消恢复与回退。 */
class DeleteSlideControllerTest {

    private val row = Rect(0f, 100f, 600f, 200f)
    private var startCalls = 0
    private var nextMaxCount = 5
    private val updates = mutableListOf<Int>()
    private val finishes = mutableListOf<Boolean>()

    private fun controller(withSlideCallbacks: Boolean = true): DeleteSlideController {
        startCalls = 0
        updates.clear()
        finishes.clear()
        return DeleteSlideController {
            KeyboardCallbacks(
                onKeyPress = { _, _ -> },
                onCandidateSelect = {},
                onDeleteSlideStart = if (withSlideCallbacks) {
                    { startCalls++; nextMaxCount }
                } else null,
                onDeleteSlideUpdate = if (withSlideCallbacks) {
                    { count: Int -> updates += count }
                } else null,
                onDeleteSlideFinish = if (withSlideCallbacks) {
                    { commit: Boolean -> finishes += commit }
                } else null,
            )
        }
    }

    private fun startedController(maxCount: Int = 5): DeleteSlideController {
        nextMaxCount = maxCount
        return controller().apply {
            updateRowBounds(row)
            assertTrue(tryStart(density = 1f))
        }
    }

    @Test
    fun `start requires callbacks and row bounds and falls back when service returns zero`() {
        val noRow = controller()
        assertFalse(noRow.tryStart(density = 1f))
        assertEquals(0, startCalls)
        assertNull(noRow.trackState)

        val restricted = controller().apply { updateRowBounds(row) }
        nextMaxCount = 0
        assertFalse(restricted.tryStart(density = 1f))
        assertEquals(1, startCalls)
        assertNull(restricted.trackState)
        assertTrue(finishes.isEmpty())

        val noCallbacks = controller(withSlideCallbacks = false).apply { updateRowBounds(row) }
        assertFalse(noCallbacks.tryStart(density = 1f))
        assertEquals(0, startCalls)
    }

    @Test
    fun `drag forwards only changed counts and right movement restores`() {
        val c = startedController(maxCount = 5)
        val state = c.trackState
        assertNotNull(state)
        assertEquals(0, c.count)

        c.drag(-11f)
        assertEquals(0, c.count)
        c.drag(-12f)
        assertEquals(1, c.count)
        c.drag(-20f)
        assertEquals(1, c.count)
        c.drag(-24f)
        assertEquals(2, c.count)
        c.drag(-20f)
        assertEquals(1, c.count)
        c.drag(-12f)
        assertEquals(1, c.count)
        c.drag(-11f)
        assertEquals(0, c.count)
        assertEquals(listOf(1, 2, 1, 0), updates)

        // 滑块跟手，位移保留在状态里
        assertEquals(-11f, c.trackState?.dragOffsetX ?: 0f, 0.001f)
        c.finish(cancelled = false)
        assertNull(c.trackState)
        assertEquals(listOf(false), finishes)
    }

    @Test
    fun `release commits only after a grapheme was crossed`() {
        nextMaxCount = 5
        val commit = controller().apply {
            updateRowBounds(row)
            assertTrue(tryStart(density = 1f))
        }
        commit.drag(-12f)
        assertEquals(listOf(1), updates)
        commit.finish(cancelled = false)
        assertEquals(listOf(true), finishes)
        assertNull(commit.trackState)

        nextMaxCount = 5
        val zero = controller().apply {
            updateRowBounds(row)
            assertTrue(tryStart(density = 1f))
        }
        zero.drag(-11f)
        zero.finish(cancelled = false)
        assertEquals(listOf(false), finishes)
    }

    @Test
    fun `cancel restores even when progress was made`() {
        val c = startedController(maxCount = 10)
        c.drag(-36f)
        assertEquals(3, c.count)
        assertEquals(listOf(3), updates)
        c.finish(cancelled = true)
        assertNull(c.trackState)
        assertEquals(listOf(false), finishes)
    }

    @Test
    fun `second start is rejected while sliding and reuse works after finish`() {
        val c = startedController(maxCount = 5)
        assertFalse(c.tryStart(density = 1f))
        c.finish(cancelled = true)
        assertTrue(c.tryStart(density = 1f))
        assertNotNull(c.trackState)
    }

    @Test
    fun `long text is capped by the row capacity`() {
        nextMaxCount = 100
        val c = controller().apply {
            updateRowBounds(row)
            assertTrue(tryStart(density = 1f))
        }
        c.drag(-10000f)
        assertEquals(46, c.count)
        c.finish(cancelled = false)
        assertEquals(listOf(true), finishes)
    }
}
