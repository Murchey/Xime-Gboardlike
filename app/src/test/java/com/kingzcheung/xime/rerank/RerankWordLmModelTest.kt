package com.kingzcheung.xime.rerank

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RerankWordLmModelTest {
    // 词表：词 id 4..，字 id 10..，另有重叠词用于最长匹配。
    private val vocab = RerankVocabulary(
        words = mapOf("我们" to 4, "一起去" to 5, "一起" to 7, "今天" to 6),
        chars = mapOf("我" to 10, "们" to 11, "今" to 12, "天" to 13, "气" to 14, "一" to 15, "起" to 16, "去" to 17),
        maxWordChars = 3,
        bosId = 1,
        eosId = 2,
        unkId = 3,
    )

    private fun word(text: String) = RerankWord(
        text = text, weight = 0.0, codeSize = text.length, matchingCodeSize = text.length,
        commitCount = 0, qualityLen = 0.0, codeStart = 0, codeEnd = text.length,
    )

    private fun sentence(index: Int, text: String, weight: Double = 0.0) = RerankCandidate(
        index = index, text = text, comment = "", type = "sentence", quality = 0.0,
        isSentence = true, sentenceWeight = weight, sentenceStart = 0, sentenceEnd = text.length,
        words = listOf(word(text)),
    )

    @Test fun `最长匹配优先并回退单字与 UNK`() {
        assertArrayEquals(intArrayOf(4, 5), vocab.tokenize("我们一起去"))
        assertArrayEquals(intArrayOf(6, 14), vocab.tokenize("今天气"))
        assertArrayEquals(intArrayOf(3, 10), vocab.tokenize("X我"))
        assertArrayEquals(IntArray(0), vocab.tokenize(""))
    }

    @Test fun `句首无前文，续写拼接前文尾部且只给候选和 EOS 打分`() {
        val start = RerankWordLmSequenceBuilder.build(vocab, IntArray(0), "我们今天")!!
        assertArrayEquals(intArrayOf(1, 4, 6, 2), start.ids)
        assertEquals(0, start.scoreStart)

        val continuation = RerankWordLmSequenceBuilder.build(vocab, intArrayOf(4, 12), "天气")!!
        assertArrayEquals(intArrayOf(1, 4, 12, 13, 14, 2), continuation.ids)
        assertEquals(2, continuation.scoreStart)
    }

    @Test fun `超过48 token输入时从左侧截断前文并保留完整候选`() {
        val ctx = IntArray(80) { 10 + (it % 5) }
        val text = "一".repeat(2)
        val seq = RerankWordLmSequenceBuilder.build(vocab, ctx, text)!!
        assertEquals(49, seq.ids.size)
        assertEquals(1, seq.ids[0])
        assertEquals(2, seq.ids.last())
        assertEquals(45, seq.scoreStart)
        assertEquals(ctx.takeLast(45), seq.ids.slice(1 until 46))
    }

    @Test fun `超长候选或空候选返回 null`() {
        assertNull(RerankWordLmSequenceBuilder.build(vocab, IntArray(0), ""))
        assertNull(RerankWordLmSequenceBuilder.build(vocab, IntArray(0), "一".repeat(48)))
        val ok = RerankWordLmSequenceBuilder.build(vocab, IntArray(0), "一".repeat(47))
        assertEquals(49, ok!!.ids.size)
        assertEquals(1, ok.ids.first())
        assertEquals(2, ok.ids.last())
    }

    @Test fun `适配器只给整句候选打分并按原页 index 返回`() {
        val page = RerankPage(
            0,
            listOf(
                RerankCandidate(0, "短语", "", "phrase", 0.0, false),
                sentence(1, "我们今天", 0.0),
                sentence(2, "今天天气", 0.0),
            ),
        )
        var captured: Array<IntArray>? = null
        var capturedStarts: IntArray? = null
        val model = RerankWordLmModel(vocab) { sequences, starts ->
            captured = sequences
            capturedStarts = starts
            doubleArrayOf(-1.5, -2.0)
        }
        val ctx = RerankRequestContext("你好。", true, false, "jintian", "rime_ice")
        val scores = model.score(CandidateRerankModelRequest(page, ctx))!!
        assertEquals(mapOf(1 to -1.5, 2 to -2.0), scores)
        assertEquals(2, captured!!.size)
        assertArrayEquals(intArrayOf(0, 0), capturedStarts)
        // 词表里没有「你好」，句首首 token 仍应是 BOS 后直接跟候选。
        assertEquals(1, captured!![0][0])
        assertEquals(2, captured!![0].last())
    }

    @Test fun `上游直接词表解析为连续流并跳过未登录字符`() {
        val json = "{\"[PAD]\":0,\"[BOS]\":1,\"[EOS]\":2,\"[UNK]\":3,\"我们\":4,\"我\":10,\"们\":11,\"，\":6}"
        val market = RerankVocabulary.fromJson(json)!!
        assertEquals(true, market.continuousStream)
        assertEquals(true, market.skipUnknown)
        assertArrayEquals(intArrayOf(4), market.tokenize("我们"))
        assertArrayEquals(intArrayOf(4, 10), market.tokenize("我们X我"))
        val nested = RerankVocabulary.fromJson("{\"vocab\":{\"[BOS]\":1,\"我们\":4,\"我\":10,\"们\":11}}")!!
        assertEquals(false, nested.continuousStream)
        assertArrayEquals(intArrayOf(10, 3, 11), nested.tokenize("我X们"))
    }

    @Test fun `续写时传递前文 token，异常或缺失分数回退`() {
        val page = RerankPage(0, listOf(sentence(0, "天气"), sentence(1, "今天")))
        val ctx = RerankRequestContext("我们", false, false, "tianqi", "rime_ice")
        var capturedStarts: IntArray? = null
        val okModel = RerankWordLmModel(vocab) { _, starts ->
            capturedStarts = starts
            doubleArrayOf(-1.0, -2.0)
        }
        assertEquals(mapOf(0 to -1.0, 1 to -2.0), okModel.score(CandidateRerankModelRequest(page, ctx)))
        assertArrayEquals(intArrayOf(1, 1), capturedStarts)

        val nullModel = RerankWordLmModel(vocab) { _, _ -> null }
        assertNull(nullModel.score(CandidateRerankModelRequest(page, ctx)))
        val shortModel = RerankWordLmModel(vocab) { _, _ -> doubleArrayOf(-1.0) }
        assertNull(shortModel.score(CandidateRerankModelRequest(page, ctx)))
        val nanModel = RerankWordLmModel(vocab) { _, _ -> doubleArrayOf(Double.NaN, -1.0) }
        assertNull(nanModel.score(CandidateRerankModelRequest(page, ctx)))
    }
}
