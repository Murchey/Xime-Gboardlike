package com.kingzcheung.xime.rerank

/** 拼音排序前文缓存：新组合 [begin] 采样、后续按键 [get] 复用；前文只留末尾至多 8 个 code point。 */
class PinyinRankSession {
    private data class Snapshot(val session: Long, val schema: String, val before: String)
    @Volatile private var current: Snapshot? = null

    fun clear() { current = null }

    fun begin(session: Long, schema: String, before: String) {
        current = tail(before).takeIf { it.isNotBlank() }?.let { Snapshot(session, schema, it) }
    }

    fun get(session: Long, schema: String): String? {
        val snapshot = current ?: return null
        if (snapshot.session == session && snapshot.schema == schema) return snapshot.before
        current = null
        return null
    }

    /** 九键排队期间如果换了编辑器、移动了光标或重新采样，就不再使用旧前文。 */
    fun reader(session: Long, schema: String): (() -> String?)? {
        val snapshot = current ?: return null
        if (snapshot.session != session || snapshot.schema != schema) return null
        return { snapshot.before.takeIf { current === snapshot } }
    }
    companion object {
        const val MAX_CODE_POINTS = 8

        /** 取末尾至多 [maxCodePoints] 个 code point，按边界截断且不拆代理对。 */
        fun tail(text: String, maxCodePoints: Int = MAX_CODE_POINTS): String {
            if (maxCodePoints <= 0) return ""
            var start = text.length
            repeat(maxCodePoints) {
                if (start == 0) return text
                start = text.offsetByCodePoints(start, -1)
            }
            return text.substring(start)
        }
    }
}
