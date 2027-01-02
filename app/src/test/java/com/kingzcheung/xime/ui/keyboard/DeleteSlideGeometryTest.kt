package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 滑动删除轨道纯几何测试：固定 12dp 刻度、每格一个字素、短文本截断行程。 */
class DeleteSlideGeometryTest {

    private val row = Rect(0f, 100f, 600f, 200f)

    private fun geometry(
        maxCount: Int,
        bounds: Rect = row,
        density: Float = 1f,
    ): DeleteSlideTrackGeometry =
        requireNotNull(DeleteSlideGeometry.resolve(bounds, density, maxCount))

    @Test
    fun `fixed 12dp ticks span the whole row regardless of text length`() {
        val g = geometry(maxCount = 100)
        assertEquals(Rect(3f, 105f, 597f, 195f), g.railBounds)
        assertEquals(580f, g.startX, 0.001f)
        assertEquals(150f, g.centerY, 0.001f)
        assertEquals(15f, g.thumbRadiusPx, 0.001f)
        assertEquals(12f, g.stepPx, 0.001f)
        // travel = 597 - 2 - 15 - (3 + 2 + 15) = 560; 560 / 12 = 46 格余 8
        assertEquals(46, g.maxSteps)
        assertEquals(46, g.activeSteps)
        assertEquals(28f, g.endX, 0.001f)
        assertEquals(580f, g.tickX(0), 0.001f)
        assertEquals(568f, g.tickX(1), 0.001f)
        assertEquals(28f, g.tickX(46), 0.001f)
    }

    @Test
    fun `short text truncates active steps and thumb travel but keeps all ticks`() {
        val g = geometry(maxCount = 1)
        assertEquals(46, g.maxSteps)
        assertEquals(1, g.activeSteps)
        assertEquals(568f, g.endX, 0.001f)
        // 刻度仍铺满整行
        assertEquals(28f, g.tickX(46), 0.001f)
        assertEquals(580f, g.tickX(-1), 0.001f)
        assertEquals(28f, g.tickX(999), 0.001f)
        // 一格（12dp）即可删除唯一可用字素，滑块停在这一格
        assertEquals(0, g.countForOffset(-11.9f))
        assertEquals(1, g.countForOffset(-12f))
        assertEquals(1, g.countForOffset(-120f))
        assertEquals(568f, g.thumbCenterX(-12f), 0.001f)
        assertEquals(568f, g.thumbCenterX(-120f), 0.001f)
        assertEquals(580f, g.thumbCenterX(24f), 0.001f)
    }

    @Test
    fun `left one grid deletes one grapheme and right movement restores`() {
        val g = geometry(maxCount = 10)
        assertEquals(10, g.activeSteps)
        assertEquals(12f, g.stepPx, 0.001f)
        assertEquals(460f, g.endX, 0.001f)

        assertEquals(0, g.countForOffset(0f))
        assertEquals(0, g.countForOffset(40f))
        assertEquals(0, g.countForOffset(-11.9f))
        assertEquals(1, g.countForOffset(-12f))
        assertEquals(1, g.countForOffset(-23.9f))
        assertEquals(2, g.countForOffset(-24f))
        assertEquals(2, g.countForOffset(-35.9f))
        assertEquals(3, g.countForOffset(-36f))
        assertEquals(10, g.countForOffset(-120f))
        assertEquals(10, g.countForOffset(-600f))

        // 向右回退逐个恢复
        assertEquals(2, g.countForOffset(-35f))
        assertEquals(2, g.countForOffset(-24f))
        assertEquals(1, g.countForOffset(-23.9f))
        assertEquals(1, g.countForOffset(-12f))
        assertEquals(0, g.countForOffset(-11.9f))
    }

    @Test
    fun `thumb follows finger continuously until the truncated end`() {
        val g = geometry(maxCount = 5)
        assertEquals(520f, g.endX, 0.001f)
        assertEquals(580f, g.thumbCenterX(0f), 0.001f)
        assertEquals(574f, g.thumbCenterX(-6f), 0.001f)
        assertEquals(550f, g.thumbCenterX(-30f), 0.001f)
        assertEquals(520f, g.thumbCenterX(-60f), 0.001f)
        assertEquals(520f, g.thumbCenterX(-300f), 0.001f)
        assertEquals(580f, g.thumbCenterX(30f), 0.001f)
        // 连续跟手不吸附：移动半格时进度仍是 0，跨过整格才删
        assertEquals(0, g.countForOffset(-6f))
        assertEquals(2, g.countForOffset(-30f))
        assertEquals(5, g.countForOffset(-60f))
    }

    @Test
    fun `gravity density scales the fixed step`() {
        val g = geometry(maxCount = 10, bounds = Rect(0f, 0f, 1200f, 200f), density = 2f)
        assertEquals(24f, g.stepPx, 0.001f)
        assertEquals(30f, g.thumbRadiusPx, 0.001f)
        assertEquals(46, g.maxSteps)
        assertEquals(10, g.activeSteps)
        assertEquals(1, g.countForOffset(-24f))
        assertEquals(2, g.countForOffset(-48f))
    }

    @Test
    fun `compact rows shrink the thumb to stay inside the rail`() {
        val compact = geometry(maxCount = 3, bounds = Rect(0f, 0f, 600f, 28f))
        assertEquals(8f, compact.thumbRadiusPx, 0.001f)
        assertEquals(14f, compact.centerY, 0.001f)
        assertEquals(Rect(3f, 5f, 597f, 23f), compact.railBounds)
    }

    @Test
    fun `degenerate rows or zero max count cannot host the track`() {
        assertNull(DeleteSlideGeometry.resolve(row, 1f, 0))
        assertNull(DeleteSlideGeometry.resolve(Rect(0f, 0f, 600f, 20f), 1f, 1))
        assertNull(DeleteSlideGeometry.resolve(Rect(0f, 0f, 40f, 100f), 1f, 1))
        assertNull(DeleteSlideGeometry.resolve(Rect(0f, 0f, 0f, 100f), 1f, 1))
        // 行太窄时一格（12dp）都放不下
        assertNull(DeleteSlideGeometry.resolve(Rect(0f, 0f, 50f, 100f), 1f, 1))
        // 再宽一像素刚好容纳一格 12dp（扣除边距与滑块后）
        assertNotNull(DeleteSlideGeometry.resolve(Rect(0f, 0f, 52f, 100f), 1f, 1))
        assertNotNull(DeleteSlideGeometry.resolve(row, 1f, 1))
    }
}
