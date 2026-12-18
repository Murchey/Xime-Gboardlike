package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XunfeiDictImporterTest {
    private val readings = mapOf(
        '银' to listOf("yin"),
        '行' to listOf("xing", "hang"),
        '长' to listOf("chang", "zhang"),
        '的' to listOf("de", "di"),
        '好' to listOf("hao"),
        '家' to listOf("jia"),
    )

    @Test
    fun `逐字取最高频读音并连写`() {
        val result = XunfeiDictImporter.buildEntries(
            listOf(XunfeiDictParser.Word("银行", 0), XunfeiDictParser.Word("好的", 0)),
            readings,
        )
        assertEquals(listOf("yin xing", "hao de"), result.entries.map { it.code })
        assertEquals(0, result.unsupportedWords)
    }

    @Test
    fun `整词反查可用时优先使用并校验音节`() {
        val lookup = mapOf("银行" to "yin hang", "行" to "hang xing", "银行家" to "yin hang jia")
        val result = XunfeiDictImporter.buildEntries(
            listOf(XunfeiDictParser.Word("银行", 0), XunfeiDictParser.Word("行", 0), XunfeiDictParser.Word("银行家", 0)),
            readings,
            lookup = { lookup[it].orEmpty() },
        )
        assertEquals("yin hang", result.entries[0].code)
        assertEquals("xing", result.entries[1].code)
        assertEquals("yin hang jia", result.entries[2].code)
    }

    @Test
    fun `非拼音反查结果被丢弃并回退逐字读音`() {
        val result = XunfeiDictImporter.buildEntries(
            listOf(XunfeiDictParser.Word("银行", 0)),
            readings,
            lookup = { "tghn" },
        )
        assertEquals("yin xing", result.entries.single().code)
        assertNull(XunfeiPinyin.chooseLookupCode("银行", "tghn", readings))
    }

    @Test
    fun `英文词转小写 不支持的字计入跳过`() {
        val result = XunfeiDictImporter.buildEntries(
            listOf(
                XunfeiDictParser.Word("Hello", 0),
                XunfeiDictParser.Word("讯飞AI", 0),
                XunfeiDictParser.Word("好", 1),
            ),
            readings,
        )
        assertEquals(listOf("hello", "hao"), result.entries.map { it.code })
        assertEquals(1, result.unsupportedWords)
        assertEquals(1, result.contactCount)
    }

    @Test
    fun `单字读音表按权重排序并忽略整词和非法码`() {
        val parsed = XunfeiPinyin.parseReadings(
            sequenceOf(
                "name: pinyin_simp",
                "...",
                "行\thang\t3209",
                "行\txing\t35822",
                "银\tyin\t100",
                "银行\tyin hang\t5",
                "坏\t123\t10",
                "略\tlue\t10",
            ),
        )
        assertEquals(listOf("xing", "hang"), parsed['行'])
        assertEquals(listOf("yin"), parsed['银'])
        assertNull(parsed['坏'])
        assertEquals(listOf("lve"), parsed['略'])
        assertEquals("lve", XunfeiPinyin.chooseLookupCode("略", "lve", parsed))
        assertEquals("yin xing", XunfeiPinyin.fallbackCode("银行", parsed))
    }

    @Test
    fun `建议名与同名序号`() {
        assertEquals("讯飞用户词库", XunfeiDictImporter.suggestedName("user_dict.txt"))
        assertEquals("我的词库", XunfeiDictImporter.suggestedName("我的词库.txt"))
        assertEquals("讯飞用户词库", XunfeiDictImporter.uniqueDisplayName("讯飞用户词库", emptyList()))
        assertEquals("讯飞用户词库 2", XunfeiDictImporter.uniqueDisplayName("讯飞用户词库", listOf("讯飞用户词库")))
        assertEquals("讯飞用户词库 3", XunfeiDictImporter.uniqueDisplayName("讯飞用户词库", listOf("讯飞用户词库", "讯飞用户词库 2")))
        assertEquals("讯飞用户词库", XunfeiDictImporter.suggestedName("user_dict (1).txt"))
        assertTrue(XunfeiDictImporter.suggestedName("USER_DICT.TXT").contains("讯飞"))
    }
}
