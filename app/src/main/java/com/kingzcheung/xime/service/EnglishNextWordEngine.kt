package com.kingzcheung.xime.service

import java.util.Locale

/**
 * 独立英文下一词引擎：在内存中查找本地短语表，不训练模型、不保存或上传输入上下文。
 *
 * 词表由 [fromLines] / [fromText] 从人工种子词包解析，实例构造后不可变，可跨线程共享。
 * [predict] 是纯函数：相同的上下文与上限总是得到相同结果，不修改任何状态。
 */
class EnglishNextWordEngine private constructor(
    private val nextWordsByContext: Map<String, List<String>>,
) {
    /**
     * 预测紧跟 [context] 之后的下一个英文单词（小写，按优先级排序）。
     *
     * - 只取末尾 1-2 个英文单词，大小写按 [Locale.ROOT] 归一；支持词内撇号（don't、I'm、I'd）。
     * - 优先匹配末尾两词，没有对应词条时回退到最后一个词；不会按前缀去凑词条。
     * - 末尾是标点、数字、非英文或残缺 token 时返回空；[limit] 非正数时返回空。
     * - 不返回以当前词开头的前缀补全，例如 "see yo" 不会得到 "you"。
     */
    fun predict(context: String, limit: Int = DEFAULT_LIMIT): List<String> {
        if (limit <= 0 || nextWordsByContext.isEmpty()) return emptyList()
        val words = extractTrailingWords(context)
        if (words.isEmpty()) return emptyList()
        val lastWord = words.last()
        val candidates = if (words.size == MAX_CONTEXT_WORDS) {
            nextWordsByContext[words.joinToString(" ")] ?: nextWordsByContext[lastWord]
        } else {
            nextWordsByContext[lastWord]
        } ?: return emptyList()

        val result = ArrayList<String>(minOf(limit, candidates.size))
        for (candidate in candidates) {
            if (result.size >= limit) break
            if (candidate.startsWith(lastWord)) continue // 当前词前缀补全不属于下一词。
            result.add(candidate)
        }
        return result
    }

    companion object {
        /** 人工种子词包在 assets 下的文件名。 */
        const val ASSET_NAME = "english_next_words.tsv"
        const val DEFAULT_LIMIT = 4

        private const val MAX_CONTEXT_WORDS = 2
        private const val MAX_CANDIDATES_PER_CONTEXT = 16
        private const val MAX_WORD_LENGTH = 48
        private val WORD_PATTERN = Regex("[a-z]+(?:'[a-z]+)*")
        private val WHITESPACE = Regex("\\s+")

        /**
         * 从词包行解析引擎。每行格式：`上下文<TAB>候选1 候选2 ...`；`#` 起为注释，空行忽略。
         * 同一上下文可重复出现，候选按出现顺序合并去重，每个上下文最多保留 16 个候选。
         * 非法行、非法单词、空候选不会被写入；任何损坏行都只跳过自身，不会抛出异常。
         */
        @JvmStatic
        fun fromLines(lines: List<String>): EnglishNextWordEngine {
            val table = LinkedHashMap<String, MutableList<String>>()
            for (rawLine in lines.asSequence().flatMap { it.lineSequence() }) {
                val line = rawLine.trim().trimStart('\uFEFF').substringBefore('#').trim()
                if (line.isEmpty()) continue
                val tab = line.indexOf('\t')
                if (tab <= 0) continue

                val contextWords = line.substring(0, tab).trim().lowercase(Locale.ROOT).split(WHITESPACE)
                if (contextWords.size !in 1..MAX_CONTEXT_WORDS) continue
                if (!contextWords.all(::isValidPackWord)) continue
                val key = contextWords.joinToString(" ")

                for (token in line.substring(tab + 1).split(WHITESPACE)) {
                    if (token.isEmpty()) continue
                    val candidate = token.lowercase(Locale.ROOT)
                    if (!isValidPackWord(candidate)) continue
                    val bucket = table.getOrPut(key) { ArrayList() }
                    if (bucket.size >= MAX_CANDIDATES_PER_CONTEXT) break
                    if (candidate !in bucket) bucket.add(candidate)
                }
            }
            return EnglishNextWordEngine(table.mapValues { (_, candidates) -> candidates.toList() })
        }

        /** 与 [fromLines] 相同，直接接收包含换行的整段文本。 */
        @JvmStatic
        fun fromText(text: String): EnglishNextWordEngine = fromLines(listOf(text))

        private fun isValidPackWord(word: String): Boolean =
            word.length <= MAX_WORD_LENGTH && WORD_PATTERN.matches(word)

        /** 取出末尾最多两个英文词（旧词在前）；标点/非法 token 一律保守处理为空。 */
        private fun extractTrailingWords(context: String): List<String> {
            val text = context.replace('\u2019', '\'').replace('\u2018', '\'')
            var index = text.length - 1
            while (index >= 0 && text[index].isWhitespace()) index--
            if (index < 0) return emptyList()

            val reversedWords = ArrayList<String>(MAX_CONTEXT_WORDS)
            var isTrailingWord = true
            while (index >= 0 && reversedWords.size < MAX_CONTEXT_WORDS) {
                if (!isAsciiLetter(text[index])) {
                    return if (isTrailingWord) emptyList() else reversedWords.reversed()
                }
                val end = index + 1
                var start = index
                while (start >= 0 && isWordBody(text[start])) start--
                val word = text.substring(start + 1, end).lowercase(Locale.ROOT)
                if (!isValidPackWord(word)) {
                    return if (isTrailingWord) emptyList() else reversedWords.reversed()
                }
                // 当前词必须独立成词：紧贴的连字符、下划线、括号或非 ASCII 字符都不算英文词。
                if (isTrailingWord && start >= 0 && !text[start].isWhitespace()) return emptyList()
                reversedWords.add(word)
                index = start
                isTrailingWord = false
                while (index >= 0 && text[index].isWhitespace()) index--
            }
            return reversedWords.reversed()
        }

        private fun isWordBody(ch: Char): Boolean = isAsciiLetter(ch) || ch == '\''

        private fun isAsciiLetter(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z'
    }
}
