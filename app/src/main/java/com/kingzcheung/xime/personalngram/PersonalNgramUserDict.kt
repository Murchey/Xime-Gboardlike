package com.kingzcheung.xime.personalngram

import com.kingzcheung.xime.settings.DictEntry

/** 把已积累的用户词典词条转换为个人 N-gram 训练语料；只读，不修改词典。 */
object PersonalNgramUserDict {
    const val MAX_WORDS = 5000
    const val MAX_CHARS = 120_000

    fun corpusLines(entries: List<DictEntry>): List<String> {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        var chars = 0
        for (entry in entries) {
            val commits = entry.weight
            if (commits != null && commits <= 0) continue
            val word = PersonalNgramText.cjkOnly(entry.word)
            if (word.isEmpty() || !seen.add(word)) continue
            if (out.size >= MAX_WORDS || chars + word.length > MAX_CHARS) break
            out.add(word)
            chars += word.length
        }
        return out
    }
}
