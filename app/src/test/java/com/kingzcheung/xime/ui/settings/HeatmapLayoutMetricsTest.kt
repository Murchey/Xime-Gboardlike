package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatmapLayoutMetricsTest {
    @Test
    fun `月视图色块与横纵间距比全年更疏朗`() {
        val month = heatmapLayoutMetrics(year = false)
        val year = heatmapLayoutMetrics(year = true)
        assertEquals(20, month.cellDp)
        assertEquals(6, month.horizontalGapDp)
        assertEquals(6, month.verticalGapDp)
        assertEquals(month.horizontalGapDp, month.verticalGapDp)
        assertTrue(month.cellDp > year.cellDp)
        assertTrue(month.horizontalGapDp > year.horizontalGapDp)
        assertTrue(month.cornerRadiusDp > year.cornerRadiusDp)
    }

    @Test
    fun `全年视图保持紧凑但横纵均有间距`() {
        val year = heatmapLayoutMetrics(year = true)
        assertEquals(11, year.cellDp)
        assertEquals(2, year.horizontalGapDp)
        assertEquals(year.horizontalGapDp, year.verticalGapDp)
        assertTrue(year.verticalGapDp > 0)
    }
}