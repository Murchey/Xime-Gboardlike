package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateBarIconsConfigTest {

    @Test
    fun `candidate_bar_icons 字段级合并与图标映射合并`() {
        val default = CandidateBarIconsConfig(
            logo = "themes/a/logo.png",
            logoBackground = false,
            toolbarIcons = mapOf("emoji" to "themes/a/emoji.png", "clipboard" to "themes/a/clip.png"),
        )
        val custom = CandidateBarIconsConfig(
            logo = "themes/b/logo.png",
            toolbarIconTint = true,
            toolbarIcons = mapOf("emoji" to "themes/b/emoji.png", "schema" to "themes/b/schema.png"),
        )
        val merged = KeysConfigHelper.mergeCandidateBarIconsForTest(default, custom)!!
        assertEquals("themes/b/logo.png", merged.logo)
        assertEquals(false, merged.logoBackground)
        assertEquals(true, merged.toolbarIconTint)
        assertEquals(
            mapOf(
                "emoji" to "themes/b/emoji.png",
                "clipboard" to "themes/a/clip.png",
                "schema" to "themes/b/schema.png",
            ),
            merged.toolbarIcons,
        )
        assertTrue(merged.toolbarIconFor("emoji", isDark = false) == "themes/b/emoji.png")
    }

    @Test
    fun `亮暗 logo 与工具栏图标回退规则`() {
        val config = CandidateBarIconsConfig(
            logo = "themes/light.png",
            logoDark = "themes/dark.png",
            toolbarIcons = mapOf("emoji" to "themes/emoji_light.png"),
            toolbarIconsDark = mapOf("emoji" to "themes/emoji_dark.png", "schema" to "themes/schema_dark.png"),
        )
        assertEquals("themes/light.png", config.logoFor(false))
        assertEquals("themes/dark.png", config.logoFor(true))
        assertEquals("themes/emoji_light.png", config.toolbarIconFor("emoji", false))
        assertEquals("themes/emoji_dark.png", config.toolbarIconFor("emoji", true))
        assertEquals("themes/schema_dark.png", config.toolbarIconFor("schema", true))
        assertNull(CandidateBarIconsConfig(logo = null, logoDark = "themes/dark.png").logoFor(false))
        assertEquals("themes/clip.png", CandidateBarIconsConfig(toolbarIcons = mapOf("clip" to "themes/clip.png")).toolbarIconFor("clip", false))
        assertNull(CandidateBarIconsConfig(toolbarIcons = mapOf("emoji" to " ")).toolbarIconFor("emoji", false))
        assertEquals("themes/light.png", CandidateBarIconsConfig(logo = "themes/light.png", logoDark = " ").logoFor(true))
    }

    @Test
    fun `icon 字段按键解析并与手势合并`() {
        val default = """
            keyboard:
              qwerty:
                keys:
                  shift: { tap: "shift_single", swipe_up: { value: "x" } }
        """.trimIndent()
        val custom = """
            keyboard:
              qwerty:
                keys:
                  shift: { icon: "themes/key_icons/shift.svg" }
        """.trimIndent()
        val shift = KeysConfigHelper.parseKeyboardGestureTexts(default, custom)!!.first["shift"]!!
        assertEquals("themes/key_icons/shift.svg", shift.icon)
        assertEquals("shift_single", shift.tap?.value)
        assertEquals("x", shift.swipeUp?.value)
    }
}
