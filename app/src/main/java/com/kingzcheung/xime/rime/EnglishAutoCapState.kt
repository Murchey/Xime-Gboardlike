package com.kingzcheung.xime.rime

/** 英文首字母自动大写的运行时开关，供 Rime option 同步使用。 */
object EnglishAutoCapState {
    const val OPTION = "english_autocap"
    const val SENTENCE_START_OPTION = "english_autocap_sentence_start"
    @Volatile
    var enabled: Boolean = true
}
