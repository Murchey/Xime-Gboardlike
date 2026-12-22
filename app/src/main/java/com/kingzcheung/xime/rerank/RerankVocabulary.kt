package com.kingzcheung.xime.rerank

import org.json.JSONObject

/**
 * 与训练脚本 Tokenizer 对齐的词表/最长匹配分词：词表多字词优先，未命中回退单字。
 * 自训词级词表为 {"vocab": {...}}，未知字回退 [UNK]；上游联想词表为顶层直接映射，未登录字跳过。
 */
internal data class RerankVocabulary(
    val words: Map<String, Int>,
    val chars: Map<String, Int>,
    val maxWordChars: Int,
    val bosId: Int,
    val eosId: Int,
    val unkId: Int,
    val skipUnknown: Boolean = false,
    val continuousStream: Boolean = false,
) {
    fun tokenize(text: String): IntArray {
        if (text.isEmpty()) return IntArray(0)
        val cps = text.codePoints().toArray()
        val pieces = Array(cps.size) { String(Character.toChars(cps[it])) }
        val out = ArrayList<Int>(cps.size)
        var i = 0
        while (i < pieces.size) {
            var matched = 0
            var matchedId = -1
            val maxLen = minOf(maxWordChars, pieces.size - i)
            for (len in maxLen downTo 2) {
                val token = buildString(len * 2) {
                    for (offset in 0 until len) append(pieces[i + offset])
                }
                val id = words[token]
                if (id != null) {
                    matched = len
                    matchedId = id
                    break
                }
            }
            if (matched > 0) {
                out.add(matchedId)
                i += matched
            } else {
                val id = chars[pieces[i]]
                if (id != null) {
                    out.add(id)
                } else if (!skipUnknown) {
                    out.add(unkId)
                }
                i++
            }
        }
        return out.toIntArray()
    }

    companion object {
        private val SPECIALS = setOf("[PAD]", "[BOS]", "[EOS]", "[UNK]")

        fun fromJson(json: String): RerankVocabulary? = runCatching {
            val root = JSONObject(json)
            val nested = root.optJSONObject("vocab")
            val vocab = nested ?: root
            val direct = nested == null
            val words = HashMap<String, Int>()
            val chars = HashMap<String, Int>()
            var maxWordChars = 0
            val keys = vocab.keys()
            while (keys.hasNext()) {
                val token = keys.next()
                if (token in SPECIALS) continue
                val id = vocab.getInt(token)
                val length = token.codePointCount(0, token.length)
                if (length == 1) {
                    chars[token] = id
                } else if (length >= 2) {
                    words[token] = id
                    if (length > maxWordChars) maxWordChars = length
                }
            }
            if (chars.isEmpty() || words.isEmpty()) return@runCatching null
            RerankVocabulary(
                words = words,
                chars = chars,
                maxWordChars = maxWordChars,
                bosId = vocab.optInt("[BOS]", 1),
                eosId = vocab.optInt("[EOS]", 2),
                unkId = vocab.optInt("[UNK]", 3),
                skipUnknown = direct,
                continuousStream = direct,
            )
        }.getOrNull()
    }
}
