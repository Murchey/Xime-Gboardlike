package com.kingzcheung.xime.ui.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

/** 双拼「显示原始输出」的两两分组。 */
class DoublePinyinRawOutputTest {

    @Test
    fun `每两个字母一组`() {
        assertEquals("vj kd", DoublePinyinRawOutput.group("vjkd"))
        assertEquals("ab ag aq iw ei da ng xi ao", DoublePinyinRawOutput.group("abagaqiweidangxiao"))
    }

    @Test
    fun `短串原样返回`() {
        assertEquals("", DoublePinyinRawOutput.group(""))
        assertEquals("a", DoublePinyinRawOutput.group("a"))
        assertEquals("ab", DoublePinyinRawOutput.group("ab"))
    }

    @Test
    fun `奇数长度最后一组单字符`() {
        assertEquals("ab c", DoublePinyinRawOutput.group("abc"))
    }
}