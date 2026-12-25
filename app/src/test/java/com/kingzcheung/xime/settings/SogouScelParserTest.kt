package com.kingzcheung.xime.settings

import com.kingzcheung.xime.lexicon.LexiconFormatException
import com.kingzcheung.xime.lexicon.LexiconFormats
import com.kingzcheung.xime.lexicon.SogouScelLexiconParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 搜狗细胞词库解析：统一走 lexicon-core 的 [SogouScelLexiconParser]，
 * 用真实 `.scel` 的截断片段（保留完整头部与拼音表）跑，校验条数、拼音与坏输入拒绝。
 */
class SogouScelParserTest {

    private fun fixture(name: String): ByteArray {
        val stream = javaClass.classLoader!!.getResourceAsStream("scel/$name")
        assertNotNull("缺少测试资源 scel/$name", stream)
        return stream!!.use { it.readBytes() }
    }

    @Test
    fun `注册表按扩展名认领 scel`() {
        assertEquals(SogouScelLexiconParser, LexiconFormats.findByFileName("ciku.scel"))
        assertEquals(SogouScelLexiconParser, LexiconFormats.findByFileName("CIKU.SCEL"))
    }

    @Test
    fun `解析高校词库并读出标题与词条`() {
        val parsed = SogouScelLexiconParser.parse(
            "sogou-university-subset.scel",
            fixture("sogou-university-subset.scel"),
        )
        assertEquals(40, parsed.entries.size)
        val first = parsed.entries.first()
        assertEquals("阿巴嘎旗委党校", first.word)
        assertEquals("a ba ga qi wei dang xiao", first.code)
        assertTrue(parsed.entries.all { it.word.isNotEmpty() && it.code.isNotEmpty() })
    }

    @Test
    fun `解析 ECS 词库并保留同音词组`() {
        val parsed = SogouScelLexiconParser.parse(
            "sogou-network-neologisms-ecs-subset.scel",
            fixture("sogou-network-neologisms-ecs-subset.scel"),
        )
        assertEquals(64, parsed.entries.size)
        val first = parsed.entries.first()
        assertEquals("阿斌", first.word)
        assertEquals("a bin", first.code)
        assertEquals("qing qing", parsed.entries.first { it.word == "轻轻" }.code)
        val qingqing = parsed.entries.filter { it.code == "qing qing" }.map { it.word }
        assertTrue("同音词组的每个词都应保留：$qingqing", qingqing.containsAll(listOf("晴晴", "清清", "轻轻")))
    }

    @Test
    fun `解析多词同音组的 DCS 词库`() {
        val parsed = SogouScelLexiconParser.parse("sogou-errenzhuan.scel", fixture("sogou-errenzhuan.scel"))
        assertEquals(2615, parsed.entries.size)
        assertEquals("矮子步", parsed.entries.first().word)
        assertEquals("ai zi bu", parsed.entries.first().code)
        assertEquals("坐中央", parsed.entries.last().word)
        assertEquals("zuo zhong yang", parsed.entries.last().code)
    }

    @Test
    fun `每个词条的拼音音节数与字数一致`() {
        for (name in listOf(
            "sogou-university-subset.scel",
            "sogou-government-subset.scel",
            "sogou-network-neologisms-ecs-subset.scel",
            "sogou-errenzhuan.scel",
        )) {
            val parsed = SogouScelLexiconParser.parse(name, fixture(name))
            assertTrue("$name 词条数应大于 0", parsed.entries.isNotEmpty())
            val mismatched = parsed.entries.filter { it.word.length != it.code.split(' ').size }
            assertTrue("$name 有 ${mismatched.size} 条音节数不匹配：${mismatched.take(3)}", mismatched.isEmpty())
        }
    }

    @Test
    fun `内容识别选中 scel 解析器`() {
        val bytes = fixture("sogou-government-subset.scel")
        assertEquals(SogouScelLexiconParser, LexiconFormats.detect("ciku.scel", bytes))
        assertEquals(40, LexiconFormats.detect("ciku.scel", bytes)!!.parse("ciku.scel", bytes).entries.size)
    }

    @Test(expected = LexiconFormatException::class)
    fun `截断的 ECS 词库被拒绝`() {
        val bytes = fixture("sogou-network-neologisms-ecs-subset.scel")
        SogouScelLexiconParser.parse("bad.scel", bytes.copyOf(bytes.size - 10))
    }

    @Test(expected = LexiconFormatException::class)
    fun `非搜狗文件被拒绝`() {
        SogouScelLexiconParser.parse("bad.scel", ByteArray(0x2000) { 0x41 })
    }

    @Test(expected = LexiconFormatException::class)
    fun `过小的文件被拒绝`() {
        SogouScelLexiconParser.parse("bad.scel", ByteArray(16))
    }
}
