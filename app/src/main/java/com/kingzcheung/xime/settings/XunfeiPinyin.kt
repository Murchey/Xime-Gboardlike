package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.util.FileLogger

/**
 * 为没有拼音码的讯飞词条生成连写全拼。
 *
 * 字表来自随包的 `pinyin_simp.dict.yaml` 单字表；同一字有多个读音时按词频取常用读音。
 * 如果当前 Rime 会话能反查到整词拼音（如“银行”），优先使用整词结果，反查不到再逐字兜底。
 */
object XunfeiPinyin {
    private const val TAG = "XunfeiPinyin"
    private const val ASSET = "rime/pinyin_simp.dict.yaml"
    private val WHITESPACE = Regex("\\s+")

    @Volatile
    private var cached: Map<Char, List<String>>? = null

    /** 读取并缓存单字读音表（按权重从高到低）。 */
    fun readings(context: Context): Map<Char, List<String>> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val loaded = runCatching {
                context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).useLines { parseReadings(it) }
            }.getOrElse { e ->
                FileLogger.w(TAG, "load $ASSET failed: ${e.message}")
                emptyMap()
            }
            cached = loaded
            return loaded
        }
    }

    /** 解析 `pinyin_simp.dict.yaml` 的单字条目：词、码、权重。 */
    internal fun parseReadings(lines: Sequence<String>): Map<Char, List<String>> {
        val weights = HashMap<Char, HashMap<String, Int>>()
        var inData = false
        for (raw in lines) {
            val line = raw.trim()
            if (!inData) {
                if (line == "...") inData = true
                continue
            }
            if (line.isEmpty() || line.startsWith("#")) continue
            val cols = line.split('\t')
            if (cols.size < 2) continue
            val word = cols[0]
            if (word.length != 1) continue
            val code = normalizeSyllable(cols[1].lowercase())
            if (code.isEmpty() || code.any { it !in 'a'..'z' }) continue
            val weight = cols.getOrNull(2)?.toIntOrNull() ?: 0
            val map = weights.getOrPut(word[0]) { HashMap() }
            if (weight > (map[code] ?: Int.MIN_VALUE)) map[code] = weight
        }
        return weights.mapValues { (_, map) ->
            map.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { it.key }
        }
    }

    /** pinyin_simp 字表把 üe 写作 lue/nue，Rime 主流方案写作 lve/nve；统一为后者。 */
    internal fun normalizeSyllable(syllable: String): String = when (syllable) {
        "lue" -> "lve"
        "nue" -> "nve"
        else -> syllable
    }

    /** 逐字取最高频读音并用空格分隔；非中文/英文或字表缺字返回 null。 */
    internal fun fallbackCode(word: String, readings: Map<Char, List<String>>): String? {
        if (word.isEmpty()) return null
        if (word.all { it in 'a'..'z' || it in 'A'..'Z' }) return word.lowercase()
        val syllables = ArrayList<String>(word.length)
        for (ch in word) {
            val reading = readings[ch]?.firstOrNull() ?: return null
            syllables += reading
        }
        return syllables.joinToString(" ")
    }

    /**
     * 从 Rime 反查结果里选一组读音（结果是若干组以空格分隔的拼音）。
     * 只接受每一字都能在字表里找到的读音组，多组时取常用字权重排名之和最小的一组。
     */
    internal fun chooseLookupCode(
        word: String,
        lookup: String,
        readings: Map<Char, List<String>>,
    ): String? {
        if (word.isEmpty()) return null
        val tokens = lookup.trim().lowercase().split(WHITESPACE)
            .filter { it.isNotEmpty() }
            .map { normalizeSyllable(it) }
        if (tokens.isEmpty() || tokens.size % word.length != 0) return null
        val chars = word.toList()
        val groups = tokens.chunked(chars.size)
        val scored = groups.mapNotNull { group ->
            val ranks = group.mapIndexed { i, syllable ->
                readings[chars[i]]?.indexOf(syllable) ?: -1
            }
            if (ranks.any { it < 0 }) null else group to ranks.sum()
        }
        return scored.minByOrNull { it.second }?.first?.joinToString(" ")
    }
}
