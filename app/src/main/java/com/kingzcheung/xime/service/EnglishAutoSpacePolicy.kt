package com.kingzcheung.xime.service

/**
 * 英文选词、英文标点后的自动空格判定。
 * 纯策略不读设置；仅在光标后确认为空时补一个普通空格，可疑上下文一律不补。
 */
internal object EnglishAutoSpacePolicy {
    private const val SPACE = " "
    private const val ASCII_WORD = "[A-Za-z]+(?:['-][A-Za-z]+)*"
    private val englishWord = Regex(ASCII_WORD)
    private val englishPhrase = Regex("$ASCII_WORD(?: $ASCII_WORD)*")
    private val allowedPunctuation = setOf('.', ',', '!', '?', ';', ':')
    // 协议名本身还不含冒号/斜杠，在输入分隔符前主动拦截。
    private val urlSchemes = setOf(
        "http", "https", "ftp", "ftps", "file", "mailto",
        "ws", "wss", "ssh", "git", "svn", "tel", "urn", "data",
    )

    /** 选词上屏后的后缀：仅纯英文词/短语且光标后为空串时返回空格。 */
    fun selectionSuffix(selectedText: String, afterCursor: String?): String =
        if (afterCursor == "" && englishPhrase.matches(selectedText)) SPACE else ""

    /** 独立 English 方案的前导空格与编辑器已有空格重叠时，仅去掉方案补的一个。 */
    fun withoutDuplicateLeadingSpace(text: String, beforeCursor: String?): String =
        if (beforeCursor == SPACE && text.startsWith(SPACE) && englishPhrase.matches(text.drop(1))) {
            text.drop(1)
        } else text

    /** 标点上屏后的后缀：仅白名单标点紧跟在普通英文词后且光标后为空串时返回空格。 */
    fun punctuationSuffix(punctuation: String, beforeCursor: String?, afterCursor: String?): String {
        if (afterCursor != "" || beforeCursor.isNullOrEmpty() || punctuation.length != 1) return ""
        if (punctuation[0] !in allowedPunctuation || !isAsciiLetter(beforeCursor.last())) return ""

        // 当前 token 只允许英文词（词内撇号/连字符）；邮箱、网址、路径、数字、引号等均保守拒绝。
        val tokenStart = beforeCursor.indexOfLast { it.isWhitespace() } + 1
        val token = beforeCursor.substring(tokenStart)
        if (!englishWord.matches(token)) return ""

        val lowerToken = token.lowercase()
        if (punctuation[0] == ':' && lowerToken in urlSchemes) return ""
        if (punctuation[0] == '.' && lowerToken == "www") return ""
        return SPACE
    }

    private fun isAsciiLetter(ch: Char): Boolean = ch in 'A'..'Z' || ch in 'a'..'z'
}
