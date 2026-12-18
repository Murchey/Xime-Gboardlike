package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XunfeiDictMergeTest {
    @Test
    fun `合并清单可往返并规范空格`() {
        val entries = listOf(DictEntry("暴力炸", "bao  li zha"), DictEntry("讯飞", "xun fei"))
        val text = XunfeiDictMerge.renderManifest("rime_ice", entries)
        assertTrue(text.startsWith("# book rime_ice\n"))
        val parsed = XunfeiDictMerge.parseManifest(text)!!
        assertEquals("rime_ice", parsed.book)
        assertEquals(listOf("暴力炸", "讯飞"), parsed.entries.map { it.word })
        assertEquals("bao li zha", parsed.entries[0].code)
    }

    @Test
    fun `没有词库名的清单视为无效`() {
        assertNull(XunfeiDictMerge.parseManifest("暴力炸\tbao li zha\n"))
        assertNull(XunfeiDictMerge.parseManifest(""))
    }

    @Test
    fun `合并清单去重同词同码并忽略多余空格差异`() {
        val text = "# book rime_ice\n暴力炸\tbao li zha\n暴力炸\t bao  li zha \n"
        val parsed = XunfeiDictMerge.parseManifest(text)!!
        assertEquals(1, parsed.entries.size)
        assertEquals("暴力炸", parsed.entries.single().word)
    }

    @Test
    fun `userdb 导入文本使用空格音节与频率`() {
        val text = XunfeiDictMerge.buildImportText(listOf(DictEntry("暴力炸", "bao li zha"), DictEntry("讯飞", "xun fei")))
        assertEquals("暴力炸\tbao li zha\t${XunfeiDictMerge.COMMITS}\n讯飞\txun fei\t${XunfeiDictMerge.COMMITS}\n", text)
    }

    @Test
    fun `合并键忽略词与码的空白差异`() {
        assertEquals(XunfeiDictMerge.entryKey("暴力炸", "bao li zha"), XunfeiDictMerge.entryKey(" 暴力炸 ", "bao   li zha"))
    }
}
