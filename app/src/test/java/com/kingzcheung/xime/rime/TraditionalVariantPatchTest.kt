package com.kingzcheung.xime.rime

import org.junit.Assert.assertEquals
import com.kingzcheung.xime.settings.BuiltinPackages
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TraditionalVariantPatchTest {
    private val schema = """
        switches:
          - name: traditionalization
            states: [ 简, 繁 ]
          - name: emoji
            states: [ 💀, 😄 ]
        engine:
          filters:
            - simplifier@emoji
            - simplifier@traditionalize
        emoji:
          option_name: emoji
          opencc_config: emoji.json
        traditionalize:
          option_name: traditionalization
          opencc_config: s2t.json
    """.trimIndent()

    @Test
    fun `只有第三方方案显示强制替换实验开关`() {
        assertTrue(BuiltinPackages.isBuiltinSchema("rime_ice"))
        assertTrue(BuiltinPackages.isBuiltinSchema("double_pinyin_flypy"))
        assertTrue(BuiltinPackages.isBuiltinSchema("wubi86_trad"))
        assertFalse(BuiltinPackages.isBuiltinSchema("luna_pinyin"))
        assertFalse(BuiltinPackages.isBuiltinSchema("my_thirdparty_schema"))
    }

    @Test
    fun `只识别带开关的简繁转换而不碰emoji`() {
        assertEquals(listOf("traditionalize/opencc_config"), TraditionalVariantPatch.targetKeys(schema))
        val wubi = schema.replace("traditionalize:", "tradition:")
        assertEquals(listOf("tradition/opencc_config"), TraditionalVariantPatch.targetKeys(wubi))
    }

    @Test
    fun `真实内置方案只补丁简繁转换而不改emoji`() {
        val schemaDir = java.io.File("src/main/assets/rime")
        val traditionalizeSchemas = listOf(
            "rime_ice", "double_pinyin", "double_pinyin_abc", "double_pinyin_flypy",
            "double_pinyin_jiajia", "double_pinyin_mspy", "double_pinyin_sogou", "double_pinyin_ziguang",
            "t9_pinyin"
        )
        for (id in traditionalizeSchemas) {
            val yaml = java.io.File(schemaDir, "$id.schema.yaml").readText()
            assertEquals(id, listOf("traditionalize/opencc_config"), TraditionalVariantPatch.targetKeys(yaml))
        }
        for (id in listOf("wubi86_trad", "wubi86_trad_pinyin")) {
            val yaml = java.io.File(schemaDir, "$id.schema.yaml").readText()
            assertEquals(id, listOf("tradition/opencc_config"), TraditionalVariantPatch.targetKeys(yaml))
        }
    }

    @Test
    fun `补丁幂等且保留其他自定义配置`() {
        val existing = "patch:\n  speller/algebra: []\n"
        val updated = TraditionalVariantPatch.apply(existing, listOf("traditionalize/opencc_config"), "s2tw.json")!!
        assertTrue(updated.contains("  speller/algebra: []"))
        assertTrue(updated, updated.contains("'traditionalize/opencc_config': s2tw.json"))
        assertEquals(updated, TraditionalVariantPatch.apply(updated, listOf("traditionalize/opencc_config"), "s2tw.json"))
        val changed = TraditionalVariantPatch.apply(updated, listOf("traditionalize/opencc_config"), "s2mo.json")!!
        assertTrue(changed.contains("s2mo.json"))
        assertFalse(changed.contains("s2tw.json"))
    }

    @Test
    fun `已生效补丁在后续追加运行时配置后保持文件原样`() {
        val keys = listOf("traditionalize/opencc_config")
        val managed = TraditionalVariantPatch.apply("patch:\n  translator/max_sentences: 4\n", keys, "s2hk.json")!!
        val appended = managed.trimEnd() + "\n  grammar/language: XimeGboard\n  translator/contextual_suggestions: true\n"
        assertEquals(appended, TraditionalVariantPatch.apply(appended, keys, "s2hk.json"))
        val changed = TraditionalVariantPatch.apply(appended, keys, "s2mo.json")!!
        assertTrue(changed.contains("s2mo.json"))
        assertFalse(changed.contains("s2hk.json"))
        assertTrue(changed.contains("grammar/language: XimeGboard"))
    }

    @Test
    fun `不再需要的托管键会被移除并恢复原行`() {
        val original = "patch:\n  emoji/opencc_config: emoji.json\n"
        val both = TraditionalVariantPatch.apply(original, listOf("emoji/opencc_config", "traditionalize/opencc_config"), "s2hk.json")!!
        val cleaned = TraditionalVariantPatch.apply(both, listOf("traditionalize/opencc_config"), "s2hk.json")!!
        assertTrue(cleaned.contains("emoji/opencc_config: emoji.json"))
        assertFalse(cleaned.contains("xime-traditional-variant-original"))
        assertEquals(1, cleaned.lines().count { it.endsWith("# xime-traditional-variant") })
    }

    @Test
    fun `恢复后还原用户原值`() {
        val existing = "patch:\n  traditionalize/opencc_config: custom.json\n  grammar/language: luna\n"
        val updated = TraditionalVariantPatch.apply(existing, listOf("traditionalize/opencc_config"), "s2tw.json")!!
        assertFalse(updated, updated.contains(": custom.json"))
        val restored = TraditionalVariantPatch.restore(updated)
        assertEquals(existing, restored)
    }

    @Test
    fun `仅含托管补丁的文件在撤销后删除`() {
        val updated = TraditionalVariantPatch.apply(null, listOf("traditionalize/opencc_config"), "s2hk.json")!!
        assertTrue(updated, updated.contains("'traditionalize/opencc_config': s2hk.json"))
        assertNull(TraditionalVariantPatch.restore(updated))
    }
}
