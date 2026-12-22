package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Test

class CompositionCommitTest {

    @Test
    fun `优先提交 Rime 生成的混合文本`() {
        assertEquals(
            "数据科学与zpzpzpzpzp",
            preferredCompositionCommitText(
                engineCommittedText = "数据科学与zpzpzpzpzp",
                rawInput = "uujukextyuzpzpzpzpzp",
                isT9 = false,
            ),
        )
    }

    @Test
    fun `引擎未返回文本时回退原始编码`() {
        assertEquals(
            "uujukextyuzpzpzpzpzp",
            preferredCompositionCommitText(
                engineCommittedText = "",
                rawInput = "uujukextyuzpzpzpzpzp",
                isT9 = false,
            ),
        )
    }

    @Test
    fun `T9 保持原始输入提交`() {
        assertEquals(
            "54482",
            preferredCompositionCommitText(
                engineCommittedText = "数据科学与",
                rawInput = "54482",
                isT9 = true,
            ),
        )
    }

    @Test
    fun `回车只提交原始英文编码而不提交混合序列`() {
        assertEquals(
            "uujukextyuzpzpzpzpzp",
            preferredRawCommitText(
                engineInput = "uujukextyuzpzpzpzpzp",
                fallbackInput = "数据科学与zpzpzpzpzp",
            ),
        )
    }

    @Test
    fun `引擎原始输入为空时回车回退到候选态输入`() {
        assertEquals(
            "hello",
            preferredRawCommitText(engineInput = "", fallbackInput = "hello"),
        )
    }
}
