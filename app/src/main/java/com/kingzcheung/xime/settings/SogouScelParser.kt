package com.kingzcheung.xime.settings

import java.io.ByteArrayOutputStream

/**
 * 搜狗细胞词库（`.scel`）解析。
 *
 * 文件结构（全部小端）：
 * ```
 * 0x00  u32  头部长度（恒为 0x1540）
 * 0x04  "DCS\x01" 或 "ECS\x01"  魔数
 * 0x120 u32  同音词组数
 * ...   标题/分类/描述等 UTF-16LE 字符串（仅取用标题）
 * 0x1540 u32 拼音表条目数 N
 *        重复 N 次：[u16 序号][u16 字节长度][UTF-16LE 拼音]
 * 之后   重复「同音词组数」次：
 *        [u16 同音词数][u16 拼音索引字节长][u16 拼音索引…]
 *        [u16 词字节长][UTF-16LE 词][u16 附加块长][附加块]…
 * ```
 *
 * 词条区之后可能有辅助数据，因此只按词组数读取，不把文件尾当作词条。
 */
object SogouScelParser {

    /** 解析出的一个词条。 */
    data class Entry(
        /** 词条文本。 */
        val word: String,
        /** 逐字拼音，如 `["bei","jing","da","xue"]`。 */
        val syllables: List<String>,
    ) {
        /** 连写全拼，供 Rime 码表当编码用。 */
        val code: String get() = syllables.joinToString("")

        /** 首字母缩写（"北京大学" → "bjdx"）。 */
        val abbreviation: String get() = syllables.mapNotNull { it.firstOrNull()?.toString() }.joinToString("")
    }

    /** 解析结果；[dictionaryName] 取自文件头部的标题。 */
    data class Result(
        val dictionaryName: String,
        val entries: List<Entry>,
    )

    /** 头部长度字段的固定值（拼音表从该偏移开始）。 */
    private const val HEADER_LENGTH = 0x1540

    /** 0x120 处的同音词组数。 */
    private const val GROUP_COUNT_OFFSET = 0x120

    /** 0x1540 处的拼音表条数。 */
    private const val PINYIN_TABLE_OFFSET = 0x1540

    /** 至少包含头部长度字段、拼音表条数与空拼音表。 */
    private const val MIN_FILE_BYTES = PINYIN_TABLE_OFFSET + 8

    private const val MAX_GROUPS = 1_000_000
    private const val MAX_PINYIN_COUNT = 200_000
    private const val MAX_PINYIN_BYTES = 1024
    private const val MAX_GROUP_PINYIN_BYTES = 1024
    private const val MAX_HOMOPHONES = 1000
    private const val MAX_WORD_BYTES = 1024
    private const val MAX_EXTRA_BYTES = 1024
    private const val MAX_ENTRIES = 1_000_000

    /**
     * 解析整个 `.scel`。
     *
     * @throws IllegalArgumentException 文件头不是搜狗细胞词库或结构损坏
     */
    fun parse(bytes: ByteArray): Result {
        require(bytes.size >= MIN_FILE_BYTES) { "文件太小，不是搜狗细胞词库" }
        require(u32(bytes, 0) == HEADER_LENGTH) { "头部长度字段异常：${u32(bytes, 0)}" }
        require(
            (bytes[4] == 'D'.code.toByte() || bytes[4] == 'E'.code.toByte()) &&
                bytes[5] == 'C'.code.toByte() && bytes[6] == 'S'.code.toByte()
        ) { "文件头不是 DCS/ECS，不是搜狗细胞词库" }

        val title = readTitle(bytes)
        val groupCount = u32(bytes, GROUP_COUNT_OFFSET)
        require(groupCount in 0..MAX_GROUPS) { "词条分组数异常：$groupCount" }
        val (syllables, wordAreaStart) = readSyllableTable(bytes)
        val entries = readEntries(bytes, wordAreaStart, groupCount, syllables)
        return Result(title, entries)
    }

    /**
     * 解析并返回码表条目，编码是**连写全拼**（`abagaqiweidangxiao`）。
     *
     * 必须连写，不能写成空格分词的音节串。这条通道是
     * `table_translator` + `dictionary: ""` + `db_class: stabledb`（与 custom_phrase 同款），
     * 翻译器把**原始键入串**直接当查表键，表里的键是 `编码 + " \t" + 词`：
     *   - 连写 `abagaqiweidangxiao` → 与 input 逐字符相同，命中 ✓
     *   - 分词 `a ba ga qi ...` → input 第 2 个字符起就对不上，一条也查不到 ✗
     *
     * 前缀补全由 translator 的 enable_completion 负责（打 `abagaqi` 就能命中整串）。
     */
    fun parseToDictEntries(bytes: ByteArray): Pair<String, List<DictEntry>> {
        val result = parse(bytes)
        val entries = result.entries.mapNotNull { entry ->
            if (entry.code.isEmpty()) null else DictEntry(entry.word, entry.code)
        }
        return result.dictionaryName to entries
    }

    // ── 内部实现 ──

    /**
     * 标题：头部区里第一段"含两个以上汉字且字符集合理"的 UTF-16 字符串。
     *
     * 头部夹着哈希、计数等二进制字段，按偏移硬编码不可靠（不同词库长度不同）。
     * 只认第一段是因为后面还有"词库示例词条"之类的长串，按最长取会挑错。
     */
    private fun readTitle(bytes: ByteArray): String {
        var i = 8
        while (i + 1 < HEADER_LENGTH) {
            val s = readUtf16UntilNul(bytes, i, limit = HEADER_LENGTH)
            if (s.count { it in '\u4e00'..'\u9fff' } >= 2 && s.all(::isTitleChar)) return s
            i += 2
        }
        return ""
    }

    /** 词库名允许出现的字符：汉字、ASCII 可打印、常见中英文括号与分隔符。 */
    private fun isTitleChar(c: Char): Boolean =
        c in '\u4e00'..'\u9fff' || c.code in 0x20..0x7e ||
            c in "（）【】、·—…《》〈〉“”‘’"

    /** 拼音表：返回 (序号→拼音, 词条区起始偏移)。 */
    private fun readSyllableTable(bytes: ByteArray): Pair<Map<Int, String>, Int> {
        val count = u32(bytes, PINYIN_TABLE_OFFSET)
        require(count in 1..MAX_PINYIN_COUNT) { "拼音表条目数异常：$count" }

        val syllables = HashMap<Int, String>(count * 2)
        var i = PINYIN_TABLE_OFFSET + 4
        repeat(count) { n ->
            require(i + 4 <= bytes.size) { "拼音表被截断（第 ${n + 1} 条）" }
            val index = u16(bytes, i)
            val len = u16(bytes, i + 2)
            require(len in 2..MAX_PINYIN_BYTES && len % 2 == 0 && i + 4 + len <= bytes.size) {
                "拼音条目长度异常：$len（第 ${n + 1} 条）"
            }
            val pinyin = decodeUtf16(bytes, i + 4, len)
            require(pinyin.isNotEmpty()) { "拼音条目为空（第 ${n + 1} 条）" }
            syllables[index] = pinyin
            i += 4 + len
        }
        return syllables to i
    }

    /** 逐组读取词条；每组先读同音词数与拼音索引，再读该组的全部词。 */
    private fun readEntries(
        bytes: ByteArray,
        start: Int,
        groupCount: Int,
        syllables: Map<Int, String>,
    ): List<Entry> {
        val out = ArrayList<Entry>()
        var i = start
        repeat(groupCount) { groupIndex ->
            val group = groupIndex + 1
            require(i + 4 <= bytes.size) { "第 $group 组被截断" }
            val homophones = u16(bytes, i)
            val pinyinBytes = u16(bytes, i + 2)
            i += 4
            require(homophones in 1..MAX_HOMOPHONES) { "第 $group 组同音词数异常：$homophones" }
            require(
                pinyinBytes > 0 && pinyinBytes % 2 == 0 && pinyinBytes <= MAX_GROUP_PINYIN_BYTES &&
                    i + pinyinBytes <= bytes.size
            ) { "第 $group 组拼音索引损坏：$pinyinBytes 字节" }

            val groupSyllables = ArrayList<String>(pinyinBytes / 2)
            repeat(pinyinBytes / 2) {
                val index = u16(bytes, i)
                i += 2
                val syllable = syllables[index]
                    ?: throw IllegalArgumentException("第 $group 组拼音索引越界：$index")
                groupSyllables += syllable
            }

            repeat(homophones) { wordIndex ->
                require(i + 2 <= bytes.size) { "第 $group 组第 ${wordIndex + 1} 个词被截断" }
                val wordBytes = u16(bytes, i)
                i += 2
                require(
                    wordBytes > 0 && wordBytes % 2 == 0 && wordBytes <= MAX_WORD_BYTES &&
                        i + wordBytes <= bytes.size
                ) { "第 $group 组第 ${wordIndex + 1} 个词长度异常：$wordBytes 字节" }
                val word = decodeUtf16(bytes, i, wordBytes)
                i += wordBytes

                require(i + 2 <= bytes.size) { "第 $group 组第 ${wordIndex + 1} 个词缺少附加块长度" }
                val extraBytes = u16(bytes, i)
                i += 2
                require(extraBytes <= MAX_EXTRA_BYTES && i + extraBytes <= bytes.size) {
                    "第 $group 组第 ${wordIndex + 1} 个词附加块损坏：$extraBytes 字节"
                }
                i += extraBytes

                if (word.isNotBlank()) {
                    out += Entry(word, groupSyllables)
                    require(out.size <= MAX_ENTRIES) { "词条数量超过上限" }
                }
            }
        }
        return out
    }

    private fun u16(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or
            ((b[at + 1].toInt() and 0xFF) shl 8) or
            ((b[at + 2].toInt() and 0xFF) shl 16) or
            ((b[at + 3].toInt() and 0xFF) shl 24)

    private fun decodeUtf16(b: ByteArray, at: Int, len: Int): String =
        String(b, at, len, Charsets.UTF_16LE)

    private fun readUtf16UntilNul(b: ByteArray, at: Int, limit: Int): String {
        val out = ByteArrayOutputStream()
        var i = at
        while (i + 1 < limit && i + 1 < b.size) {
            val lo = b[i].toInt() and 0xFF
            val hi = b[i + 1].toInt() and 0xFF
            if (lo == 0 && hi == 0) break
            out.write(lo)
            out.write(hi)
            i += 2
        }
        return String(out.toByteArray(), Charsets.UTF_16LE)
    }
}
