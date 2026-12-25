package com.kingzcheung.xime.service

/**
 * 五笔连打的累积缓冲区。
 *
 * 五笔方案下每打满一码，librime 就直接 commit 一个字。开启连打后不能让这些字
 * 立刻落进输入框，否则退格、整句修改都很麻烦——把它们先攒在这里，候选栏展示
 * 累积结果（并保留每个词的编码注释），按空格/回车时一次性上屏。
 *
 * 纯状态操作，便于单测：不碰 InputConnection，也不依赖任何 Android API。
 */
class ChainedCommitBuffer {

    data class Segment(val text: String, val code: String = "")

    private val segments = ArrayList<Segment>()

    /** 已累积但尚未上屏的文本。 */
    val text: String get() = segments.joinToString("") { it.text }

    /** 编码列表，与 [segments] 平行（供候选栏在每个词后显示五笔编码）。 */
    val codes: List<String> get() = segments.map { it.code }

    val items: List<Segment> get() = segments.toList()

    val isEmpty: Boolean get() = segments.isEmpty()

    /** 追加一段新上屏的文本；空白内容忽略。 */
    fun append(segment: String, code: String = ""): String {
        if (segment.isNotEmpty()) segments.add(Segment(segment, code.trim()))
        return text
    }

    /** 删除末尾一个字符（代理对整体删除，避免把 emoji 劈成半个）。 */
    fun deleteLast(): String {
        if (segments.isEmpty()) return ""
        val lastIndex = segments.lastIndex
        val last = segments[lastIndex]
        val lastChar = last.text[last.text.length - 1]
        val removeCount =
            if (Character.isLowSurrogate(lastChar) && last.text.length >= 2 &&
                Character.isHighSurrogate(last.text[last.text.length - 2])
            ) 2 else 1
        val remaining = last.text.dropLast(removeCount)
        if (remaining.isEmpty()) {
            segments.removeAt(lastIndex)
        } else {
            // 词被删掉一部分后原编码已不完整，避免显示错误编码
            segments[lastIndex] = Segment(remaining, "")
        }
        return text
    }

    /** 取出全部内容并清空（上屏时调用）。 */
    fun drain(): String {
        val out = text
        segments.clear()
        return out
    }

    fun clear() {
        segments.clear()
    }
}
