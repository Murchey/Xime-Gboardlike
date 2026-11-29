package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
