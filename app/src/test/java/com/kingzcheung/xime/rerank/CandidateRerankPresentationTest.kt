package com.kingzcheung.xime.rerank

import com.kingzcheung.xime.service.CandidateAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CandidateRerankPresentationTest {
    @Test fun `显示候选与引擎动作逐位映射回原页索引`() {
        val original = listOf("A", "B", "C")
        val display = CandidateRerankPresentation.apply(original, listOf(2, 0, 1))!!
        assertEquals(listOf("C", "A", "B"), display.candidates)
        assertEquals(listOf(2, 0, 1), display.engineIndices)
        assertEquals(
            listOf(CandidateAction.engine(2), CandidateAction.engine(0), CandidateAction.engine(1)),
            display.engineIndices.map { CandidateAction.engine(it) },
        )
    }

    @Test fun `非法排列返回 null 让调用方回退原序`() {
        val original = listOf("A", "B")
        assertNull(CandidateRerankPresentation.apply(original, listOf(0)))
        assertNull(CandidateRerankPresentation.apply(original, listOf(0, 0)))
        assertNull(CandidateRerankPresentation.apply(original, listOf(0, 2)))
        assertNull(CandidateRerankPresentation.apply(original, listOf(-1, 1)))
    }
}
