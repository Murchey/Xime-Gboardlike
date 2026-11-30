package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class T9LandscapeSplitTest {
    @Test
    fun phoneLandscapeUsesSplitLayout() {
        assertTrue(t9UsesLandscapeSplit(isLandscape = true, isTablet = false))
    }

    @Test
    fun portraitAndTabletKeepOriginalLayout() {
        assertFalse(t9UsesLandscapeSplit(isLandscape = false, isTablet = false))
        assertFalse(t9UsesLandscapeSplit(isLandscape = true, isTablet = true))
    }

    @Test
    fun digitAndLetterPanelsCoverOneToNine() {
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9"), t9SplitDigitOrder())
        assertEquals(
            listOf("2", "3", "4", "5", "6", "7", "8", "9", "symbol"),
            t9SplitLetterOrder(),
        )
    }
}
