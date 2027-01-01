package com.kingzcheung.xime.ui.keyboard

import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardSymbolHintPolicyTest {
    @Test
    fun `全部显示模式下所有角标正常显示`() {
        assertFalse(
            shouldHideCornerHint(
                cornerHint = "1",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_ALL,
            )
        )
        assertFalse(
            shouldHideCornerHint(
                cornerHint = "@",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_ALL,
            )
        )
        assertFalse(
            shouldHideCornerHint(
                cornerHint = "。",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_ALL,
            )
        )
    }

    @Test
    fun `仅显示顶排数字模式保留数字角标并隐藏其他符号`() {
        assertFalse(
            shouldHideCornerHint(
                cornerHint = "1",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NUMBERS,
            )
        )
        assertFalse(
            shouldHideCornerHint(
                cornerHint = "0",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NUMBERS,
            )
        )
        assertTrue(
            shouldHideCornerHint(
                cornerHint = "@",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NUMBERS,
            )
        )
        assertTrue(
            shouldHideCornerHint(
                cornerHint = "。",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NUMBERS,
            )
        )
        assertTrue(
            shouldHideCornerHint(
                cornerHint = "清空",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NUMBERS,
            )
        )
    }

    @Test
    fun `不显示模式隐藏包括数字在内的全部角标`() {
        assertTrue(
            shouldHideCornerHint(
                cornerHint = "1",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NONE,
            )
        )
        assertTrue(
            shouldHideCornerHint(
                cornerHint = "@",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NONE,
            )
        )
        assertTrue(
            shouldHideCornerHint(
                cornerHint = "。",
                hideMainLabel = false,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NONE,
            )
        )
    }

    @Test
    fun `隐藏主标签和双拼韵母保持既有优先级`() {
        assertTrue(
            shouldHideCornerHint(
                cornerHint = "@",
                hideMainLabel = true,
                hasDoublePinyinFinal = false,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_ALL,
            )
        )
        assertTrue(
            shouldHideCornerHint(
                cornerHint = "@",
                hideMainLabel = true,
                hasDoublePinyinFinal = true,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NONE,
            )
        )
        assertFalse(
            shouldHideCornerHint(
                cornerHint = "@",
                hideMainLabel = false,
                hasDoublePinyinFinal = true,
                symbolHintMode = SettingsPreferences.SYMBOL_HINT_MODE_NONE,
            )
        )
    }

    @Test
    fun `数字角标只识别单个 ASCII 数字`() {
        assertTrue(isTopNumberCornerHint("0"))
        assertTrue(isTopNumberCornerHint("9"))
        assertFalse(isTopNumberCornerHint("10"))
        assertFalse(isTopNumberCornerHint("@"))
        assertFalse(isTopNumberCornerHint("١"))
        assertFalse(isTopNumberCornerHint(null))
    }
}
