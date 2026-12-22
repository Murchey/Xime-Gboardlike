package com.kingzcheung.xime.personalngram

import org.json.JSONObject
import kotlin.math.ln

/** 个人 N-gram 只保留中文汉字字符；其它字符作为边界分隔。 */
object PersonalNgramText {
    fun isCjk(codePoint: Int): Boolean =
        codePoint in 0x3400..0x4DBF ||
            codePoint in 0x4E00..0x9FFF ||
            codePoint in 0xF900..0xFAFF ||
            codePoint in 0x20000..0x2A6DF ||
            codePoint in 0x2A700..0x2EBEF ||
            codePoint in 0x30000..0x323AF

    fun cjkOnly(text: String): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (isCjk(cp)) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }
}

data class PersonalNgramStats(
    val sentenceCount: Int,
    val charCount: Int,
    val trainedAt: Long,
)

/** 字符级 3-gram 语言模型；分数为候选汉字序列的平均 log 概率（越大越好）。 */
data class PersonalNgramModel(
    val sentenceCount: Int,
    val charCount: Int,
    val trainedAt: Long,
    val uni: Map<String, Int>,
    val bi: Map<String, Int>,
    val tri: Map<String, Int>,
) {
    fun score(text: String): Double? {
        val chars = PersonalNgramText.cjkOnly(text)
        if (chars.isEmpty() || uni.isEmpty()) return null
        val tokens = ArrayList<String>(chars.length + 3)
        tokens.add(START)
        tokens.add(START)
        chars.forEach { tokens.add(it.toString()) }
        tokens.add(END)
        val totalUni = uni.values.sumOf { it.toDouble() }
        if (totalUni <= 0.0) return null
        val vocabSize = uni.size + 1
        var totalLogProb = 0.0
        var scored = 0
        for (i in 2 until tokens.size) {
            val a = tokens[i - 2]
            val b = tokens[i - 1]
            val c = tokens[i]
            val p1 = ((uni[c] ?: 0) + 0.5) / (totalUni + 0.5 * vocabSize)
            val p2 = ((bi[key(b, c)] ?: 0) + 2.0 * p1) / ((uni[b] ?: 0) + 2.0)
            val p3 = ((tri[key(a, b, c)] ?: 0) + 2.0 * p2) / ((bi[key(a, b)] ?: 0) + 2.0)
            totalLogProb += ln(p3.coerceAtLeast(1e-12))
            scored++
        }
        return if (scored > 0) totalLogProb / scored else null
    }

    fun toJson(): String {
        val root = JSONObject()
        root.put("version", VERSION)
        root.put("sentences", sentenceCount)
        root.put("chars", charCount)
        root.put("trainedAt", trainedAt)
        root.put("uni", JSONObject(uni as Map<*, *>))
        root.put("bi", JSONObject(bi as Map<*, *>))
        root.put("tri", JSONObject(tri as Map<*, *>))
        return root.toString()
    }

    companion object {
        const val VERSION = 1
        private const val START = "<s>"
        private const val END = "</s>"
        private const val SEP = "\u0001"

        private fun key(vararg parts: String): String = parts.joinToString(SEP)

        fun train(sentences: List<String>, trainedAt: Long): PersonalNgramModel? {
            val uni = HashMap<String, Int>()
            val bi = HashMap<String, Int>()
            val tri = HashMap<String, Int>()
            var sentenceCount = 0
            var charCount = 0
            for (raw in sentences) {
                val chars = PersonalNgramText.cjkOnly(raw)
                if (chars.isEmpty()) continue
                sentenceCount++
                charCount += chars.length
                val tokens = ArrayList<String>(chars.length + 3)
                tokens.add(START)
                tokens.add(START)
                chars.forEach { tokens.add(it.toString()) }
                tokens.add(END)
                for (tok in tokens) uni[tok] = (uni[tok] ?: 0) + 1
                for (i in 1 until tokens.size) {
                    val bk = key(tokens[i - 1], tokens[i])
                    bi[bk] = (bi[bk] ?: 0) + 1
                }
                for (i in 2 until tokens.size) {
                    val tk = key(tokens[i - 2], tokens[i - 1], tokens[i])
                    tri[tk] = (tri[tk] ?: 0) + 1
                }
            }
            if (sentenceCount == 0 || charCount == 0) return null
            return PersonalNgramModel(sentenceCount, charCount, trainedAt, uni, bi, tri)
        }

        fun fromJson(raw: String): PersonalNgramModel? = runCatching {
            val root = JSONObject(raw)
            if (root.optInt("version", 0) != VERSION) return@runCatching null
            val sentences = root.optInt("sentences", 0)
            val chars = root.optInt("chars", 0)
            val trainedAt = root.optLong("trainedAt", 0L)
            if (sentences < 0 || chars < 0 || trainedAt < 0L) return@runCatching null
            val uni = root.optJSONObject("uni")?.toStringMap() ?: return@runCatching null
            val bi = root.optJSONObject("bi")?.toStringMap() ?: return@runCatching null
            val tri = root.optJSONObject("tri")?.toStringMap() ?: return@runCatching null
            if (uni.isEmpty() || uni.values.sumOf { it.toLong() } <= 0L) return@runCatching null
            if (uni.values.any { it < 0 } || bi.values.any { it < 0 } || tri.values.any { it < 0 }) return@runCatching null
            PersonalNgramModel(
                sentenceCount = sentences,
                charCount = chars,
                trainedAt = trainedAt,
                uni = uni,
                bi = bi,
                tri = tri,
            )
        }.getOrNull()

        private fun JSONObject.toStringMap(): Map<String, Int> {
            val out = HashMap<String, Int>()
            val keys = keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = optInt(k, 0)
            }
            return out
        }
    }
}
