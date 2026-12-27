package com.kingzcheung.xime.settings

import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KeyStyleCompatTest {

    @Test
    fun `按键级背景文字色与圆角解析并保留原手势`() {
        val default = """
            keyboard:
              qwerty:
                keys:
                  q: { tap: "q", swipe_up: { value: "1" }, width: 1.2 }
        """.trimIndent()
        val custom = """
            keyboard:
              qwerty:
                keys:
                  q:
                    corner_radius: 12
                    background: 0xFFFF8A80
                    background_dark: 0xFFB71C1C
                    text_color: 0xFF202124
                    text_color_dark: 0xFFFFFFFF
        """.trimIndent()
        val q = KeysConfigHelper.parseKeyboardGestureTexts(default, custom)!!.first["q"]!!
        assertEquals(12, q.cornerRadius)
        assertEquals(KeyColor.Hex(0xFFFF8A80), q.background)
        assertEquals(KeyColor.Hex(0xFFB71C1C), q.backgroundDark)
        assertEquals(KeyColor.Hex(0xFF202124), q.textColor)
        assertEquals(KeyColor.Hex(0xFFFFFFFF), q.textColorDark)
        // 外观-only 覆盖保留原手势
        assertEquals(GestureAction.SEND_RIME, q.tap!!.action)
        assertEquals("1", q.swipeUp!!.value)
        assertEquals(1.2f, q.width!!, 0.001f)
    }

    @Test
    fun `主题色记号与 theme 前缀解析`() {
        val section = KeysConfigHelper.parseKeyboardYamlSection(
            """
            keyboard:
              qwerty:
                keys:
                  enter: { background: accent, text_color: "theme.special" }
                  space: { background: theme.key, text_color: keyboard }
                  bad: { background: purple }
            """.trimIndent(),
            "qwerty",
        )!!
        assertEquals(KeyColor.Token("accent"), section["enter"]!!.background)
        assertEquals(KeyColor.Token("special"), section["enter"]!!.textColor)
        assertEquals(KeyColor.Token("key"), section["space"]!!.background)
        assertEquals(KeyColor.Token("keyboard"), section["space"]!!.textColor)
        assertNull(section["bad"]!!.background)
    }

    @Test
    fun `空格键按键级配色解析`() {
        val section = KeysConfigHelper.parseKeyboardYamlSection(
            """
            keyboard:
              qwerty:
                keys:
                  space: { corner_radius: 18, background: 0xFFD32F2F, text_color: 0xFFFFFFFF }
            """.trimIndent(),
            "qwerty",
        )!!
        val space = section["space"]!!
        assertEquals(18, space.cornerRadius)
        assertEquals(KeyColor.Hex(0xFFD32F2F), space.background)
        assertEquals(KeyColor.Hex(0xFFFFFFFF), space.textColor)
    }

    @Test
    fun `手写段按键样式解析`() {
        val section = KeysConfigHelper.parseKeyboardYamlSection(
            """
            keyboard:
              handwriting:
                keys:
                  "，": { background: 0xFFFF8A80, text_color: 0xFF202124 }
                  "space": { background: 0xFF4DD0E1, corner_radius: 14 }
            """.trimIndent(),
            "handwriting",
        )!!
        assertEquals(KeyColor.Hex(0xFFFF8A80), section["，"]!!.background)
        assertEquals(KeyColor.Hex(0xFF4DD0E1), section["space"]!!.background)
        assertEquals(14, section["space"]!!.cornerRadius)
        assertNotNull(section["，" ]!!.textColor)
    }

    @Test
    fun `玻璃参数解析背景与键帽字段`() {
        val partial = KeysConfigHelper.parseKeyboardGlassYamlText(
            """
            keyboard:
              background:
                alpha: 58
                alpha_dark: 70
                blur_radius: 80
                corner_radius: 20
              key:
                alpha: 62
                rim: 1.0
            """.trimIndent()
        )!!
        assertEquals(58, partial.background?.alpha)
        assertEquals(70, partial.background?.alphaDark)
        assertEquals(80, partial.background?.blurRadius)
        assertEquals(20, partial.background?.cornerRadius)
        assertEquals(62, partial.key?.alpha)
        assertEquals(1.0f, partial.key?.rim!!, 0.001f)
        assertNull(KeysConfigHelper.parseKeyboardGlassYamlText("keyboard:\n  key:\n    corner_radius: 8"))
    }

    @Test
    fun `配色方案纯黑主色不被当作未配置 且选中底色字段可合并`() {
        val base = ColorSchemeEntry(
            name = "base",
            primaryColor = 0x123456,
            candidateSelectedBgColor = 0x22000000,
            candidateSelectedBgColorDark = 0x33000000,
        )
        val custom = ColorSchemeEntry(name = "t", primaryColor = 0L)
        val merged = KeysConfigHelper.mergeColorSchemesForTest(mapOf("t" to base), mapOf("t" to custom))!!["t"]!!
        assertEquals(0L, merged.primaryColor)
        assertEquals(0x22000000L, merged.candidateSelectedBgColor)
        assertEquals(0x33000000L, merged.candidateSelectedBgColorDark)
        val merged2 = KeysConfigHelper.mergeColorSchemesForTest(
            mapOf("t" to base),
            mapOf("t" to ColorSchemeEntry(candidateSelectedBgColor = 0x44FF0000)),
        )!!["t"]!!
        assertEquals(0x123456L, merged2.primaryColor)
        assertEquals(0x44FF0000L, merged2.candidateSelectedBgColor)
        assertEquals(0x33000000L, merged2.candidateSelectedBgColorDark)
    }
}
