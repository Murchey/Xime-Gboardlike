package com.kingzcheung.xime.rerank

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.R
import com.kingzcheung.xime.ui.settings.GrammarModelSettingsContent
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class PinyinRankScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun toggleRankOnGrammarPage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.packageName.endsWith(".rankqa"))
        val original = PinyinRankActivation.isPreferenceEnabled(context)
        val toggle = isToggleable() and hasContentDescription(context.getString(R.string.s_pinyin_rank_switch))
        try {
            compose.setContent { GrammarModelSettingsContent(onBack = {}) }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(toggle)
            compose.onNode(toggle).assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(!original, PinyinRankActivation.isPreferenceEnabled(context)) }
            compose.onNode(toggle).performClick()
            compose.runOnIdle { assertEquals(original, PinyinRankActivation.isPreferenceEnabled(context)) }
        } finally {
            PinyinRankActivation.setPreferenceEnabled(context, original)
        }
    }
}
