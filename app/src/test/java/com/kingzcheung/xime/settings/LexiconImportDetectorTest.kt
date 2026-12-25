package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LexiconImportDetectorTest {

    private fun fixture(name: String): ByteArray {
        val stream = javaClass.classLoader!!.getResourceAsStream(name)
        requireNotNull(stream) { "缺少测试资源 $name" }
        return stream.use { it.readBytes() }
    }

    @Test
    fun `连续全拼按音节切分`() {
        assertEquals("bei jing da xue", PinyinCodeSplitter.split("beijingdaxue"))
        assertEquals("lv se", PinyinCodeSplitter.split("lvse"))
        assertEquals("a bin", PinyinCodeSplitter.split("a bin"))
        assertEquals("", PinyinCodeSplitter.split(""))
        // 无法完整切分的编码保持原样，避免破坏自定义码表
        assertEquals("abcx", PinyinCodeSplitter.split("abcx"))
    }

    @Test
    fun `讯飞 user_dict 文本被识别为讯飞词库`() {
        val bytes = fixture("xunfei_user_dict_sample.txt")
        assertTrue(XunfeiDictParser.looksLike(bytes))
        assertEquals(LexiconImportDetector.Kind.Xunfei, LexiconImportDetector.detect("user_dict.txt", bytes))
    }

    @Test
    fun `Rime 文本码表被识别并切分连续拼音`() {
        val bytes = "北京大学\tbeijingdaxue\n清华大学\tqinghuadaxue\t99\n".toByteArray(Charsets.UTF_8)
        assertEquals(LexiconImportDetector.Kind.RimeTable, LexiconImportDetector.detect("table.txt", bytes))
        val parsed = LexiconImportDetector.parseRimeTable("table.txt", bytes)
        assertEquals(2, parsed.entries.size)
        assertEquals("bei jing da xue", parsed.entries[0].code)
        assertEquals("qing hua da xue", parsed.entries[1].code)
        assertEquals(99, parsed.entries[1].weight)
    }

    @Test
    fun `普通文本不会被误判为词库`() {
        val bytes = "这是一段普通说明文字\n没有任何编码字段\n".toByteArray(Charsets.UTF_8)
        assertFalse(XunfeiDictParser.looksLike(bytes))
        assertEquals(null, LexiconImportDetector.detect("notes.txt", bytes))
    }
}
