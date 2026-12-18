package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class XunfeiDictParserTest {
    private val sample: ByteArray
        get() = checkNotNull(javaClass.getResourceAsStream("/xunfei_user_dict_sample.txt")).use { it.readBytes() }

    @Test
    fun `解析示例 user_dict_txt 得到 29 条词`() {
        val result = XunfeiDictParser.parse(sample)
        assertEquals(29, result.words.size)
        assertEquals("下载了", result.words.first().text)
        assertEquals("话就算了", result.words.last().text)
        assertTrue(result.words.all { it.type == 0 })
        assertEquals(0, result.skippedLines)
    }

    @Test
    fun `解析正文类型并忽略注释与空行`() {
        val text = """
            ###注释部分，请勿修改###
            #词条 类型

            下载了 0
            我 1
            宝宝的话 2
            没有类型
        """.trimIndent()
        val result = XunfeiDictParser.parseText(text)
        assertEquals(listOf("下载了", "我", "宝宝的话", "没有类型"), result.words.map { it.text })
        assertEquals(listOf(0, 1, 0, 0), result.words.map { it.type })
        assertEquals(0, result.skippedLines)
    }

    @Test
    fun `重复词合并并优先保留联系人类型`() {
        val result = XunfeiDictParser.parseText("词条 0\n词条 1\n其它 0\n!! 0\n")
        assertEquals(listOf("词条", "其它"), result.words.map { it.text })
        assertEquals(1, result.words.first().type)
        assertEquals(1, result.duplicateWords)
        assertEquals(1, result.skippedLines)
    }

    @Test
    fun `支持 UTF-8 BOM 与 CRLF`() {
        val bytes = "\uFEFF下载了 0\r\n我 1\r\n".toByteArray(Charsets.UTF_8)
        val result = XunfeiDictParser.parse(bytes)
        assertEquals(listOf("下载了", "我"), result.words.map { it.text })
    }

    @Test
    fun `支持 UTF-16LE 与 GB18030 文本`() {
        val text = "下载了 0\n我 1\n"
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        assertEquals(2, XunfeiDictParser.parse(utf16).words.size)
        val gb = text.toByteArray(java.nio.charset.Charset.forName("GB18030"))
        assertEquals(2, XunfeiDictParser.parse(gb).words.size)
    }

    @Test
    fun `选错三个文件时给出明确引导`() {
        val zip = assertThrows(IllegalArgumentException::class.java) {
            XunfeiDictParser.parse(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0, 0))
        }
        assertTrue(zip.message!!.contains("压缩包"))
        val dic = assertThrows(IllegalArgumentException::class.java) {
            XunfeiDictParser.parse("adpt:usr\n".toByteArray() + byteArrayOf(0, 0, 1))
        }
        assertTrue(dic.message!!.contains("user_dict_bin.dic"))
        val ass = assertThrows(IllegalArgumentException::class.java) {
            XunfeiDictParser.parse("ass\n".toByteArray() + byteArrayOf(0, 0, 1))
        }
        assertTrue(ass.message!!.contains("userAss.bin"))
        val binary = assertThrows(IllegalArgumentException::class.java) {
            XunfeiDictParser.parse(byteArrayOf(0, 0, 1, 2, 0x7F))
        }
        assertTrue(binary.message!!.contains("user_dict.txt"))
    }

    @Test
    fun `空文件提示重新选择`() {
        val e = assertThrows(IllegalArgumentException::class.java) { XunfeiDictParser.parse(ByteArray(0)) }
        assertTrue(e.message!!.contains("文件是空的"))
    }
}
