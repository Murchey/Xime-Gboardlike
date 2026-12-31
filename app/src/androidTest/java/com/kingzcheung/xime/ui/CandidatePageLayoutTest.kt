package com.kingzcheung.xime.ui

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.R
import com.kingzcheung.xime.i18n.tr
import com.kingzcheung.xime.ui.keyboard.CandidateEntry
import com.kingzcheung.xime.ui.keyboard.CandidatePage
import com.kingzcheung.xime.ui.keyboard.CandidatePageCallbacks
import com.kingzcheung.xime.ui.keyboard.CandidatePageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CandidatePageLayoutTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun t9RailKeepsFourSeparateButtons() {
        composeTestRule.setContent {
            CandidatePage(
                state = CandidatePageState(
                    backgroundColor = Color.White,
                    textColor = Color.Black,
                    leftRailWidthDp = 50f,
                    rightRailWidthDp = 50f,
                    leftRailInsetXDp = 2f,
                    leftRailInsetYDp = 2f,
                    leftRailBottomInsetDp = 8,
                    railPinyinOptions = listOf("wai", "zai", "wa", "ya"),
                    enterIsSend = true,
                ),
                callbacks = CandidatePageCallbacks(onCandidateSelect = {}, onDelete = {}, onEnter = {}),
                modifier = Modifier.size(320.dp, 260.dp),
            )
        }
        val bounds = listOf(
            composeTestRule.onNodeWithContentDescription(tr(R.string.s_tuige)),
            composeTestRule.onNodeWithContentDescription(tr(R.string.s_shangyiye)),
            composeTestRule.onNodeWithContentDescription(tr(R.string.s_xiayiye)),
            composeTestRule.onNodeWithText(tr(R.string.s_fasong)),
        ).map { it.assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        bounds.zipWithNext().forEach { (first, second) -> assertTrue(first.bottom < second.top) }
        composeTestRule.onNodeWithText("zai").assertIsDisplayed()
    }

    @Test
    fun staleBackspacePositionFallsBackToSeparateWorkingButtons() {
        var deletes = 0
        var sends = 0
        composeTestRule.setContent {
            val staleRect = with(LocalDensity.current) {
                Rect(274.dp.toPx(), 18.dp.toPx(), 320.dp.toPx(), 64.dp.toPx())
            }
            CandidatePage(
                state = CandidatePageState(
                    candidateRows = List(30) { index ->
                        listOf(CandidateEntry(text = "候选 $index", globalIndex = index))
                    },
                    backgroundColor = Color.White,
                    textColor = Color.Black,
                    bottomPaddingDp = 16,
                    backspaceRectPx = staleRect,
                    enterIsSend = true,
                ),
                callbacks = CandidatePageCallbacks(
                    onCandidateSelect = {},
                    onDelete = { deletes++ },
                    onEnter = { sends++ },
                ),
                modifier = Modifier.size(320.dp, 188.dp),
            )
        }

        val delete = composeTestRule.onNodeWithContentDescription(tr(R.string.s_tuige))
        val previous = composeTestRule.onNodeWithContentDescription(tr(R.string.s_shangyiye))
        val next = composeTestRule.onNodeWithContentDescription(tr(R.string.s_xiayiye))
        val send = composeTestRule.onNodeWithText(tr(R.string.s_fasong))
        val rightRail = listOf(delete, previous, next, send).map {
            it.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        rightRail.zipWithNext().forEach { (first, second) ->
            assertTrue("右栏控件重叠：$first / $second", first.bottom < second.top)
        }

        val firstCandidate = composeTestRule.onNodeWithText("候选 0")
        firstCandidate.assertIsDisplayed()
        next.performTouchInput { click() }
        firstCandidate.assertIsNotDisplayed()
        previous.performTouchInput { click() }
        firstCandidate.assertIsDisplayed()
        delete.performTouchInput { click() }
        send.performTouchInput { click() }
        composeTestRule.runOnIdle {
            assertEquals(1, deletes)
            assertEquals(1, sends)
        }
    }
}
