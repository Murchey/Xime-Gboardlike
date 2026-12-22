package com.kingzcheung.xime.personalngram

import com.kingzcheung.xime.settings.DictEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalNgramUserDictTest {
    @Test fun `词典词条只取有效中文并去重`() {
        val entries = listOf(
            DictEntry("你在干吗", "nzgm", 2),
            DictEntry("你在干嘛", "nzgm", 3),
            DictEntry("你在干吗", "nzgm_alt", 1),
            DictEntry("hello", "hello", 5),
            DictEntry("已删词", "ysc", -1),
            DictEntry("无频率词", "wpl", null),
            DictEntry("你，在", "nz", 1),
        )
        assertEquals(
            listOf("你在干吗", "你在干嘛", "无频率词", "你在"),
            PersonalNgramUserDict.corpusLines(entries),
        )
    }

    @Test fun `用户词典语料可训练出个人偏好`() {
        val lines = PersonalNgramUserDict.corpusLines(listOf(DictEntry("你在干吗", "nzgm", 5)))
        val model = PersonalNgramModel.train(lines, 1L)!!
        assertEquals(1, model.sentenceCount)
        assertTrue(model.score("你在干吗")!! > model.score("你在干嘛")!!)
    }

    @Test fun `词典转语料遵守数量上限`() {
        val entries = (0 until PersonalNgramUserDict.MAX_WORDS + 20).map { i ->
            DictEntry((0x4E00 + i).toChar().toString(), "c$i", 1)
        }
        val lines = PersonalNgramUserDict.corpusLines(entries)
        assertEquals(PersonalNgramUserDict.MAX_WORDS, lines.size)
        assertTrue(lines.sumOf { it.length } <= PersonalNgramUserDict.MAX_CHARS)
    }
}
