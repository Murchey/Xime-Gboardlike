package com.kingzcheung.xime.dictionary

import com.kingzcheung.xime.lexicon.SogouScelLexiconParser
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.DictionaryHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportedDictManagerTest {

    @Test
    fun `buildDictYaml writes rime header and spaced codes`() {
        val text = ImportedDictManager.buildDictYaml(
            id = "xime_import_ab12cd34",
            entries = listOf(
                DictEntry("你好", "ni hao", 1),
                DictEntry("中国", "zhong guo", null),
            ),
        )
        assertTrue(text.contains("name: xime_import_ab12cd34"))
        assertTrue(text.contains("sort: by_weight"))
        assertTrue(text.contains("你好\tni hao\t1"))
        assertTrue(text.contains("中国\tzhong guo\n"))
        val parsed = DictionaryHelper.parseDictEntries(text)
        assertEquals(listOf("你好", "中国"), parsed.map { it.word })
        assertEquals(listOf("ni hao", "zhong guo"), parsed.map { it.code })
    }

    @Test
    fun `real errenzhuan scel can be written as rime dict`() {
        val bytes = javaClass.classLoader!!.getResourceAsStream("scel/sogou-errenzhuan.scel")!!
            .use { it.readBytes() }
        val parsed = SogouScelLexiconParser.parse("sogou-errenzhuan.scel", bytes)
        val entries = parsed.entries.map { DictEntry(it.word, it.code, it.weight) }
        val text = ImportedDictManager.buildDictYaml("xime_import_real_test", entries)
        val roundTrip = DictionaryHelper.parseDictEntries(text)
        assertEquals(2615, roundTrip.size)
        assertEquals("矮子步", roundTrip.first().word)
        assertEquals("ai zi bu", roundTrip.first().code)
    }

    @Test
    fun `upsert creates managed packs block and keeps user content`() {
        val result = ImportedDictManager.upsertManagedPackBlock(
            original = "patch:\n  menu/page_size: 7\n",
            namespace = "translator",
            packNames = listOf("xime_import_ab12cd34"),
        )
        assertTrue(result.contains("\"translator/packs/+\":"))
        assertTrue(result.contains("    - xime_import_ab12cd34"))
        assertTrue(result.contains("menu/page_size: 7"))
        val second = ImportedDictManager.upsertManagedPackBlock(
            original = result,
            namespace = "translator",
            packNames = listOf("xime_import_ab12cd34", "xime_import_ff00aa11"),
        )
        assertEquals(1, Regex("translator/packs/\\+").findAll(second).count())
        assertTrue(second.contains("- xime_import_ff00aa11"))
    }

    @Test
    fun `removing managed block restores original patch`() {
        val original = "patch:\n  menu/page_size: 7\n"
        val withBlock = ImportedDictManager.upsertManagedPackBlock(
            original, "translator", listOf("xime_import_ab12cd34"),
        )
        val cleaned = ImportedDictManager.removeManagedBlock(withBlock)
        assertEquals(original.trimEnd(), cleaned)
    }

    @Test
    fun `parsePacks reads list and replace mode overrides`() {
        val schema = """
            translator:
              dictionary: pinyin_simp
              packs:
                - user_simp
                - custom_pack
            other:
              packs:
                - ignored
        """.trimIndent()
        assertEquals(listOf("user_simp", "custom_pack"), ImportedDictManager.parsePacks(schema, "translator"))
        assertEquals(emptyList<String>(), ImportedDictManager.parsePacks(schema, "unknown"))

        val text = ImportedDictManager.upsertManagedPackBlock(
            original = "patch:\n  # >>> xime-imported-dicts\n  # <<< xime-imported-dicts\n",
            namespace = "translator",
            packNames = listOf("xime_import_1"),
            replacePacks = true,
        )
        assertTrue(text.contains("\"translator/packs\":"))
        assertFalse(text.contains("\"translator/packs/+\":"))
    }

    @Test
    fun `adopt merges third party packs append block`() {
        val text = "patch:\n  \"translator/packs/+\":\n    - third_party_dict\n  menu/page_size: 7\n"
        val (cleaned, adopted) = ImportedDictManager.adoptOutsideAppendPacks(text, "translator")
        assertEquals(listOf("third_party_dict"), adopted)
        assertFalse(cleaned.contains("third_party_dict"))
        assertTrue(cleaned.contains("menu/page_size: 7"))
    }

    @Test
    fun `translator detection and pinyin scheme filtering`() {
        val script = "engine:\n  translators:\n    - punct_translator\n    - script_translator\n"
        val table = "engine:\n  translators:\n    - table_translator\n"
        assertEquals(
            ImportedDictManager.TranslatorInfo("script_translator", "translator"),
            ImportedDictManager.parseMainTranslator(script),
        )
        assertTrue(ImportedDictManager.isPinyinSchema("t9_pinyin", script))
        assertTrue(ImportedDictManager.isPinyinSchema("double_pinyin", script))
        assertFalse(ImportedDictManager.isPinyinSchema("wubi86", table))
        assertFalse(ImportedDictManager.isPinyinSchema("handwriting", script))
        assertNull(ImportedDictManager.parseMainTranslator("engine:\n  translators:\n    - punct_translator\n"))
    }

    @Test
    fun `t9 inline packs block keeps native user pack first`() {
        val text = ImportedDictManager.upsertManagedPackBlock(
            original = "patch:\n  menu/page_size: 7\n",
            namespace = "translator",
            packNames = listOf("user_t9_pinyin", "xime_import_ab12cd34"),
            replacePacks = true,
            inline = true,
        )
        assertTrue(text.contains("\"translator/packs\": [\"user_t9_pinyin\", \"xime_import_ab12cd34\"]"))
        assertFalse(text.contains("packs/+"))
    }

    @Test
    fun `adopt explicit packs line removes it and returns items`() {
        val text = "patch:\n" +
            "  \"translator/packs\": [\"user_t9_pinyin\"]\n" +
            "  menu/page_size: 7\n"
        val (cleaned, adopted) = ImportedDictManager.adoptOutsideExplicitPacks(text, "translator")
        assertEquals(listOf("user_t9_pinyin"), adopted)
        assertFalse(cleaned.contains("translator/packs"))
        assertTrue(cleaned.contains("menu/page_size: 7"))
    }

    @Test
    fun `activePackIds respects enabled state scheme and namespace`() {
        val records = listOf(
            ImportedDictManager.ImportedDict("a", "a", 1, listOf("rime_ice"), mapOf("rime_ice" to "translator"), enabled = true),
            ImportedDictManager.ImportedDict("b", "b", 1, listOf("rime_ice"), mapOf("rime_ice" to "translator"), enabled = false),
            ImportedDictManager.ImportedDict("c", "c", 1, listOf("rime_ice"), mapOf("rime_ice" to "custom"), enabled = true),
            ImportedDictManager.ImportedDict("d", "d", 1, listOf("t9_pinyin"), mapOf("t9_pinyin" to "translator"), enabled = true),
        )
        assertEquals(listOf("a"), ImportedDictManager.activePackIds(records, "rime_ice", "translator"))
        assertEquals(listOf("d"), ImportedDictManager.activePackIds(records, "t9_pinyin", "translator"))
    }
}
