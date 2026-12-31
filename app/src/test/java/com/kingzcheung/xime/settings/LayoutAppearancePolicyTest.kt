package com.kingzcheung.xime.settings

import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LayoutAppearancePolicyTest {
    @Test
    fun `气泡配置按字段继承默认值并处理无效设置`() {
        val config = KeysConfigHelper.parseBubbleTexts(
            "keyboard: { bubble: { shape: auto, gap: 4, text_size: 20 } }",
            "keyboard: { bubble: { shape: rounded, width: 68, text_size: 900, background: 0x123456, bold: false } }",
        )
        assertEquals(PressBubbleShape.ROUNDED, config.shape)
        assertEquals(68f, config.width)
        assertEquals(20f, config.textSize)
        assertEquals(4f, config.gap)
        assertEquals(0xFF123456L, config.background)
        assertEquals(false, config.bold)
    }

    @Test
    fun `气泡文本是外观覆盖并保留原有键位动作`() {
        val base = "keyboard: { qwerty: { keys: { q: { tap: q, swipe_up: '1' } } } }"
        val custom = "keyboard: { qwerty: { keys: { q: { press_bubble_text: 示例 } } } }"
        val key = KeysConfigHelper.parseKeyboardGestureTexts(base, custom)!!.first.getValue("q")
        assertEquals("示例", key.pressBubbleLabel("Q"))
        assertEquals("q", key.tap!!.value)
        assertEquals("1", key.withSymbolSwipeDirection(SymbolSwipeDirection.DOWN).swipeDown!!.value)
        assertNull(key.copy(pressBubbleText = "").pressBubbleLabel("Q"))
    }

    @Test
    fun `内置符号可以换向或禁用且与字根和自定义动作共存`() {
        val symbol = KeyAction(action = GestureAction.COMMIT, value = "1")
        val radical = KeyAction(action = GestureAction.NONE, label = "金", display = DisplayMode.BUBBLE)
        val key = KeyBinding(swipeUp = symbol, swipeDown = radical)
        val down = key.withSymbolSwipeDirection(SymbolSwipeDirection.DOWN)
        assertSame(radical, down.swipeUp)
        assertSame(symbol, down.swipeDown)
        val disabled = key.withSymbolSwipeDirection(SymbolSwipeDirection.DISABLED)
        assertSame(radical, disabled.swipeDown)
        assertNotNull(swipeHandlerFor(disabled.swipeUp, { error("unexpected commit") }, null))
        val custom = mergeKeyBinding(key, KeyBinding(swipeDown = KeyAction(action = GestureAction.PASTE)))
        assertSame(custom, custom.withSymbolSwipeDirection(SymbolSwipeDirection.DISABLED))
        assertEquals(GestureAction.PASTE, custom.swipeDown!!.action)
    }
}
