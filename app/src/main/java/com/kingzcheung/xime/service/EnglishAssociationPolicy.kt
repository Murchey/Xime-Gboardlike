package com.kingzcheung.xime.service

/**
 * 英文联想使用 MNN 模型时的结果约束：只保留纯英文词/词组，避免模型在英文上下文
 * 返回中文或符号污染英文候选栏；前缀补全还要求候选匹配已输入前缀。
 */
internal object EnglishAssociationPolicy {
    fun fromMnn(raw: List<String>, limit: Int, requiredPrefix: String? = null): List<String> {
        if (limit <= 0) return emptyList()
        val seen = mutableSetOf<String>()
        val result = mutableListOf<String>()
        for (candidate in raw) {
            val text = candidate.trim().replace(Regex("\\s+"), " ")
            if (text.isEmpty() || text.any { !isAllowedChar(it) } || text.none { it.isAsciiLetter() }) continue
            if (requiredPrefix != null && !text.startsWith(requiredPrefix, ignoreCase = true)) continue
            if (!seen.add(text.lowercase())) continue
            result.add(text)
            if (result.size >= limit) break
        }
        return result
    }

    private fun isAllowedChar(ch: Char): Boolean =
        ch.isAsciiLetter() || ch == ' ' || ch == '\'' || ch == '-'

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
}