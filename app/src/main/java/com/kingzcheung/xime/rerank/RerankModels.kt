package com.kingzcheung.xime.rerank

import org.json.JSONObject

/** 整句候选里一个词条的原生路径信息（只读快照）。 */
data class RerankWord(
    val text: String,
    val weight: Double,
    val codeSize: Int,
    val matchingCodeSize: Int,
    val commitCount: Int,
    val qualityLen: Double,
    val codeStart: Int,
    val codeEnd: Int,
) {
    val codeLength: Int get() = (codeEnd - codeStart).coerceAtLeast(0)
    val isSingleChar: Boolean get() = text.length <= 1
    val isExactMatch: Boolean get() = matchingCodeSize == 0 || matchingCodeSize == codeSize
}

/** 当前候选页中的一个候选；整句候选带分词/词路径。index 为 Rime 当前页内索引。 */
data class RerankCandidate(
    val index: Int,
    val text: String,
    val comment: String,
    val type: String,
    val quality: Double,
    val isSentence: Boolean,
    val sentenceWeight: Double = 0.0,
    val sentenceStart: Int = 0,
    val sentenceEnd: Int = 0,
    val words: List<RerankWord> = emptyList(),
) {
    val sentenceCharLength: Int get() = words.sumOf { it.text.length }
}

data class RerankPage(
    val page: Int,
    val candidates: List<RerankCandidate>,
) {
    val sentenceIndices: List<Int> get() = candidates.filter { it.isSentence && it.words.isNotEmpty() }.map { it.index }
}

/** 解析 rime_jni nativeGetRerankPageJson 的输出；任何字段异常都回退为 null（调用方保持原排序）。 */
object RerankPageParser {
    fun parse(json: String): RerankPage? {
        if (json.isBlank()) return null
        return runCatching {
            val root = JSONObject(json)
            val arr = root.optJSONArray("candidates") ?: return@runCatching null
            val out = ArrayList<RerankCandidate>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: return@runCatching null
                val isSentence = o.optBoolean("isSentence", false)
                val words = if (isSentence) parseWords(o) else emptyList()
                out += RerankCandidate(
                    index = o.optInt("index", i),
                    text = o.optString("text", ""),
                    comment = o.optString("comment", ""),
                    type = o.optString("type", ""),
                    quality = finite(o.optDouble("quality", 0.0)),
                    isSentence = isSentence,
                    sentenceWeight = finite(o.optDouble("sentenceWeight", 0.0)),
                    sentenceStart = o.optInt("sentenceStart", 0),
                    sentenceEnd = o.optInt("sentenceEnd", 0),
                    words = words,
                )
            }
            RerankPage(page = root.optInt("page", 0), candidates = out)
        }.getOrNull()
    }

    private fun parseWords(o: JSONObject): List<RerankWord> {
        val arr = o.optJSONArray("words") ?: return emptyList()
        val out = ArrayList<RerankWord>(arr.length())
        for (i in 0 until arr.length()) {
            val w = arr.optJSONObject(i) ?: continue
            out += RerankWord(
                text = w.optString("text", ""),
                weight = finite(w.optDouble("weight", 0.0)),
                codeSize = w.optInt("codeSize", 0),
                matchingCodeSize = w.optInt("matchingCodeSize", 0),
                commitCount = w.optInt("commitCount", 0),
                qualityLen = finite(w.optDouble("qualityLen", 0.0)),
                codeStart = w.optInt("codeStart", 0),
                codeEnd = w.optInt("codeEnd", 0),
            )
        }
        return out
    }

    private fun finite(v: Double): Double = if (v.isFinite()) v else 0.0
}
