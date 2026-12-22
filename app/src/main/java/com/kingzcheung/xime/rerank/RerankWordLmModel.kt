package com.kingzcheung.xime.rerank

import com.kingzcheung.xime.util.FileLogger

/** 构造 LM 输入：完整序列为 [BOS] + 前文 token + 候选 token + [EOS]，input 去掉最后一个 EOS。 */
internal object RerankWordLmSequenceBuilder {
    const val MAX_INPUT_TOKENS = 48

    data class Sequence(val ids: IntArray, val scoreStart: Int)

    fun build(vocabulary: RerankVocabulary, contextTokens: IntArray, candidateText: String): Sequence? {
        val wordTokens = vocabulary.tokenize(candidateText)
        if (wordTokens.isEmpty()) return null
        if (1 + wordTokens.size > MAX_INPUT_TOKENS) return null
        val maxContext = (MAX_INPUT_TOKENS - 1 - wordTokens.size).coerceAtLeast(0)
        val contextSize = minOf(contextTokens.size, maxContext)
        val full = IntArray(1 + contextSize + wordTokens.size + 1)
        full[0] = vocabulary.bosId
        var pos = 1
        for (k in contextTokens.size - contextSize until contextTokens.size) full[pos++] = contextTokens[k]
        for (id in wordTokens) full[pos++] = id
        full[pos] = vocabulary.eosId
        return Sequence(full, contextSize)
    }
}

/** 词级 GRU LM 候选打分适配器：交给内核的模型分数是候选 token（含 EOS）的总 logprob（序列对数概率），越大越自然。 */
internal class RerankWordLmModel(
    private val vocabulary: RerankVocabulary,
    private val scorer: (Array<IntArray>, IntArray) -> DoubleArray? = { sequences, starts ->
        RerankMnnNative.score(sequences, starts)
    },
) : CandidateRerankModel {
    override fun score(request: CandidateRerankModelRequest): Map<Int, Double>? {
        val candidates = request.page.candidates.filter { it.isSentence && it.words.isNotEmpty() }
        if (candidates.size < 2) return null
        val contextTokens = if (request.context.isSentenceStart) {
            IntArray(0)
        } else {
            vocabulary.tokenize(request.context.precedingText.trimEnd())
        }
        val sequences = ArrayList<IntArray>(candidates.size)
        val starts = IntArray(candidates.size)
        for ((i, candidate) in candidates.withIndex()) {
            val sequence = RerankWordLmSequenceBuilder.build(vocabulary, contextTokens, candidate.text)
            if (sequence == null) {
                FileLogger.w(TAG, "sequence build failed textLen=${candidate.text.length}")
                return null
            }
            sequences.add(sequence.ids)
            starts[i] = sequence.scoreStart
        }
        val scores = scorer(sequences.toTypedArray(), starts)
        if (scores == null) {
            FileLogger.w(TAG, "MNN native score failed candidates=${candidates.size}")
            return null
        }
        if (scores.size != candidates.size || scores.any { !it.isFinite() }) {
            FileLogger.w(TAG, "MNN native score invalid size=${scores.size} expected=${candidates.size}")
            return null
        }
        return candidates.mapIndexed { i, candidate -> candidate.index to scores[i] }.toMap()
    }

    private companion object {
        const val TAG = "RerankWordLmModel"
    }
}
