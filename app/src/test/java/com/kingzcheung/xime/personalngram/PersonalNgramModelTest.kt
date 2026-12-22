package com.kingzcheung.xime.personalngram

import com.kingzcheung.xime.rerank.CandidateRerankEngine
import com.kingzcheung.xime.rerank.RerankCandidate
import com.kingzcheung.xime.rerank.RerankPage
import com.kingzcheung.xime.rerank.RerankRequestContext
import com.kingzcheung.xime.rerank.RerankWord
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalNgramModelTest {
    @Test fun `个人语料只保留中文并训练出偏向个人用法的分数`() {
        val model = PersonalNgramModel.train(listOf("你在干吗我想去找你了"), 123L)!!
        assertEquals(1, model.sentenceCount)
        assertEquals(10, model.charCount)
        val personal = model.score("你在干吗我想去找你了")!!
        val common = model.score("你在干嘛我想去找你了")!!
        assertTrue("personal=$personal common=$common", personal > common)
        assertNull(model.score("abc!"))
    }

    @Test fun `模型 JSON 序列化往返后分数一致`() {
        val model = PersonalNgramModel.train(listOf("今天天气真好", "今天天气真好"), 456L)!!
        val json = model.toJson()
        val parsed = PersonalNgramModel.fromJson(json)!!
        assertEquals(model.sentenceCount, parsed.sentenceCount)
        assertEquals(model.charCount, parsed.charCount)
        assertEquals(456L, parsed.trainedAt)
        assertEquals(model.score("今天天气真好")!!, parsed.score("今天天气真好")!!, 1e-12)
        assertNull(PersonalNgramModel.fromJson("invalid"))
    }

    @Test fun `中文提取过滤标点和字母`() {
        assertEquals("今天天气", PersonalNgramText.cjkOnly("今天天气Hello"))
    }

    @Test fun `个人 N-gram 分数可以驱动候选重排且不完整分数被忽略`() {
        val page = RerankPage(
            0,
            listOf(
                sentence(0, "你在干嘛我想去找你了"),
                sentence(1, "你在干吗我想去找你了"),
            ),
        )
        val ctx = RerankRequestContext("", true, true, "nizaiganma", "rime_ice")
        val weights = com.kingzcheung.xime.rerank.RerankFusionWeights(
            baseWeight = 1.0, modelWeight = 0.0, personalNgramWeight = 1.0,
            wordQualityWeight = 0.0, fewerWordsWeight = 0.0, contextOverlapWeight = 0.0,
            singleCharWeight = 0.0, activeMargin = 0.0, pauseMargin = 0.0,
        )
        assertEquals(listOf(1, 0), CandidateRerankEngine.order(page, ctx, null, weights, mapOf(0 to -5.0, 1 to -2.0)))
        assertNull(CandidateRerankEngine.order(page, ctx, null, weights, mapOf(0 to -5.0)))
    }

    @Test fun `每日训练时间当天未到取今天已过取明天`() {
        val zone = TimeZone.getTimeZone("Asia/Shanghai")
        val cal = java.util.Calendar.getInstance(zone).apply {
            set(2026, java.util.Calendar.DECEMBER, 22, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val later = PersonalNgramScheduler.nextTriggerMillis(now, 15, 30, zone)
        val laterCal = java.util.Calendar.getInstance(zone).apply { timeInMillis = later }
        assertEquals(22, laterCal.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals(15, laterCal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(30, laterCal.get(java.util.Calendar.MINUTE))
        val nextDay = PersonalNgramScheduler.nextTriggerMillis(now, 9, 0, zone)
        val nextCal = java.util.Calendar.getInstance(zone).apply { timeInMillis = nextDay }
        assertEquals(23, nextCal.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals(9, nextCal.get(java.util.Calendar.HOUR_OF_DAY))
    }


    @Test fun `模型 JSON 校验拒绝空统计负数和错误版本`() {
        assertNull(PersonalNgramModel.fromJson("{\"version\":1,\"sentences\":1,\"chars\":1,\"uni\":{\"a\":0},\"bi\":{},\"tri\":{}}"))
        assertNull(PersonalNgramModel.fromJson("{\"version\":1,\"sentences\":1,\"chars\":1,\"uni\":{\"a\":1},\"bi\":{\"x\":-1},\"tri\":{}}"))
        assertNull(PersonalNgramModel.fromJson("{\"version\":2,\"sentences\":1,\"chars\":1,\"uni\":{\"a\":1},\"bi\":{},\"tri\":{}}"))
        assertNull(PersonalNgramModel.fromJson("{\"version\":1,\"sentences\":-1,\"chars\":1,\"uni\":{\"a\":1},\"bi\":{},\"tri\":{}}"))
    }

    private fun sentence(index: Int, text: String): RerankCandidate {
        val w = RerankWord(text, 0.0, text.length, text.length, 0, 0.0, 0, text.length)
        return RerankCandidate(index, text, "", "sentence", 0.0, true, 0.0, 0, text.length, listOf(w))
    }
}
