package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishSuggestionVisibilityTest {
    @Test
    fun `英文开关只影响英文建议`() {
        val chinese = CandidateState(associationCandidates = listOf("你好"))
        assertEquals(listOf("你好"), chinese.visibleAssociations(false))
        val english = CandidateState(pendingEnglishText = "Hel", associationCandidates = listOf("Hello"))
        assertEquals(listOf("Hel", "Hello"), english.visibleAssociations(true))
        assertEquals(emptyList<String>(), english.visibleAssociations(false))
        assertEquals(emptyList<String>(), english.copy(englishReplaceSupported = false).visibleAssociations(true))
    }

    @Test
    fun `下一词独立展示且跟随英文开关`() {
        val state = CandidateState(englishNextWords = listOf("you"))
        assertEquals(listOf("you"), state.visibleAssociations(true))
        assertEquals(listOf("you"), state.copy(associationCandidates = listOf("你好")).visibleAssociations(true))
        assertEquals(emptyList<String>(), state.visibleAssociations(false))
        assertEquals(CandidateState(), state.withoutAssociations())
    }
}
