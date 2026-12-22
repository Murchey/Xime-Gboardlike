package com.kingzcheung.xime.rerank

import kotlin.math.sqrt

data class RerankRequestContext(
    val precedingText: String,
    val isSentenceStart: Boolean,
    val isPaused: Boolean,
    val input: String,
    val schemaId: String,
)

object RerankContextFactory {
    private const val SENTENCE_END = "。！？!?.;；…"
    private const val CLOSING = "”’」』）)】》\"'"

    /** 只保留最近若干字；换行变空格，避免把跨行上下文当作连续词。 */
    fun normalizeTail(raw: String): String =
        raw.replace('\r', ' ').replace('\n', ' ').takeLast(CandidateRerankConfig.MAX_PRECEDING_CHARS)

    fun isSentenceStart(precedingTail: String): Boolean {
        val t = precedingTail.trimEnd()
        if (t.isEmpty()) return true
        var i = t.lastIndex
        while (i >= 0 && t[i] in CLOSING) i--
        return i < 0 || t[i] in SENTENCE_END
    }

    fun build(precedingRaw: String, input: String, schemaId: String, isPaused: Boolean): RerankRequestContext {
        val tail = normalizeTail(precedingRaw)
        return RerankRequestContext(
            precedingText = tail,
            isSentenceStart = isSentenceStart(tail),
            isPaused = isPaused,
            input = input,
            schemaId = schemaId,
        )
    }
}

data class RerankFusionWeights(
    /** Rime 自身整句权重的页内标准化先验；大于 0 表示保留 Rime 的排序方向。 */
    val baseWeight: Double = 0.50,
    /** 未来自训 MNN 模型分数的权重；无模型时此项不参与。 */
    val modelWeight: Double = 1.0,
    /** 本机个人 N-gram 模型分数的权重；无个人模型时此项不参与。 */
    val personalNgramWeight: Double = 1.0,
    /** 词条词典权重在句内的均值（页内标准化），偏好词典证据更强的分词。 */
    val wordQualityWeight: Double = 0.12,
    /** 更少词（更长词典词）方向，页内标准化。 */
    val fewerWordsWeight: Double = 0.10,
    /** 候选词与已上屏前文重合的比例；句首不使用。 */
    val contextOverlapWeight: Double = 0.35,
    /** 单字词比例（负值表示轻微不偏好碎词）；实验值，待真实回放校准。 */
    val singleCharWeight: Double = -0.04,
    /** 未停顿（每次按键热路径）仅在明显更优时替换首选，减少抖动。 */
    val activeMargin: Double = 0.12,
    /** 用户停顿后重排的替换门槛更低，仍保留原序当模型缺失/无改善。 */
    val pauseMargin: Double = 0.04,
)

data class RerankFeatures(
    val wordCount: Int,
    val singleCharRatio: Double,
    val meanWordWeight: Double,
    val contextOverlap: Double,
)

data class RerankScoredCandidate(
    val index: Int,
    val score: Double,
    val baseZ: Double,
    val modelZ: Double?,
    val features: RerankFeatures,
)

/**
 * 自训重排的可测试纯函数排序层。
 * 当前只提供自有特征的保守基线 + 预留 modelZ 融合；权重/模型阈值待 MNN 到位后用回放集校准。
 */
object CandidateRerankEngine {
    private val DEFAULT_WEIGHTS = RerankFusionWeights()

    fun order(
        page: RerankPage,
        context: RerankRequestContext,
        modelScores: Map<Int, Double>? = null,
        weights: RerankFusionWeights = DEFAULT_WEIGHTS,
        personalScores: Map<Int, Double>? = null,
    ): List<Int>? {
        val sentenceCandidates = page.candidates.filter { it.isSentence && it.words.isNotEmpty() }
        if (sentenceCandidates.size < 2) return null
        val modelZ: DoubleArray = if (modelScores == null) DoubleArray(0) else modelStandardized(sentenceCandidates, modelScores) ?: return null
        val personalZ: DoubleArray = if (personalScores == null) DoubleArray(0) else modelStandardized(sentenceCandidates, personalScores) ?: DoubleArray(0)
        val baseZ = standardize(sentenceCandidates.map { it.sentenceWeight })
        val wordQualityZ = standardize(sentenceCandidates.map { candidate ->
            candidate.words.sumOf { it.weight } / candidate.words.size
        })
        val fewerWordsZ = standardize(sentenceCandidates.map { -it.words.size.toDouble() })
        val scored = sentenceCandidates.mapIndexed { i, candidate ->
            val singleRatio = candidate.words.count { it.isSingleChar }.toDouble() / candidate.words.size
            val overlap = if (context.isSentenceStart) 0.0 else {
                val hits = candidate.words.count { it.text.length >= 2 && context.precedingText.contains(it.text) }
                hits.toDouble() / candidate.words.size
            }
            val features = RerankFeatures(
                wordCount = candidate.words.size,
                singleCharRatio = singleRatio,
                meanWordWeight = candidate.words.sumOf { it.weight } / candidate.words.size,
                contextOverlap = overlap,
            )
            val mz = if (modelZ.isNotEmpty()) modelZ[i] else null
            val pz = if (personalZ.isNotEmpty()) personalZ[i] else null
            val score = weights.baseWeight * baseZ[i] +
                weights.wordQualityWeight * wordQualityZ[i] +
                weights.fewerWordsWeight * fewerWordsZ[i] +
                weights.singleCharWeight * singleRatio +
                weights.contextOverlapWeight * overlap +
                (if (mz != null) weights.modelWeight * mz else 0.0) +
                (if (pz != null) weights.personalNgramWeight * pz else 0.0)
            RerankScoredCandidate(candidate.index, score, baseZ[i], mz, features)
        }
        val originalBest = scored.minByOrNull { it.index } ?: return null
        val sorted = scored.sortedWith(compareByDescending<RerankScoredCandidate> { it.score }.thenBy { it.index })
        val newBest = sorted.first()
        if (newBest.index == originalBest.index) return null
        val margin = if (context.isPaused) weights.pauseMargin else weights.activeMargin
        if (newBest.score - originalBest.score < margin) return null
        val replacement = sorted.map { it.index }
        val positions = page.candidates.indices.filter {
            val c = page.candidates[it]
            c.isSentence && c.words.isNotEmpty()
        }
        if (positions.size != replacement.size) return null
        val result = page.candidates.indices.toMutableList()
        positions.forEachIndexed { i, position -> result[position] = replacement[i] }
        return result
    }

    private fun modelStandardized(candidates: List<RerankCandidate>, scores: Map<Int, Double>?): DoubleArray? {
        if (scores == null) return null
        val values = candidates.map { scores[it.index] ?: return null }
        if (values.any { !it.isFinite() }) return null
        return standardize(values)
    }

    /** 页内 z-score；全相等时退化为原始先后名次（更稳定地保留原序）。 */
    private fun standardize(values: List<Double>): DoubleArray {
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / values.size
        val sd = sqrt(variance)
        if (!sd.isFinite() || sd < 1e-9) return DoubleArray(values.size) { -it.toDouble() }
        return DoubleArray(values.size) { ((values[it] - mean) / sd).coerceIn(-4.0, 4.0) }
    }
}
