package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WubiPinyinReverseTest {

    @Test
    fun `parses word codes into a normalized pinyin index`() {
        val lines = sequenceOf(
            "---",
            "name: pinyin_simp",
            "...",
            "你\tni\t973526",
            "你好\tni hao\t20728",
            "你们\tni men\t95399",
            "# 注释",
            "略\tlve\t10",
            "女\tnv\t100",
        )
        val index = WubiPinyinReverse.parseIndex(lines)

        assertEquals(listOf("你好"), index["nihao"]?.map { it.text })
        assertEquals(listOf("你"), index["ni"]?.map { it.text })
        assertEquals(listOf("略"), index["lue"]?.map { it.text })
        assertEquals(listOf("女"), index["nv"]?.map { it.text })
    }

    @Test
    fun `same pinyin words sort by weight and deduplicate`() {
        val index = WubiPinyinReverse.parseIndex(
            sequenceOf("...", "十\tshi\t100", "时\tshi\t1000", "十\tshi\t200")
        )

        assertEquals(listOf("时", "十"), index["shi"]?.map { it.text })
        assertEquals(2, index["shi"]?.size)
    }

    @Test
    fun `query normalization ignores separators case and lve spelling`() {
        assertEquals("nihao", WubiPinyinReverse.normalizeQuery("Ni'hao "))
        assertEquals("lue", WubiPinyinReverse.normalizeQuery("lve"))
        assertEquals("lue", WubiPinyinReverse.normalizeQuery("lue"))
        assertEquals("nue", WubiPinyinReverse.normalizeQuery("nve"))
        assertTrue(WubiPinyinReverse.normalizeQuery(" ").isEmpty())
    }

    @Test
    fun `primary code picks the longest full code`() {
        assertEquals("wqiy", WubiPinyinReverse.primaryCode("wq wqi wqiy"))
        assertEquals("wqvb", WubiPinyinReverse.primaryCode("wqvb"))
        assertEquals("", WubiPinyinReverse.primaryCode(""))
        assertEquals("", WubiPinyinReverse.primaryCode("   "))
        assertEquals("abcd", WubiPinyinReverse.primaryCode("ab,abcd;abc"))
        assertEquals("efgh", WubiPinyinReverse.primaryCode("abc\tefgh"))
    }
}
