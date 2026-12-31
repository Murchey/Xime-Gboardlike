package com.kingzcheung.xime.service

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyCodeMapperTest {

    @Test
    fun `18键实体键盘的组内第二字母映射为组码`() {
        val expected = "ew, tr, oi, ds, gf, kj, cx, nb".split(", ")
        for ((letter, code) in expected.map { it[0] to it[1] }) {
            assertEquals(code.toString(), hardwareGridKey(letter.toString(), "rime_ice_18jian", false, false))
        }
    }

    @Test
    fun `实体字母按生效方案的键数和排列映射`() {
        assertEquals("q", hardwareGridKey("w", "rime_ice_14jian", false, false))
        assertEquals("y", hardwareGridKey("u", "double_pinyin_flypy_17jian", false, false))
        assertEquals("o", hardwareGridKey("p", "rime_ice_18jian_abcde", false, false))
        assertEquals("p", hardwareGridKey("p", "rime_ice_18jian", false, false))
    }

    @Test
    fun `英文与普通方案和非编码键保持原样`() {
        assertEquals("e", hardwareGridKey("e", "rime_ice_18jian", true, false))
        assertEquals("E", hardwareGridKey("E", "rime_ice_18jian", false, true))
        assertEquals("e", hardwareGridKey("e", "rime_ice", false, false))
        assertEquals(";", hardwareGridKey(";", "double_pinyin_mspy_18jian", false, false))
        assertEquals("space", hardwareGridKey("space", "rime_ice_18jian", false, false))
    }

    @Test
    fun `shift符号英文模式转换`() {
        assertEquals("?", shiftedSymbol("/", chineseMode = false))
        assertEquals(":", shiftedSymbol(";", chineseMode = false))
        assertEquals("!", shiftedSymbol("1", chineseMode = false))
        assertEquals("(", shiftedSymbol("9", chineseMode = false))
        assertEquals("_", shiftedSymbol("-", chineseMode = false))
        assertEquals("~", shiftedSymbol("`", chineseMode = false))
    }

    @Test
    fun `shift符号中文模式转全角`() {
        assertEquals("？", shiftedSymbol("/", chineseMode = true))
        assertEquals("：", shiftedSymbol(";", chineseMode = true))
        assertEquals("！", shiftedSymbol("1", chineseMode = true))
        assertEquals("（", shiftedSymbol("9", chineseMode = true))
        assertEquals("——", shiftedSymbol("-", chineseMode = true))
    }

    @Test
    fun `中英文相同的符号保留半角`() {
        listOf("2" to "@", "3" to "#", "4" to "$", "5" to "%", "6" to "^", "7" to "&", "8" to "*", "=" to "+").forEach {
            assertEquals(it.second, shiftedSymbol(it.first, chineseMode = false))
            assertEquals(it.second, shiftedSymbol(it.first, chineseMode = true))
        }
    }

    @Test
    fun `主键盘回车及小键盘回车映射到统一路由`() {
        assertEquals("enter", keyCodeToKey(KeyEvent.KEYCODE_ENTER, false))
        assertEquals("enter", keyCodeToKey(KeyEvent.KEYCODE_NUMPAD_ENTER, false))
        assertEquals("enter", keyCodeToKey(KeyEvent.KEYCODE_ENTER, true))
        assertEquals("enter", keyCodeToKey(KeyEvent.KEYCODE_NUMPAD_ENTER, true))
        assertEquals("space", keyCodeToKey(KeyEvent.KEYCODE_SPACE, false))
    }

    @Test
    fun `字母键与无表项返回null走原逻辑`() {
        listOf("a", "z", "A", "space", "enter").forEach {
            assertNull(shiftedSymbol(it, chineseMode = false))
            assertNull(shiftedSymbol(it, chineseMode = true))
        }
    }
}
