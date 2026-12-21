package com.kingzcheung.xime.rerank

/** 纯函数展示映射：order[displayIndex] = 原始引擎页 index；候选与动作平行，非法排列返回 null 回退。 */
data class RerankDisplay<T>(
    val candidates: List<T>,
    val engineIndices: List<Int>,
)

object CandidateRerankPresentation {
    fun <T> apply(engineCandidates: List<T>, order: List<Int>): RerankDisplay<T>? {
        if (order.size != engineCandidates.size) return null
        val seen = BooleanArray(engineCandidates.size)
        for (index in order) {
            if (index !in engineCandidates.indices || seen[index]) return null
            seen[index] = true
        }
        return RerankDisplay(order.map { engineCandidates[it] }, order.toList())
    }
}
