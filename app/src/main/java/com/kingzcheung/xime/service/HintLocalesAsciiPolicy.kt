package com.kingzcheung.xime.service

import java.util.Locale

/** EditorInfo.hintLocales 的保守初始语言决策：密码优先，其次按提示顺序取首个 en/zh。 */
internal object HintLocalesAsciiPolicy {
    fun shouldUseAscii(hintLocales: List<Locale>?, isPassword: Boolean): Boolean {
        if (isPassword) return true
        val language = hintLocales?.asSequence()
            ?.map { it.language.lowercase(Locale.ROOT) }
            ?.firstOrNull { it == "zh" || it == "en" }
        return language == "en"
    }
}
