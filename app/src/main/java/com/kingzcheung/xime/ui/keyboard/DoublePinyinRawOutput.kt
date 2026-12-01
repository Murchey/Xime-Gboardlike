package com.kingzcheung.xime.ui.keyboard

/**
 * 双拼「显示原始输出」时把键入串两两分组：vjkd → vj kd。
 *
 * 双拼每两键一个音节，连写成一串很难对齐；分组后能直接看出每次按键对应的音节边界。
 * 奇数长度时最后一组为单字符。
 */
internal object DoublePinyinRawOutput {
    fun group(raw: String): String {
        if (raw.length <= 2) return raw
        return raw.chunked(2).joinToString(" ")
    }
}