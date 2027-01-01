package com.kingzcheung.xime.rerank

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinRankSessionTest {

    @Test
    fun `排队读取在清空或新组合时失效`() {
        val session = PinyinRankSession()
        session.begin(1L, "t9_pinyin", "旧前文")
        val first = session.reader(1L, "t9_pinyin")!!
        assertEquals("旧前文", first())
        session.clear()
        assertNull(first())
        session.begin(1L, "t9_pinyin", "同样的字")
        val next = session.reader(1L, "t9_pinyin")!!
        session.begin(1L, "t9_pinyin", "同样的字")
        assertNull(next())
        assertNull(session.reader(2L, "t9_pinyin"))
        assertNull(session.reader(1L, "rime_ice"))
    }

    private fun assertNoLoneSurrogate(value: String) {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when {
                Character.isHighSurrogate(c) -> {
                    assertTrue("孤立高代理: $value", i + 1 < value.length && Character.isLowSurrogate(value[i + 1]))
                    i += 2
                }
                Character.isLowSurrogate(c) -> throw AssertionError("孤立低代理: $value")
                else -> i++
            }
        }
    }

    @Test
    fun `同 session 与 schema 可取回前文`() {
        val session = PinyinRankSession()
        session.begin(7L, "rime_ice", "今天天气")
        assertEquals("今天天气", session.get(7L, "rime_ice"))
    }

    @Test
    fun `未开始或已 clear 返回 null`() {
        val session = PinyinRankSession()
        assertNull(session.get(1L, "rime_ice"))
        session.begin(1L, "rime_ice", "前文")
        session.clear()
        assertNull(session.get(1L, "rime_ice"))
    }

    @Test
    fun `前文超过八个 code point 只保留末尾八个`() {
        val session = PinyinRankSession()
        session.begin(1L, "rime_ice", "0123456789")
        assertEquals("23456789", session.get(1L, "rime_ice"))
        session.begin(1L, "rime_ice", "12345678")
        assertEquals("12345678", session.get(1L, "rime_ice"))
        session.begin(1L, "rime_ice", "短")
        assertEquals("短", session.get(1L, "rime_ice"))
    }

    @Test
    fun `截断 emoji 保留完整代理对且不超过八个 code point`() {
        val session = PinyinRankSession()
        session.begin(1L, "rime_ice", "abcdefg😀")
        val exact = session.get(1L, "rime_ice")!!
        assertEquals("abcdefg😀", exact)
        assertEquals(8, exact.codePointCount(0, exact.length))
        assertNoLoneSurrogate(exact)

        session.begin(1L, "rime_ice", "abcdefgh😀")
        val trimmed = session.get(1L, "rime_ice")!!
        assertEquals("bcdefgh😀", trimmed)
        assertEquals(8, trimmed.codePointCount(0, trimmed.length))
        assertNoLoneSurrogate(trimmed)

        val emoji = "😀😃😄😁😆😅😂🙂😉"
        session.begin(1L, "rime_ice", emoji)
        val eightEmoji = session.get(1L, "rime_ice")!!
        assertEquals("😃😄😁😆😅😂🙂😉", eightEmoji)
        assertEquals(8, eightEmoji.codePointCount(0, eightEmoji.length))
        assertNoLoneSurrogate(eightEmoji)
    }

    @Test
    fun `session 或 schema 不匹配返回 null 并丢弃旧前文`() {
        val session = PinyinRankSession()
        session.begin(1L, "rime_ice", "旧会话")
        assertNull(session.get(2L, "rime_ice"))
        assertNull(session.get(1L, "rime_ice"))

        session.begin(1L, "rime_ice", "旧方案")
        assertNull(session.get(1L, "double_pinyin_flypy"))
        assertNull(session.get(1L, "rime_ice"))
    }

    @Test
    fun `重新 begin 覆盖旧前文且空串等同 clear`() {
        val session = PinyinRankSession()
        session.begin(0L, "rime_ice", "第一次")
        session.begin(0L, "rime_ice", "第二次")
        assertEquals("第二次", session.get(0L, "rime_ice"))
        session.begin(0L, "rime_ice", "")
        assertNull(session.get(0L, "rime_ice"))
    }

    @Test
    fun `tail 对任意截断长度均不拆分代理对`() {
        val text = "a😀b😃c😄"
        for (limit in 1..10) {
            val result = PinyinRankSession.tail(text, limit)
            assertNoLoneSurrogate(result)
            assertTrue(result.codePointCount(0, result.length) <= limit)
            assertTrue(text.endsWith(result))
            if (limit >= text.codePointCount(0, text.length)) assertEquals(text, result)
        }
        assertEquals("", PinyinRankSession.tail(text, 0))
        assertFalse(PinyinRankSession.tail(text, 3).isEmpty())
    }
}
