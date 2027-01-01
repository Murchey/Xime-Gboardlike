package com.kingzcheung.xime.stats

import org.junit.Assert.assertEquals
import org.junit.Test

/** 纠错统计的类型判定与「想按 x 按成 y」下标。 */
class CorrectionStatsTest {

    private val stats = TypingStatsData()

    @Test
    fun `单字母替换归为错键`() {
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("abc", "abd"))
    }

    @Test
    fun `相邻互换归为颠倒`() {
        assertEquals(TypingStatsData.Fix.SWAP, stats.classifyFix("acb", "abc"))
    }

    @Test
    fun `无法判定时兜底为错键`() {
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("", "abc"))
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("ab", "abcd"))
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("abc", "xyz"))
    }

    @Test
    fun `少打首中尾的字符归为漏键`() {
        for ((typed, intended) in listOf(
            "bc" to "abc", // 首
            "ac" to "abc", // 中
            "ab" to "abc", // 尾
            "ac" to "aac", // 漏的是重复字母
        )) {
            assertEquals("少键 $typed -> $intended", TypingStatsData.Fix.MISSING, stats.classifyFix(typed, intended))
        }
    }

    @Test
    fun `多打首中尾的字符归为多键`() {
        for ((typed, intended) in listOf(
            "xabc" to "abc", // 首
            "axbc" to "abc", // 中
            "abcx" to "abc", // 尾
            "aabc" to "abc", // 多打的是重复字母
        )) {
            assertEquals("多键 $typed -> $intended", TypingStatsData.Fix.EXTRA, stats.classifyFix(typed, intended))
        }
    }

    @Test
    fun `长度差一但不能插入删除还原时兜底为错键`() {
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("ab", "axc"))
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("axc", "ab"))
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("abx", "abcd"))
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("abcd", "abxd"))
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("abcx", "ab"))
    }

    @Test
    fun `相邻互换在首中尾都归为颠倒`() {
        assertEquals(TypingStatsData.Fix.SWAP, stats.classifyFix("bac", "abc"))
        assertEquals(TypingStatsData.Fix.SWAP, stats.classifyFix("acbd", "abcd"))
        assertEquals(TypingStatsData.Fix.SWAP, stats.classifyFix("abdc", "abcd"))
    }

    @Test
    fun `两处差异兜底为错键`() {
        // 等长相邻两处差异，但不是互换
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("axyd", "abcd"))
        // 等长不相邻两处差异
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("xbcy", "abcd"))
        // 两段相邻互换
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("badc", "abcd"))
    }

    @Test
    fun `相同串兜底为错键`() {
        assertEquals(TypingStatsData.Fix.REPLACE, stats.classifyFix("abc", "abc"))
    }

    @Test
    fun `单字母差异能定位到 x 按成 y`() {
        // 想按 c(2) 按成 x(23)
        val idx = stats.wrongPairIndex("abx", "abc")
        assertEquals(23 * 26 + 2, idx)
    }

    @Test
    fun `多字母差异不记字母对`() {
        assertEquals(-1, stats.wrongPairIndex("axy", "abc"))
        assertEquals(-1, stats.wrongPairIndex("abc", "abc"))
    }

    @Test
    fun `非字母不记字母对`() {
        assertEquals(-1, stats.wrongPairIndex("ab1", "abc"))
    }

    @Test
    fun `点选纠错候选时计数`() {
        val d = TypingStatsData()
        d.recordPick(0, 1, "纠错", typedCode = "abx", intendedCode = "abc")
        assertEquals(1L, d.total[TypingStatsData.Day.CORRECTIONS])
        assertEquals(1L, d.total[TypingStatsData.Day.PICKS])
        assertEquals(1L, d.fixes[TypingStatsData.Fix.REPLACE.ordinal])
        // 想按 c 按成 x → 下标 x*26 + c
        assertEquals(1L, d.wrongPairs[23 * 26 + 2])
    }

    @Test
    fun `点选漏键纠错候选时计入漏键`() {
        val d = TypingStatsData()
        d.recordPick(0, 1, "纠错", typedCode = "ac", intendedCode = "abc")
        assertEquals(1L, d.total[TypingStatsData.Day.CORRECTIONS])
        assertEquals(1L, d.fixes[TypingStatsData.Fix.MISSING.ordinal])
        assertEquals(0L, d.fixes[TypingStatsData.Fix.REPLACE.ordinal])
        assertEquals(0L, d.fixes[TypingStatsData.Fix.EXTRA.ordinal])
        assertEquals(0L, d.fixes[TypingStatsData.Fix.SWAP.ordinal])
        assertEquals(0L, d.wrongPairs.sum())
    }

    @Test
    fun `点选多键纠错候选时计入多键`() {
        val d = TypingStatsData()
        d.recordPick(0, 1, "纠错", typedCode = "abxc", intendedCode = "abc")
        assertEquals(1L, d.total[TypingStatsData.Day.CORRECTIONS])
        assertEquals(1L, d.fixes[TypingStatsData.Fix.EXTRA.ordinal])
        assertEquals(0L, d.fixes[TypingStatsData.Fix.REPLACE.ordinal])
        assertEquals(0L, d.fixes[TypingStatsData.Fix.MISSING.ordinal])
        assertEquals(0L, d.fixes[TypingStatsData.Fix.SWAP.ordinal])
        assertEquals(0L, d.wrongPairs.sum())
    }

    @Test
    fun `点选普通候选不计纠错`() {
        val d = TypingStatsData()
        for ((index, comment) in listOf("", "［ni hao］", "wqvb", "ni hao", "纠错提示").withIndex()) {
            d.recordPick(0, index, comment)
        }
        assertEquals(0L, d.total[TypingStatsData.Day.CORRECTIONS])
        assertEquals(5L, d.total[TypingStatsData.Day.PICKS])
        assertEquals(1L, d.total[TypingStatsData.Day.FIRST_PICKS])
        assertEquals(0L, d.fixes[TypingStatsData.Fix.REPLACE.ordinal])
    }

    @Test
    fun `修正码缺失时计总数但不编造误触`() {
        stats.recordPick(7, 0, "纠错")
        assertEquals(1L, stats.total[TypingStatsData.Day.CORRECTIONS])
        assertEquals(1L, stats.day(7)[TypingStatsData.Day.CORRECTIONS])
        assertEquals(1L, stats.fixes[TypingStatsData.Fix.UNKNOWN.ordinal])
        assertEquals(0L, stats.wrongPairs.sum())
    }

    @Test
    fun `一次双错候选上屏记录两对键及一次纠错`() {
        stats.recordPick(0, 1, "纠错", "upqh", "ypwh")
        val restored = TypingStatsData.decode(stats.encode())
        assertEquals(1L, restored.total[TypingStatsData.Day.CORRECTIONS])
        assertEquals(2L, restored.wrongPairs.sum())
        assertEquals(1L, restored.wrongPairs[('u' - 'a') * 26 + ('y' - 'a')])
        assertEquals(1L, restored.wrongPairs[('q' - 'a') * 26 + ('w' - 'a')])
    }
}
