package com.kingzcheung.xime.rerank

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinRankGateTest {

    private val baseSchemas = listOf(
        "rime_ice",
        "double_pinyin",
        "double_pinyin_abc",
        "double_pinyin_flypy",
        "double_pinyin_jiajia",
        "double_pinyin_mspy",
        "double_pinyin_sogou",
        "double_pinyin_ziguang",
    )

    private fun allowed(schemaId: String): Boolean =
        PinyinRankGate.allows(schemaId, sensitive = false, privacy = false, host = true, ascii = false)

    @Test
    fun `默认与空白方案安全拒绝`() {
        assertFalse(PinyinRankGate.allows("rime_ice", false, false, false, false))
        assertFalse(PinyinRankGate.allows("", false, false, true, false))
        assertFalse(PinyinRankGate.allows("   ", false, false, true, false))
    }

    @Test
    fun `内置全拼与七个双拼允许`() {
        for (schema in baseSchemas) assertTrue(schema, allowed(schema))
    }

    @Test
    fun `内置拼音的十四十七十八格键派生方案允许`() {
        for (base in baseSchemas) {
            for (layout in listOf("14", "17", "18")) {
                for (suffix in listOf("", "_abcde")) {
                    val id = "${base}_${layout}jian$suffix"
                    assertTrue(id, allowed(id))
                }
            }
        }
    }

    @Test
    fun `仅内置拼音九键允许`() {
        assertTrue(allowed("t9_pinyin"))
        for (id in listOf("t9_pinyin_14jian", "t9", "t9_pinyin_18jian_abcde")) {
            assertFalse(id, allowed(id))
        }
    }

    @Test
    fun `非拼音与第三方方案拒绝`() {
        val rejected = listOf(
            "wubi86", "wubi86_pinyin", "wubi86_trad", "wubi98",
            "handwriting", "stroke", "stroke_14jian",
            "english", "melt_eng", "radical_pinyin", "numbers", "pinyin_simp",
            "luna_pinyin", "double_pinyin_flypy_custom", "double_pinyin_extra_14jian",
            "rime_ice_custom", "rime_ice_26jian", "rime_ice_14jian_abcde_x",
            "pinyin_14jian", "pinyin_17jian_abcde", "pinyin_18jian",
            "rime_ice ", "RIME_ICE", "t9_pinyin ",
        )
        for (id in rejected) assertFalse(id, allowed(id))
    }

    @Test
    fun `敏感隐私非宿主与英文模式逐一拒绝`() {
        val schema = "rime_ice"
        assertFalse(PinyinRankGate.allows(schema, sensitive = true, privacy = false, host = true, ascii = false))
        assertFalse(PinyinRankGate.allows(schema, sensitive = false, privacy = true, host = true, ascii = false))
        assertFalse(PinyinRankGate.allows(schema, sensitive = false, privacy = false, host = false, ascii = false))
        assertFalse(PinyinRankGate.allows(schema, sensitive = false, privacy = false, host = true, ascii = true))
        assertFalse(PinyinRankGate.allows(schema, sensitive = true, privacy = true, host = false, ascii = true))
    }

    @Test
    fun `九键和格键双拼同样受敏感门控约束`() {
        for (id in listOf("t9_pinyin", "double_pinyin_flypy_14jian", "double_pinyin_flypy_17jian_abcde")) {
            assertTrue(id, allowed(id))
            assertFalse(id, PinyinRankGate.allows(id, sensitive = true, privacy = false, host = true, ascii = false))
            assertFalse(id, PinyinRankGate.allows(id, sensitive = false, privacy = true, host = true, ascii = false))
            assertFalse(id, PinyinRankGate.allows(id, sensitive = false, privacy = false, host = false, ascii = false))
            assertFalse(id, PinyinRankGate.allows(id, sensitive = false, privacy = false, host = true, ascii = true))
        }
    }
}
