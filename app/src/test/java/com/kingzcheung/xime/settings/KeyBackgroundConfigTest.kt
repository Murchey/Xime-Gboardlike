package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyBackgroundConfigTest {

    @Test
    fun `解析键帽背景图与暗色变体`() {
        val cfg = KeysConfigHelper.parseKeyboardKeyYamlText(
            "keyboard:\n  key:\n    background_image: themes/pixel/key.9.png\n    background_image_dark: themes/pixel/key_dark.9.png"
        )!!
        assertEquals("themes/pixel/key.9.png", cfg.backgroundImage)
        assertEquals("themes/pixel/key_dark.9.png", cfg.backgroundImageDark)
    }

    @Test
    fun `解析功能键专用键帽背景图与字段级合并`() {
        val builtIn = KeyboardKeyPartial(
            backgroundImageSpecial = "themes/a_fn.9.png",
            backgroundImageSpecialDark = "themes/a_fn_dark.9.png",
        )
        val custom = KeyboardKeyPartial(backgroundImageSpecial = "themes/b_fn.9.png")
        val merged = KeysConfigHelper.mergeKeyConfigs(custom, builtIn)
        assertEquals("themes/b_fn.9.png", merged.backgroundImageSpecial)
        assertEquals("themes/a_fn_dark.9.png", merged.backgroundImageSpecialDark)
    }

    @Test
    fun `colors 解析候选栏底色及暗色变体并逐字段回退`() {
        val builtIn = KeysConfigHelper.parseKeyboardColorsYamlText(
            "keyboard:\n  colors:\n" +
                "    candidate_bar_bg_color: \"0xE3E4E8\"\n" +
                "    candidate_bar_bg_color_dark: \"0x202020\"\n"
        )
        assertEquals(0xE3E4E8L, builtIn?.candidateBarBgColor)
        assertEquals(0x202020L, builtIn?.candidateBarBgColorDark)

        val custom = KeysConfigHelper.parseKeyboardColorsYamlText(
            "keyboard:\n  colors:\n    candidate_bar_bg_color: \"0xDB9A9A\"\n"
        )
        val merged = KeysConfigHelper.mergeColorsConfigs(custom, builtIn)
        assertEquals(0xDB9A9AL, merged.candidateBarBgColor)
        assertEquals(0x202020L, merged.candidateBarBgColorDark)
        assertNull(KeysConfigHelper.mergeColorsConfigs(null, null).candidateBarBgColor)
    }

    @Test
    fun `解析自定义布局声明的 color_schemes id`() {
        val ids = KeysConfigHelper.parseCustomColorSchemeIds(
            "color_schemes:\n  newyear:\n    name: 元旦\n  festival_alt:\n    name: 备选\n"
        )
        assertEquals(setOf("newyear", "festival_alt"), ids)
        assertNull(KeysConfigHelper.parseCustomColorSchemeIds("keyboard:\n  key:\n    corner_radius: 8\n"))
    }

    @Test
    fun `style 合并继承默认配色声明`() {
        val builtIn = StyleConfig(darkMode = 2)
        val custom = StyleConfig(inheritDefaultColorSchemes = true)
        val merged = KeysConfigHelper.mergeStyleForTest(builtIn, custom)!!
        assertEquals(true, merged.inheritDefaultColorSchemes)
        assertEquals(2, merged.darkMode)
        val plain = KeysConfigHelper.mergeStyleForTest(StyleConfig(darkMode = 2), StyleConfig(darkMode = 0))!!
        assertNull(plain.inheritDefaultColorSchemes)
        assertEquals(0, plain.darkMode)
    }
}
