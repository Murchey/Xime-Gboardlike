package com.kingzcheung.xime.rerank

import com.kingzcheung.xime.util.FileLogger

/**
 * 上游 predictive-text v3 联想模型的候选重排适配器。
 * 模型合同：连续 token 流、无 BOS/EOS，上限 64 token；句首用“，”作为边界前缀，只对候选 token 求总 logprob。
 */
internal class RerankPredictiveLmModel(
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
        val boundaryId = BOUNDARY_TOKENS.firstNotNullOfOrNull { vocabulary.chars[it] } ?: return null
        val sequences = ArrayList<IntArray>(candidates.size)
        val starts = IntArray(candidates.size)
        for ((i, candidate) in candidates.withIndex()) {
            val candidateTokens = vocabulary.tokenize(candidate.text)
            if (candidateTokens.isEmpty()) return null
            val maxPrefix = MAX_SEQUENCE_TOKENS - candidateTokens.size
            if (maxPrefix < 1) return null
            val prefix = if (contextTokens.isNotEmpty()) {
                contextTokens.copyOfRange(contextTokens.size - minOf(contextTokens.size, maxPrefix), contextTokens.size)
            } else {
                intArrayOf(boundaryId)
            }
            val sequence = IntArray(prefix.size + candidateTokens.size)
            System.arraycopy(prefix, 0, sequence, 0, prefix.size)
            System.arraycopy(candidateTokens, 0, sequence, prefix.size, candidateTokens.size)
            sequences.add(sequence)
            // JNI 从 scoreStarts[i] + 1 起算目标，因此指向候选首 token 的前一个位置。
            starts[i] = prefix.size - 1
        }
        val scores = scorer(sequences.toTypedArray(), starts)
        if (scores == null) {
            FileLogger.w(TAG, "MNN predictive score failed candidates=${candidates.size}")
            return null
        }
        if (scores.size != candidates.size || scores.any { !it.isFinite() }) {
            FileLogger.w(TAG, "MNN predictive score invalid size=${scores.size} expected=${candidates.size}")
            return null
        }
        return candidates.mapIndexed { i, candidate -> candidate.index to scores[i] }.toMap()
    }

    companion object {
        const val MAX_SEQUENCE_TOKENS = 64
        private val BOUNDARY_TOKENS = listOf("，", "。")
        private const val TAG = "RerankPredictiveLmModel"
    }
}
