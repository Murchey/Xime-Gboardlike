package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.util.FileLogger

/**
 * 五笔 Z 键拼音反查的候选来源。
 *
 * 五笔方案的词典只有字根编码，Rime 的旁路查询无法按全拼出词；这里读取随包的
 * pinyin_simp 词表，建立“无空格全拼 -> 词条（按权重排序）”的只读索引。
 */
object WubiPinyinReverse {
    private const val TAG = "WubiPinyinReverse"
    private const val ASSET = "rime/pinyin_simp.dict.yaml"

    data class Word(val text: String, val weight: Int)

    @Volatile
    private var cached: Map<String, List<Word>>? = null

    /** 查询完整全拼，返回按词频权重排序的词条。 */
    fun lookup(context: Context, query: String, limit: Int = 50): List<String> {
        if (query.isBlank()) return emptyList()
        val key = normalizeQuery(query)
        if (key.isEmpty()) return emptyList()
        val words = index(context)[key] ?: return emptyList()
        return words.take(limit).map { it.text }
    }

    private fun index(context: Context): Map<String, List<Word>> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val loaded = runCatching {
                context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    parseIndex(lines)
                }
            }.getOrElse { e ->
                FileLogger.w(TAG, "load $ASSET failed: ${e.message}")
                emptyMap()
            }
            cached = loaded
            return loaded
        }
    }

    /** 去掉分隔符与大小写差异，并把 ü 的两种拼写统一成字典写法。 */
    internal fun normalizeQuery(query: String): String =
        query.lowercase().filter { it in 'a'..'z' }
            .replace("lve", "lue")
            .replace("nve", "nue")

    /** 从引擎返回的多个编码（简码/全码以空白等分隔）中取完整码，同长取第一个。 */
    internal fun primaryCode(raw: String): String =
        raw.split(' ', '\t', ',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .maxByOrNull { it.length }
            .orEmpty()

    /** 解析并整理成可查询的索引：同码按权重从高到低，同词去重。 */
    internal fun parseIndex(lines: Sequence<String>): Map<String, List<Word>> =
        parse(lines).mapValues { (_, entries) ->
            entries.sortedWith(compareByDescending<Word> { it.weight }.thenBy { it.text })
                .distinctBy { it.text }
        }

    /** 解析 pinyin_simp.dict.yaml 的正文；无空格全拼作为键，权重决定候选顺序。 */
    internal fun parse(lines: Sequence<String>): Map<String, List<Word>> {
        val result = HashMap<String, MutableList<Word>>()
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
            val code = normalizeQuery(cols[1])
            if (word.isEmpty() || code.isEmpty()) continue
            val weight = cols.getOrNull(2)?.toIntOrNull() ?: 0
            result.getOrPut(code) { ArrayList() }.add(Word(word, weight))
        }
        return result
    }
}
