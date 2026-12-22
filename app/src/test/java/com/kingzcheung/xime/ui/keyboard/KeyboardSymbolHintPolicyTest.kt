package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardSymbolHintPolicyTest {
    @Test
    fun `符号不显示开启时仅保留数字角标`() {
        assertFalse(shouldHideCornerHint("q", "1", false, false, true, true))
        assertFalse(shouldHideCornerHint("p", "0", false, false, false, true))
        assertTrue(shouldHideCornerHint("a", "@", false, false, true, true))
        assertTrue(shouldHideCornerHint("m", "`", false, false, true, true))
        assertTrue(shouldHideCornerHint("comma", "。", false, false, true, true))
        assertTrue(shouldHideCornerHint("delete", "清空", false, false, true, true))
        assertTrue(shouldHideCornerHint("q", "1", true, false, true, true))
    }

    @Test
    fun `符号不显示关闭时保持原有字母上方符号逻辑`() {
        assertFalse(shouldHideCornerHint("a", "@", false, false, true, false))
        assertTrue(shouldHideCornerHint("a", "@", false, false, false, false))
        assertTrue(shouldHideCornerHint("ab", "*", false, false, false, false))
        assertFalse(shouldHideCornerHint("comma", "。", false, false, false, false))
        assertFalse(shouldHideCornerHint("q", "1", false, false, true, false))
    }

    @Test
    fun `隐藏主标签和双拼韵母保持既有优先级`() {
        assertTrue(shouldHideCornerHint("a", "@", true, false, true, false))
        assertTrue(shouldHideCornerHint("a", "@", true, true, true, true))
        assertFalse(shouldHideCornerHint("a", "@", false, true, false, true))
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
