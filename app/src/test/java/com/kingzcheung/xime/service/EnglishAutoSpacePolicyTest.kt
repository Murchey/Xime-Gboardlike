package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishAutoSpacePolicyTest {
    private val space = " "

    @Test
    fun `独立英文方案前导空格不重复`() {
        assertEquals("world", EnglishAutoSpacePolicy.withoutDuplicateLeadingSpace(" world", " "))
        assertEquals(" world", EnglishAutoSpacePolicy.withoutDuplicateLeadingSpace(" world", "o"))
        assertEquals(" world", EnglishAutoSpacePolicy.withoutDuplicateLeadingSpace(" world", null))
        assertEquals("  world", EnglishAutoSpacePolicy.withoutDuplicateLeadingSpace("  world", " "))
    }

    private fun selection(text: String, after: String? = "") =
        EnglishAutoSpacePolicy.selectionSuffix(text, after)

    private fun punctuation(mark: String, before: String?, after: String? = "") =
        EnglishAutoSpacePolicy.punctuationSuffix(mark, before, after)

    @Test
    fun `英文单词和短语选词后补空格`() {
        val valid = listOf(
            "hello", "Hello", "I", "don't", "O'Reilly", "well-known", "mother-in-law",
            "hello world", "New York", "don't stop", "state-of-the-art solution",
        )
        for (text in valid) assertEquals("选词: $text", space, selection(text))
    }

    @Test
    fun `中文全角字母和混合内容不补空格`() {
        val invalid = listOf(
            "你好", "中文短语", "café", "naïve", "São Paulo", "你好world", "hello你好", "Ｈｅｌｌｏ",
        )
        for (text in invalid) assertEquals("选词: $text", "", selection(text))
    }

    @Test
    fun `数字标点邮箱网址和符号不补空格`() {
        val invalid = listOf(
            "123", "hello2", "v1.2.3", "3.14", "hello_world", "hello!", "hello.", "hello?",
            "foo/bar", "alice@example.com", "https://example.com", "example.com",
        )
        for (text in invalid) assertEquals("选词: $text", "", selection(text))
    }

    @Test
    fun `引号包裹或游离的撇号连字符不补空格`() {
        val invalid = listOf(
            "\"hello\"", "'hello'", "“hello”", "'hello", "hello'", "hello,world",
            "rock 'n' roll", "don''t", "hello--world", "-hello", "hello-", "don’t",
        )
        for (text in invalid) assertEquals("选词: $text", "", selection(text))
    }

    @Test
    fun `已有空格或多个空格以及非普通空格不补空格`() {
        val invalid = listOf(
            "hello ", "hello  ", " hello", " hello world", "hello world ",
            "hello  world", "hello\tworld", "hello\nworld", "hello\t", "hello\n",
        )
        for (text in invalid) assertEquals("选词: [$text]", "", selection(text))
    }

    @Test
    fun `选词时光标后已有内容空格或未知时不补空格`() {
        val afterValues = listOf("world", " world", " ", "\n", ".", "你好", null)
        for (after in afterValues) {
            assertEquals("after=$after", "", selection("hello", after))
            assertEquals("after=$after", "", selection("hello world", after))
        }
    }

    @Test
    fun `空候选不补空格`() {
        assertEquals("", selection(""))
        assertEquals("", selection("", null))
    }

    @Test
    fun `白名单标点在英文单词短语后补空格`() {
        val marks = listOf(".", ",", "!", "?", ";", ":")
        val validBefore = listOf(
            "hello", "Hello", "I", "don't", "O'Reilly", "well-known",
            "Hello world", "Hello, world", "line one\nNote", " don't",
        )
        for (mark in marks) {
            for (before in validBefore) {
                assertEquals("标点 $mark before=$before", space, punctuation(mark, before))
            }
        }
    }

    @Test
    fun `非白名单标点包括全角中文标点引号及空标点不补空格`() {
        val invalid = listOf(
            "", " ", "\"", "'", "-", "_", "@", "/", "\\", "。", "，", "！", "？", "；", "：", "…", "—",
            "...", ",,", "!!", "a", "1", "\n", "（", "）",
        )
        for (mark in invalid) assertEquals("标点: $mark", "", punctuation(mark, "hello"))
    }

    @Test
    fun `中文非英文字母结尾或空上下文不补空格`() {
        val invalidBefore = listOf<String?>(
            "", null, "你好", "hello你好", "café", "3", "3.14",
            "hello ", "hello\t", "hello,", "hello.", "\"hello\"", "'hello'",
        )
        for (before in invalidBefore) {
            val label = before ?: "null"
            assertEquals("before=$label", "", punctuation(".", before))
        }
    }

    @Test
    fun `标点时光标后已有内容空格或未知时不补空格`() {
        val afterValues = listOf("world", " world", " ", "\n", ".", "你好", null)
        for (after in afterValues) {
            assertEquals("after=$after", "", punctuation(".", "hello", after))
            assertEquals("after=$after", "", punctuation("!", "well-known", after))
        }
    }

    @Test
    fun `引号或括号内的词不按普通英文词补标点空格`() {
        val guarded = listOf("\"hello", "'hello", "（hello", "(hello", "“hello", "hello\"")
        for (before in guarded) assertEquals("before=$before", "", punctuation(".", before))
        assertEquals("", punctuation(".", "\"hello\""))
    }

    @Test
    fun `邮箱上下文保守拒绝`() {
        val guarded = listOf("alice@example", "alice@example.com", "mail alice@example.com", "user.name@example", "a@b")
        for (before in guarded) {
            for (mark in listOf(".", ",", "!", "?", ";", ":")) {
                assertEquals("before=$before mark=$mark", "", punctuation(mark, before))
            }
        }
    }

    @Test
    fun `网址路径和点分词语上下文保守拒绝`() {
        val guarded = listOf(
            "https://example", "https://example.com", "HTTP://LOCALHOST", "www.example.com",
            "example.com", "docs.example", "foo.bar", "example/path", "/usr/local",
            "C:\\Users\\me", "C:\\Program Files\\Xime", "example\\path", "host:8080",
            "example?q=1", "example?q=a", "example#anchor",
        )
        for (before in guarded) assertEquals("before=$before", "", punctuation(".", before))
    }

    @Test
    fun `协议头后不提前补空格而普通冒号仍补`() {
        for (before in listOf("http", "https", "HTTP", "ftp", "mailto", "file", "ssh")) {
            assertEquals("scheme=$before", "", punctuation(":", before))
        }
        for (before in listOf("www", "WWW", "Www")) {
            assertEquals("www=$before", "", punctuation(".", before))
        }
        assertEquals(space, punctuation(":", "Note"))
        assertEquals(space, punctuation(".", "World"))
    }

    @Test
    fun `小数版本号和含数字的混合词不补空格`() {
        for (before in listOf("3", "3.14", "v1.2", "1.2beta", "version2beta", "abc123def")) {
            assertEquals("before=$before", "", punctuation(".", before))
        }
    }
}
