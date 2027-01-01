package com.kingzcheung.xime.rime

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class T9CandidatePolicyAssetTest {
    private val roots = listOf(File("src/main/assets/rime"), File("src/main/assets-upstream/rime"))

    @Test fun `九键限制单字提权并保留简拼和既有长音节容错`() {
        for (root in roots) {
            val schema = File(root, "t9_pinyin.schema.yaml").readText()
            assertTrue(schema.contains("single_char_promote_max: 3"))
            assertTrue(schema.contains("dictionary: rime_ice"))
            assertTrue(schema.contains("prism: t9_pinyin"))
            assertTrue(schema.contains("abbrev/^([a-z]).+$/$1/"))
            assertTrue(schema.contains("derive/ong$/on/"))
            assertFalse(schema.contains("derive/([aeiou])ng$/"))
            assertFalse(schema.contains("derive/([dtngkhrzcs])o(u|ng)$/"))
            assertFalse(schema.contains("derive/ao$/oa/"))
            assertFalse(schema.contains("derive/([iu])a(o|ng?)$/"))
            assertFalse(schema.contains("max_homophones:"))
        }
    }

    @Test fun `补充词表有来源且每个词注音和限权有效`() {
        val root = roots.first()
        val dict = File(root, "rime_ice.dict.yaml").readText()
        assertTrue(dict.contains("cn_dicts/wanxiang_common"))
        val source = File(root, "cn_dicts/wanxiang_common.dict.yaml").readText()
        assertTrue(source.contains("CC BY 4.0"))
        val entries = source.lineSequence().filter { it.contains("	") && !it.startsWith("#") }
            .map { it.split("	") }.toList()
        assertEquals(80, entries.size)
        assertEquals(entries.size, entries.map { it[0] to it[1] }.toSet().size)
        for (entry in entries) {
            assertEquals(3, entry.size)
            assertEquals(entry[0].length, entry[1].split(" ").size)
            assertTrue(entry[1].matches(Regex("[a-z]+( [a-z]+)*")))
            val cap = when (entry[0].length) { 2 -> 3333; 3 -> 500; else -> 343 }
            assertTrue(entry[2].toInt() in 1..cap)
        }
        assertEquals("jiao zhi tou", entries.single { it[0] == "脚趾头" }[1])
        assertEquals("hui qu zai shuo", entries.single { it[0] == "回去再说" }[1])
    }
}
