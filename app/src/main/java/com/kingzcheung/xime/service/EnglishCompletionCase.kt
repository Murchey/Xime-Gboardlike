package com.kingzcheung.xime.service

/** Preserve the user typed English prefix casing in prefix completions. */
internal object EnglishCompletionCase {
    fun matchPrefixCase(prefix: String, candidate: String): String {
        if (candidate.isEmpty() || prefix.isEmpty() || !candidate.all { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' || it == '-' }) return candidate
        if (prefix.first().isLowerCase()) return candidate.map { asciiLower(it) }.joinToString("")
        val allCaps = prefix.length >= 2 && prefix.take(2).all { it.isUpperCase() }
        return if (allCaps) candidate.map { asciiUpper(it) }.joinToString("")
        else candidate.replaceFirstChar { asciiUpper(it) }
    }

    private fun asciiUpper(ch: Char): Char = if (ch in 'a'..'z') ('A' + (ch - 'a')) else ch
    private fun asciiLower(ch: Char): Char = if (ch in 'A'..'Z') ('a' + (ch - 'A')) else ch
}
