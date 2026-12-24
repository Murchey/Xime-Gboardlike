package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishCompletionCaseTest {
    @Test fun `completion follows typed prefix case`() {
        assertEquals("Hello", EnglishCompletionCase.matchPrefixCase("H", "hello"))
        assertEquals("HELLO", EnglishCompletionCase.matchPrefixCase("HE", "hello"))
        assertEquals("hello", EnglishCompletionCase.matchPrefixCase("hel", "hello"))
        assertEquals("hello world", EnglishCompletionCase.matchPrefixCase("H", "hello world"))
        assertEquals("123", EnglishCompletionCase.matchPrefixCase("H", "123"))
    }

    @Test fun `ASCII conversion is locale independent`() {
        val old = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"))
            assertEquals("Iceland", EnglishCompletionCase.matchPrefixCase("I", "iceland"))
            assertEquals("hello", EnglishCompletionCase.matchPrefixCase("h", "HELLO"))
        } finally {
            java.util.Locale.setDefault(old)
        }
    }
}
