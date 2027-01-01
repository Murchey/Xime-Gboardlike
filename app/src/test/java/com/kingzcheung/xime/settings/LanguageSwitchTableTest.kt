package com.kingzcheung.xime.settings

import com.kingzcheung.xime.settings.BuiltinPackages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageSwitchTableTest {
    private val english = LanguageSwitchTable.ENGLISH_ID

    @Test
    fun defaultsUseCurrentSchemaAndEnglish() {
        assertEquals(listOf("wubi86", english), LanguageSwitchTable.defaults("wubi86", listOf("rime_ice", "wubi86")))
        assertEquals(listOf("rime_ice", english), LanguageSwitchTable.defaults("removed", listOf("rime_ice")))
        assertEquals(listOf(english), LanguageSwitchTable.defaults("removed", emptyList()))
    }

    @Test
    fun normalizationPreservesOrderAndSkipsRemovedOrDuplicateSchemas() {
        assertEquals(
            listOf(english, "wubi86", "rime_ice"),
            LanguageSwitchTable.normalize(listOf(english, "wubi86", "removed", "wubi86", "rime_ice"), "rime_ice", listOf("rime_ice", "wubi86")),
        )
    }

    @Test
    fun singleSelectionDoesNotReintroduceEnglish() {
        assertEquals(listOf("wubi86"), LanguageSwitchTable.normalize(listOf("wubi86"), "rime_ice", listOf("rime_ice", "wubi86")))
    }

    @Test
    fun allRemovedEntriesFallBackToCurrentAndEnglish() {
        assertEquals(listOf("rime_ice", english), LanguageSwitchTable.normalize(listOf("removed"), "rime_ice", listOf("rime_ice")))
    }

    @Test
    fun newlyDeployedSchemasAreInsertedBeforeEnglish() {
        assertEquals(
            listOf("wubi86", "rime_ice", english),
            LanguageSwitchTable.mergeNewlyAvailable(
                entries = listOf("wubi86", english),
                available = listOf("wubi86", "rime_ice"),
                known = setOf("wubi86"),
            ),
        )
    }

    @Test
    fun newlyDeployedSchemasAppendWhenEnglishIsAbsent() {
        assertEquals(
            listOf("wubi86", "rime_ice"),
            LanguageSwitchTable.mergeNewlyAvailable(
                entries = listOf("wubi86"),
                available = listOf("wubi86", "rime_ice"),
                known = setOf("wubi86"),
            ),
        )
    }

    @Test
    fun manuallyRemovedSchemaIsNotReintroduced() {
        // 用户已手动移除 rime_ice：它已在已知快照里，不应再被补回。
        assertEquals(
            listOf("wubi86", english),
            LanguageSwitchTable.mergeNewlyAvailable(
                entries = listOf("wubi86", english),
                available = listOf("wubi86", "rime_ice"),
                known = setOf("wubi86", "rime_ice"),
            ),
        )
    }

    @Test
    fun firstSnapshotAddsNothingEvenWhenSchemasAreMissing() {
        assertEquals(
            listOf("wubi86", english),
            LanguageSwitchTable.mergeNewlyAvailable(
                entries = listOf("wubi86", english),
                available = listOf("rime_ice", "wubi86", "double_pinyin"),
                known = null,
            ),
        )
    }

    @Test
    fun existingEntriesKeepOrderWhenNothingNewIsDeployed() {
        val entries = listOf(english, "wubi86", "rime_ice")
        assertEquals(
            entries,
            LanguageSwitchTable.mergeNewlyAvailable(entries, listOf("wubi86", "rime_ice"), setOf("wubi86", "rime_ice")),
        )
    }

    @Test
    fun builtInEnglishSchemaIsHiddenFromInputSchemeLists() {
        assertTrue(BuiltinPackages.isHiddenInputSchema("english"))
        assertFalse(BuiltinPackages.isHiddenInputSchema("rime_ice"))
        assertFalse(BuiltinPackages.isHiddenInputSchema("wubi86"))
        // 语言切换表可用方案不再包含实际 english 方案时，旧表项会被清理，仅保留 __english__。
        assertEquals(
            listOf("wubi86", english),
            LanguageSwitchTable.normalize(
                listOf("wubi86", "english", english),
                current = "wubi86",
                available = listOf("wubi86"),
            ),
        )
    }

    @Test
    fun englishSchemaOccupiesTheEnglishPosition() {
        val entries = listOf("rime_ice", "english", english)
        assertEquals("rime_ice", LanguageSwitchTable.next(entries, "english", ascii = false))
        assertEquals("rime_ice", LanguageSwitchTable.next(entries, "english", ascii = true))
        assertEquals("english", LanguageSwitchTable.next(entries, "rime_ice", ascii = false))
        assertEquals("rime_ice", LanguageSwitchTable.next(listOf("rime_ice", english), "english", ascii = false))
    }

    @Test
    fun englishSchemaInMiddleDoesNotSkipFollowingSchemas() {
        val entries = listOf("wubi86", "english", "double_pinyin_flypy", "t9_pinyin", english)
        assertEquals("english", LanguageSwitchTable.next(entries, "wubi86", ascii = false))
        assertEquals("double_pinyin_flypy", LanguageSwitchTable.next(entries, "english", ascii = true))
        assertEquals("t9_pinyin", LanguageSwitchTable.next(entries, "double_pinyin_flypy", ascii = false))
        assertEquals(english, LanguageSwitchTable.next(entries, "t9_pinyin", ascii = false))
        // 从 t9_pinyin 的英文直输态继续，绕回表首 wubi86
        assertEquals("wubi86", LanguageSwitchTable.next(entries, "t9_pinyin", ascii = true))
    }

    @Test
    fun asciiDirectOnChineseSchemaAdvancesFromEnglishPosition() {
        val entries = listOf("rime_ice", "wubi86", english)
        assertEquals("rime_ice", LanguageSwitchTable.next(entries, "rime_ice", ascii = true))
        assertEquals("rime_ice", LanguageSwitchTable.next(entries, "wubi86", ascii = true))
    }

    @Test
    fun cycleIncludesEnglishAndWrapsInConfiguredOrder() {
        val entries = listOf("wubi86", english, "rime_ice")
        assertEquals(english, LanguageSwitchTable.next(entries, "wubi86", false))
        assertEquals("rime_ice", LanguageSwitchTable.next(entries, "wubi86", true))
        assertEquals("wubi86", LanguageSwitchTable.next(entries, "rime_ice", false))
        assertEquals("wubi86", LanguageSwitchTable.next(entries, "removed", false))
        assertEquals("wubi86", LanguageSwitchTable.next(listOf("wubi86"), "wubi86", true))
        assertNull(LanguageSwitchTable.next(emptyList(), "wubi86", false))
    }
}
