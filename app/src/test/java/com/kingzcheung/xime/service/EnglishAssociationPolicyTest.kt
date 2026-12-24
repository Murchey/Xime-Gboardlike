package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishAssociationPolicyTest {
    @Test
    fun `英文 MNN 联想只保留英文词并去重限量`() {
        val result = EnglishAssociationPolicy.fromMnn(
            listOf(" hello ", "HELLO", "world!", "hello world", "中文", "foo-bar", "it's", "", "ok"),
            limit = 4,
        )
        assertEquals(listOf("hello", "hello world", "foo-bar", "it's"), result)
    }

    @Test
    fun `英文前缀补全要求大小写不敏感匹配前缀`() {
        val result = EnglishAssociationPolicy.fromMnn(
            listOf("Hello", "help", "world", "hell"),
            limit = 10,
            requiredPrefix = "he",
        )
        assertEquals(listOf("Hello", "help", "hell"), result)
    }

    @Test
    fun `英文 MNN 联想非法上限返回空`() {
        assertTrue(EnglishAssociationPolicy.fromMnn(listOf("hello"), limit = 0).isEmpty())
    }
}