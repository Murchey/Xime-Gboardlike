package com.kingzcheung.xime.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiSkinToneDataTest {

    @Test
    fun `普通多肤色表情包含默认与五档肤色`() {
        val family = EmojiSkinToneData.familyFor("👋")
        assertEquals(listOf("👋", "👋🏻", "👋🏼", "👋🏽", "👋🏾", "👋🏿"), family)
        assertTrue(EmojiSkinToneData.hasVariants("👋"))
    }

    @Test
    fun `握手保留二十五种双人肤色组合`() {
        val family = EmojiSkinToneData.familyFor("🤝")!!
        assertEquals(26, family.size)
        assertEquals("🤝", family.first())
        assertTrue("🫱🏻\u200d🫲🏿" in family)
        assertTrue("🫱🏿\u200d🫲🏻" in family)
        assertEquals(family.size, family.toSet().size)
    }

    @Test
    fun `经典牵手表情也有完整肤色组合`() {
        for (base in listOf("👭", "👫", "👬")) {
            val family = EmojiSkinToneData.familyFor(base)!!
            assertEquals("$base 应该有 25 个肤色版本", 26, family.size)
            assertEquals(base, family.first())
            assertEquals(family.size, family.toSet().size)
        }
    }

    @Test
    fun `从肤色版本反查同一族`() {
        val baseFamily = EmojiSkinToneData.familyFor("👋")
        assertEquals(baseFamily, EmojiSkinToneData.familyFor("👋🏽"))
        assertEquals(baseFamily, EmojiSkinToneData.familyFor("👋🏿"))
        assertTrue(EmojiSkinToneData.hasVariants("👋🏽"))
        assertEquals(EmojiSkinToneData.familyFor("🤝"), EmojiSkinToneData.familyFor("🫱🏼\u200d🫲🏾"))
    }

    @Test
    fun `没有肤色版本的表情不返回族`() {
        assertNull(EmojiSkinToneData.familyFor("🫂"))
        assertFalse(EmojiSkinToneData.hasVariants("🙂"))
        assertNull(EmojiSkinToneData.familyFor("not-an-emoji"))
    }

    @Test
    fun `搜索挥手返回的基础表情可打开肤色族`() {
        val categories = listOf(EmojiCategory(name = "表情", icon = "", emojis = listOf("👋", "🤝")))
        val dictionary = mapOf("👋" to setOf("挥手"), "🤝" to setOf("握手"))
        val found = EmojiSearch.search("挥手", categories, dictionary)
        assertEquals(listOf("👋"), found)
        assertEquals(6, EmojiSkinToneData.familyFor(found.first())!!.size)
    }
}
