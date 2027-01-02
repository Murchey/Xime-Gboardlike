package com.kingzcheung.xime.ui.keyboard

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeleteSlideRenderingDeviceTest {
    @Test
    fun progressRespectsRailCapDuringSmallDragsAndDisappearsAtZero() {
        val geometry = requireNotNull(DeleteSlideGeometry.resolve(Rect(0f, 0f, 200f, 100f), 1f, 10))
        val colors = DeleteSlideColors(
            rowBackground = Color.White,
            railBackground = Color.Gray,
            railBorder = Color.Transparent,
            tick = Color.Transparent,
            passedTick = Color.Transparent,
            progress = Color.Blue,
            thumb = Color.Transparent,
            thumbIcon = Color.Transparent,
        )
        fun render(offset: Float) = ImageBitmap(200, 100).also { image ->
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(200f, 100f)) {
                drawDeleteSlideTrack(
                    DeleteSlideTrackState(geometry, dragOffsetX = offset),
                    colors, ColorPainter(Color.Transparent), Offset.Zero,
                )
            }
        }.toPixelMap()

        val atRest = render(0f)
        for (offset in listOf(-0.5f, -1f, -6f, -12f, -60f)) {
            val moved = render(offset)
            // 末端圆弧之外的背景不能染色，轨道内部仍然要有进度反馈。
            for (y in 0 until 100) for (x in 0 until 200) {
                if (atRest[x, y] == colors.rowBackground) {
                    assertEquals("滑动 $offset px 时填充越界 ($x, $y)", atRest[x, y], moved[x, y])
                }
            }
            assertNotEquals(atRest[185, 50], moved[185, 50])
            assertEquals(atRest[50, 50], moved[50, 50])
        }
        assertEquals(colors.railBackground, atRest[185, 50])
        assertEquals(colors.railBackground, render(1f)[185, 50])
    }
}
