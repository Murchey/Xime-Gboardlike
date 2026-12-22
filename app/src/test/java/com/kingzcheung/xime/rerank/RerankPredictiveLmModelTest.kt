package com.kingzcheung.xime.rerank

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RerankPredictiveLmModelTest {
    private val vocab = RerankVocabulary(
        words = mapOf("明天" to 4, "公园" to 5, "今天" to 7),
        chars = mapOf("，" to 6, "我" to 10, "们" to 11, "去" to 12, "玩" to 13, "公" to 16, "园" to 17),
        maxWordChars = 2,
        bosId = 1, eosId = 2, unkId = 3, skipUnknown = true, continuousStream = true,
    )

    private fun word(text: String) = RerankWord(
        text = text, weight = 0.0, codeSize = text.length, matchingCodeSize = text.length,
        commitCount = 0, qualityLen = 0.0, codeStart = 0, codeEnd = text.length,
    )

    private fun sentence(index: Int, text: String) = RerankCandidate(
        index = index, text = text, comment = "", type = "sentence", quality = 0.0,
        isSentence = true, sentenceWeight = 0.0, sentenceStart = 0, sentenceEnd = text.length,
        words = listOf(word(text)),
    )

    @Test fun `句首用逗号边界前缀且不给前缀打分`() {
        val page = RerankPage(0, listOf(sentence(0, "明天去玩"), sentence(1, "今天去玩")))
        var sequences: Array<IntArray>? = null
        var starts: IntArray? = null
        val model = RerankPredictiveLmModel(vocab) { seqs, s -> sequences = seqs; starts = s; doubleArrayOf(-3.0, -4.0) }
        val ctx = RerankRequestContext("", true, false, "mingtianquwan", "rime_ice")
        val scores = model.score(CandidateRerankModelRequest(page, ctx))!!
        assertEquals(mapOf(0 to -3.0, 1 to -4.0), scores)
        assertArrayEquals(intArrayOf(6, 4, 12, 13), sequences!![0])
        assertArrayEquals(intArrayOf(6, 7, 12, 13), sequences!![1])
        assertArrayEquals(intArrayOf(0, 0), starts)
    }

    @Test fun `续写使用前文尾部且候选首 token 作为首个预测目标`() {
        val page = RerankPage(0, listOf(sentence(0, "公园"), sentence(1, "公原")))
        var sequences: Array<IntArray>? = null
        var starts: IntArray? = null
        val model = RerankPredictiveLmModel(vocab) { seqs, s -> sequences = seqs; starts = s; doubleArrayOf(-1.0, -2.0) }
        val ctx = RerankRequestContext("我们", false, false, "gongyuan", "rime_ice")
        assertEquals(mapOf(0 to -1.0, 1 to -2.0), model.score(CandidateRerankModelRequest(page, ctx)))
        assertArrayEquals(intArrayOf(10, 11, 5), sequences!![0])
        assertArrayEquals(intArrayOf(10, 11, 16), sequences!![1])
        assertArrayEquals(intArrayOf(1, 1), starts)
    }

    @Test fun `长前文只保留能放进64 token的尾部`() {
        val page = RerankPage(0, listOf(sentence(0, "明天"), sentence(1, "今天")))
        var sequences: Array<IntArray>? = null
        var starts: IntArray? = null
        val model = RerankPredictiveLmModel(vocab) { seqs, s -> sequences = seqs; starts = s; doubleArrayOf(-1.0, -2.0) }
        val ctx = RerankRequestContext("我".repeat(80), false, false, "mingtian", "rime_ice")
        model.score(CandidateRerankModelRequest(page, ctx))!!
        assertEquals(64, sequences!![0].size)
        assertEquals(62, starts!![0])
        assertArrayEquals(intArrayOf(10, 4), sequences!![0].takeLast(2).toIntArray())
    }

    @Test fun `候选过长空候选或无效分数返回回退`() {
        val long = RerankPage(0, listOf(sentence(0, "我".repeat(64)), sentence(1, "今天")))
        val model = RerankPredictiveLmModel(vocab) { _, _ -> doubleArrayOf(-1.0, -2.0) }
        val ctx = RerankRequestContext("", true, false, "x", "rime_ice")
        assertNull(model.score(CandidateRerankModelRequest(long, ctx)))
        val oov = RerankPage(0, listOf(sentence(0, "X"), sentence(1, "今天")))
        assertNull(model.score(CandidateRerankModelRequest(oov, ctx)))
        val page = RerankPage(0, listOf(sentence(0, "明天"), sentence(1, "今天")))
        assertNull(RerankPredictiveLmModel(vocab) { _, _ -> null }.score(CandidateRerankModelRequest(page, ctx)))
        assertNull(RerankPredictiveLmModel(vocab) { _, _ -> doubleArrayOf(Double.NaN, -1.0) }.score(CandidateRerankModelRequest(page, ctx)))
        assertNull(RerankPredictiveLmModel(vocab) { _, _ -> doubleArrayOf(-1.0) }.score(CandidateRerankModelRequest(page, ctx)))
    }
}
