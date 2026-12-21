package com.kingzcheung.xime.rerank

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateRerankScoringTest {

    private fun word(text: String, weight: Double = 0.0) = RerankWord(
        text = text, weight = weight, codeSize = text.length, matchingCodeSize = text.length,
        commitCount = 0, qualityLen = 0.0, codeStart = 0, codeEnd = text.length,
    )

    private fun sentence(index: Int, text: String, weight: Double = 0.0, words: List<RerankWord> = listOf(word(text))) =
        RerankCandidate(index, text, "", "sentence", 0.0, true, weight, 0, text.length, words)

    private fun page(vararg candidates: RerankCandidate) = RerankPage(0, candidates.toList())

    private val overlapOnly = RerankFusionWeights(
        baseWeight = 0.0, modelWeight = 0.0, wordQualityWeight = 0.0, fewerWordsWeight = 0.0,
        contextOverlapWeight = 1.0, singleCharWeight = 0.0, activeMargin = 0.0, pauseMargin = 0.0,
    )

    @Test fun `句首判断包含空白、标点与结束引号`() {
        assertTrue(RerankContextFactory.isSentenceStart(""))
        assertTrue(RerankContextFactory.isSentenceStart("   "))
        assertTrue(RerankContextFactory.isSentenceStart("好的。"))
        assertTrue(RerankContextFactory.isSentenceStart("他说：“走吧。”"))
        assertTrue(RerankContextFactory.isSentenceStart("Hello!?"))
        assertFalse(RerankContextFactory.isSentenceStart("我们"))
        assertFalse(RerankContextFactory.isSentenceStart("价格 3.14"))
    }

    @Test fun `前文只保留最近24字并压平换行`() {
        val raw = "第一行\n" + "一".repeat(40)
        val tail = RerankContextFactory.normalizeTail(raw)
        assertEquals(CandidateRerankConfig.MAX_PRECEDING_CHARS, tail.length)
        assertFalse(tail.contains('\n'))
        val ctx = RerankContextFactory.build("今天天气很好", "jintiantianqi", "rime_ice", false)
        assertEquals("今天天气很好", ctx.precedingText)
        assertFalse(ctx.isSentenceStart)
        assertFalse(ctx.isPaused)
    }

    @Test fun `普通续写时与前文词重合的整句可被重排`() {
        val p = page(sentence(0, "其他", 1.0), sentence(1, "今天", 0.0))
        val ctx = RerankRequestContext("今天", false, false, "jintian", "rime_ice")
        assertEquals(listOf(1, 0), CandidateRerankEngine.order(p, ctx, weights = overlapOnly))
    }

    @Test fun `句首不拿无意义前文做重合加分`() {
        val p = page(sentence(0, "其他", 1.0), sentence(1, "今天", 0.0))
        val ctx = RerankRequestContext("今天。", true, false, "jintian", "rime_ice")
        assertNull(CandidateRerankEngine.order(p, ctx, weights = overlapOnly))
    }

    @Test fun `热路径门槛更高停顿后可接受较小优势`() {
        val p = page(sentence(0, "其他", 1.0), sentence(1, "今天", 0.0))
        val active = RerankRequestContext("今天", false, false, "jintian", "rime_ice")
        val paused = active.copy(isPaused = true)
        val strict = RerankFusionWeights(
            baseWeight = 0.0, modelWeight = 0.0, wordQualityWeight = 0.0, fewerWordsWeight = 0.0,
            contextOverlapWeight = 0.25, singleCharWeight = 0.0, activeMargin = 0.5, pauseMargin = 0.05,
        )
        assertNull(CandidateRerankEngine.order(p, active, weights = strict))
        assertEquals(listOf(1, 0), CandidateRerankEngine.order(p, paused, weights = strict.copy(contextOverlapWeight = 0.1)))
        assertNull(CandidateRerankEngine.order(p, active, weights = strict.copy(contextOverlapWeight = 0.1)))
    }

    @Test fun `页内只有整句槽位参与重排且非整句位置不动`() {
        val phrase = RerankCandidate(0, "短语", "", "phrase", 0.8, false)
        val p = page(phrase, sentence(1, "其他", 1.0), sentence(2, "今天", 0.0))
        val ctx = RerankRequestContext("今天", false, false, "jintian", "rime_ice")
        assertEquals(listOf(0, 2, 1), CandidateRerankEngine.order(p, ctx, weights = overlapOnly))
    }

    @Test fun `模型分数参与融合与缺失回退`() {
        val p = page(sentence(0, "其他", 1.0), sentence(1, "今天", 0.0))
        val ctx = RerankRequestContext("", true, false, "jintian", "rime_ice")
        val modelOnly = RerankFusionWeights(
            baseWeight = 0.0, modelWeight = 1.0, wordQualityWeight = 0.0, fewerWordsWeight = 0.0,
            contextOverlapWeight = 0.0, singleCharWeight = 0.0, activeMargin = 0.0, pauseMargin = 0.0,
        )
        assertEquals(listOf(1, 0), CandidateRerankEngine.order(p, ctx, mapOf(0 to -1.0, 1 to 1.0), modelOnly))
        assertNull(CandidateRerankEngine.order(p, ctx, mapOf(0 to 1.0, 1 to -1.0), modelOnly))
        assertNull(CandidateRerankEngine.order(p, ctx, mapOf(0 to 1.0), modelOnly))
        assertNull(CandidateRerankEngine.order(p, ctx, mapOf(0 to Double.NaN, 1 to 1.0), modelOnly))
    }

    @Test fun `单个整句或空词路径不做重排`() {
        val ctx = RerankRequestContext("今天", false, false, "jintian", "rime_ice")
        assertNull(CandidateRerankEngine.order(page(sentence(0, "今天")), ctx, weights = overlapOnly))
        assertNull(CandidateRerankEngine.order(page(sentence(0, "今天"), sentence(1, "其他").copy(words = emptyList())), ctx, weights = overlapOnly))
    }
}
