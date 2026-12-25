package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.RimeCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CorrectionCandidateOrderTest {

    @Test
    fun `纠错候选插到首个正常候选之后`() {
        val candidates = listOf(
            RimeCandidate("帝个", ""),
            RimeCandidate("这个", CORRECTION_CANDIDATE_COMMENT),
            RimeCandidate("豪侠", ""),
        )
        val promoted = promoteCorrectionCandidates(candidates, emptyList())
        assertEquals(
            listOf("帝个", "这个", "豪侠"),
            promoted?.first?.map { it.text },
        )
        assertEquals("纠错", promoted?.first?.get(1)?.comment)
        assertEquals(
            listOf(CandidateAction.engine(0), CandidateAction.engine(1), CandidateAction.engine(2)),
            promoted?.second,
        )
    }

    @Test
    fun `已有动作映射时随候选一起重排`() {
        val candidates = listOf(
            RimeCandidate("正常", ""),
            RimeCandidate("其他", ""),
            RimeCandidate("纠错词", CORRECTION_CANDIDATE_COMMENT),
        )
        val actions = listOf(
            CandidateAction.engine(5),
            CandidateAction.engine(6),
            CandidateAction.engine(7),
        )
        val promoted = promoteCorrectionCandidates(candidates, actions)
        assertEquals(listOf("正常", "纠错词", "其他"), promoted?.first?.map { it.text })
        assertEquals(
            listOf(CandidateAction.engine(5), CandidateAction.engine(7), CandidateAction.engine(6)),
            promoted?.second,
        )
    }

    @Test
    fun `只有纠错候选或没有纠错候选时保持原样`() {
        val onlyCorrection = listOf(RimeCandidate("这个", CORRECTION_CANDIDATE_COMMENT))
        assertNull(promoteCorrectionCandidates(onlyCorrection, emptyList()))
        val noCorrection = listOf(RimeCandidate("你", ""), RimeCandidate("拟", ""))
        assertNull(promoteCorrectionCandidates(noCorrection, emptyList()))
    }
}
