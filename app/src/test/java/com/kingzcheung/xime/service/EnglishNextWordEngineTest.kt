package com.kingzcheung.xime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class EnglishNextWordEngineTest {
    private fun seedPackFile(): File = sequenceOf(
        File("src/main/assets/${EnglishNextWordEngine.ASSET_NAME}"),
        File("app/src/main/assets/${EnglishNextWordEngine.ASSET_NAME}"),
    ).firstOrNull { it.isFile } ?: error("找不到英文下一词种子词包")

    private val seed: EnglishNextWordEngine by lazy {
        EnglishNextWordEngine.fromLines(seedPackFile().readLines(Charsets.UTF_8))
    }

    private fun engine(vararg lines: String): EnglishNextWordEngine =
        EnglishNextWordEngine.fromLines(lines.toList())

    @Test
    fun `种子词包是显式声明的人工小词表且格式合法`() {
        val file = seedPackFile()
        val text = file.readText(Charsets.UTF_8)
        assertTrue("词包应保持轻量", file.length() < 32 * 1024)
        assertTrue("词包应显式声明人工种子", text.contains("人工种子词包"))
        assertTrue("词包应声明不是训练语料", text.contains("不是训练语料"))
        assertTrue("词包应声明不采集用户输入", text.contains("不采集") && text.contains("用户输入"))

        val dataLines = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val word = "[a-z]+(?:'[a-z]+)*"
        val contextRegex = Regex("$word(?: $word)?")
        val candidateRegex = Regex(word)
        for (line in dataLines) {
            assertTrue("数据行只应包含 ASCII 可见字符和 TAB: $line", line.all { it == '\t' || it in ' '..'~' })
            assertEquals("每行恰好一个 TAB: $line", 1, line.count { it == '\t' })
            val context = line.substringBefore('\t')
            val candidates = line.substringAfter('\t').split(' ')
            assertTrue("上下文必须是 1-2 个英文词: $line", contextRegex.matches(context))
            assertTrue("候选不能为空: $line", candidates.isNotEmpty())
            assertTrue("候选必须是英文词或词内撇号: $line", candidates.all { candidateRegex.matches(it) })
            assertEquals("候选不应重复: $line", candidates.size, candidates.toSet().size)
        }
        val contexts = dataLines.map { it.substringBefore('\t') }.toSet()
        assertTrue("至少 80 个不同上下文，实际 ${contexts.size}", contexts.size >= 80)
    }

    @Test
    fun `常用短语能自然衔接出下一词`() {
        val cases = linkedMapOf(
            "thank" to "you",
            "thank you" to "for",
            "see" to "you",
            "see you" to "soon",
            "how are" to "you",
            "have a" to "nice",
            "have a nice" to "day",
            "a good" to "day",
            "I am" to "sorry",
            "I am sorry" to "for",
            "I would" to "like",
            "I would like" to "to",
            "would like" to "to",
            "good morning" to "everyone",
            "nice to meet" to "you",
            "thank you so" to "much",
            "looking forward to" to "seeing",
            "what are you" to "doing",
            "let me" to "know",
            "don't worry" to "about",
            "I'm sorry" to "for",
        )
        for ((context, expected) in cases) {
            assertEquals("上下文: $context", expected, seed.predict(context, 4).firstOrNull())
        }
    }

    @Test
    fun `大小写按 Locale ROOT 归一且不受默认语言影响`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            assertEquals(listOf("am", "would", "have"), seed.predict("I", 3))
            assertEquals(seed.predict("thank you", 5), seed.predict("THANK YOU", 5))
            assertEquals(seed.predict("thank you", 5), seed.predict("ThAnK yOu", 5))
            assertEquals("to", seed.predict("I WOULD LIKE", 1).first())
            assertEquals("know", seed.predict("I DON'T", 1).first())
        } finally {
            Locale.setDefault(original)
        }
        val parsed = engine("I Am\tSorry Not", "THANK\tYou for")
        assertEquals(listOf("sorry", "not"), parsed.predict("i am", 5))
        assertEquals(listOf("you", "for"), parsed.predict("thank", 5))
    }

    @Test
    fun `词内撇号作为同一个词处理`() {
        assertEquals(listOf("sorry", "not"), seed.predict("I'm", 2))
        assertEquals("for", seed.predict("I'm sorry", 1).first())
        assertEquals("know", seed.predict("I don't", 1).first())
        assertEquals("like", seed.predict("I'd", 1).first())
        assertEquals("got", seed.predict("I've", 1).first())
        assertEquals("a", seed.predict("it's", 1).first())
        assertEquals("know", seed.predict("DON'T", 1).first())
        assertEquals("going", seed.predict("we're", 1).first())
        // 输入法常见的弯撇号只在词内按撇号处理。
        assertEquals(seed.predict("I don't", 5), seed.predict("I don\u2019t", 5))
        assertEquals(seed.predict("I'm", 5), seed.predict("I\u2019m", 5))
        assertEquals(listOf("worry"), engine("don't\tworry").let { it.predict("DON'T", 5) })
        assertEquals(listOf("worry"), engine("don't\tworry").predict("don\u2019t", 5))
        for (malformed in listOf("'", "don''t", "don't'", "'don't", "I'm'")) {
            assertTrue("残缺撇号应返回空: $malformed", seed.predict(malformed, 5).isEmpty())
        }
    }

    @Test
    fun `标点或非英文结尾时保守返回空`() {
        val invalid = listOf(
            "thank you.", "thank you!", "thank you?", "thank you,", "thank you;", "thank you:",
            "thank you...", "thank you。", "thank you. ", "Thank you, ", "thank you\n!",
            "thank you)", "(thank", "thank you\"", "don't!", "I'm,",
            "", "   ", "\t\n\r ", "...", "123", "thank2", "謝謝", "café", "thank_you", "e-mail",
        )
        for (context in invalid) {
            assertTrue("应返回空: [$context]", seed.predict(context, 5).isEmpty())
        }
    }

    @Test
    fun `标点作为分句边界只取其后完整的英文词`() {
        assertEquals(listOf("you"), seed.predict("Hello, thank", 5))
        assertEquals(listOf("for", "so"), seed.predict("I said hello. Thank you", 2))
        assertEquals(listOf("for", "so"), seed.predict("Really?  THANK\nYOU", 2))
        assertEquals(listOf("you"), seed.predict("hello. thank", 1))
        assertEquals(listOf("you"), seed.predict("謝謝 thank", 1))
        // 紧贴当前词的标点/非英文视作未完成 token，不猜测下一词。
        assertTrue(seed.predict("Hello,thank", 5).isEmpty())
        assertTrue(seed.predict("café", 5).isEmpty())
    }

    @Test
    fun `优先匹配末尾两词无词条时回退到最后一词`() {
        assertEquals(listOf("for", "so"), seed.predict("thank you", 2))
        assertEquals(listOf("soon", "later"), seed.predict("see you", 2))
        assertEquals(listOf("you"), seed.predict("really thank", 2))
        assertEquals(listOf("to", "a"), seed.predict("I would like", 2))
        // 单看最后一个词 you 的词条是 are/can/...，两词词条 thank you 必须优先。
        assertFalse(seed.predict("thank you", 2).contains("are"))
    }

    @Test
    fun `不返回当前词的前缀补全`() {
        for (partial in listOf("thank y", "see yo", "I would lik", "good mor", "hel", "I am sor")) {
            assertTrue("不能补全当前词: $partial -> ${seed.predict(partial, 16)}", seed.predict(partial, 16).isEmpty())
        }
        // 即使当前词恰好也是词表里的完整上下文，候选也必须与当前词不同前缀的下一词。
        for (context in listOf("I a", "see yo", "thank", "so", "a", "no")) {
            val current = context.substringAfterLast(' ')
            val candidates = seed.predict(context, 16)
            assertTrue("不应包含当前词前缀补全: $context -> $candidates", candidates.none { it.startsWith(current) })
            assertTrue("不应返回当前词自身: $context", current !in candidates)
        }
        assertEquals(listOf("you", "yellow"), engine("see\tseem you yellow").predict("see", 5))
        assertEquals(listOf("piano"), engine("play\tplayful play piano").predict("play", 5))
    }

    @Test
    fun `limit 安全处理零负数超出候选数及极大值`() {
        assertTrue(seed.predict("thank you", 0).isEmpty())
        assertTrue(seed.predict("thank you", -1).isEmpty())
        assertTrue(seed.predict("thank you", Int.MIN_VALUE).isEmpty())
        assertEquals(listOf("for"), seed.predict("thank you", 1))
        assertEquals(listOf("for", "so"), seed.predict("thank you", 2))
        assertEquals(listOf("for", "so", "very", "again"), seed.predict("thank you"))
        assertEquals(8, seed.predict("thank you", 100).size)
        assertEquals(8, seed.predict("thank you", Int.MAX_VALUE).size)
        assertEquals(listOf("you"), seed.predict("thank", 999))
        assertEquals(16, seed.predict("I", Int.MAX_VALUE).size)
        for (context in listOf("thank you", "I", "going to", "do you", "it's", "would you")) {
            val all = seed.predict(context, Int.MAX_VALUE)
            assertEquals("候选应无重复: $context", all.size, all.toSet().size)
            assertEquals("候选应为小写英文词: $context", all, all.map { it.lowercase(Locale.ROOT) })
            assertTrue(all.all { Regex("[a-z]+(?:'[a-z]+)*").matches(it) })
        }
    }

    @Test
    fun `损坏行空行注释重复项和合法的同名合并都安全处理`() {
        val parsed = engine(
            "# 注释",
            "",
            "   ",
            "malformed line without tab",
            "\tno-context",
            "thank\t",
            "thank\t???",
            "thank\tyou",
            "THANK\tYou for YOU invalid_word don't # 行尾注释",
            "thank you\textra\tfor",
            "thank you for\tignored",
            "bad-key\tword",
            "it's\tvalid",
            "it\u2019s\tignored-curly-key",
            "two\tgood words",
        )
        assertEquals(listOf("you", "for", "don't"), parsed.predict("thank", 20))
        assertEquals(listOf("extra", "for"), parsed.predict("thank you", 20))
        assertEquals(listOf("good", "words"), parsed.predict("two", 20))
        assertTrue(parsed.predict("thank you for", 20).isEmpty())
        assertTrue(parsed.predict("bad-key", 20).isEmpty())
        assertTrue(parsed.predict("no-context", 20).isEmpty())
        assertEquals(listOf("valid"), parsed.predict("it's", 20))
        assertEquals(listOf("valid"), parsed.predict("it\u2019s", 20))
        // 只有一个合法候选的未知上下文不应产生空词条阻断两词回退。
        val fallback = engine("good\tmorning", "good night\teveryone", "good night\t???")
        assertEquals(listOf("morning"), fallback.predict("good", 5))
        val empty = engine("# only comments", "", "broken")
        assertTrue(empty.predict("thank", 5).isEmpty())
        assertTrue(EnglishNextWordEngine.fromLines(emptyList()).predict("thank", 5).isEmpty())
    }

    @Test
    fun `单行候选去重并限制上限且保留优先级`() {
        val unique = ('a'..'z').map { "w$it" }
        assertTrue(unique.all { Regex("[a-z]+").matches(it) })
        val line = "test\t" + unique.joinToString(" ") + " wa wb"
        val parsed = engine(line)
        val result = parsed.predict("test", 100)
        assertEquals(unique.take(16), result)
        assertEquals(4, parsed.predict("test", 4).size)
        assertEquals(16, parsed.predict("test", Int.MAX_VALUE).size)
    }

    @Test
    fun `fromLines 与 fromText 容忍 CRLF 与内嵌换行`() {
        val lines = listOf("thank\tyou\r", "\r", "see you\tsoon later\r", "good morning\teveryone")
        val fromLines = EnglishNextWordEngine.fromLines(lines)
        assertEquals(listOf("you"), fromLines.predict("thank", 4))
        assertEquals(listOf("soon", "later"), fromLines.predict("see you", 4))
        assertEquals(listOf("everyone"), fromLines.predict("good morning", 4))
        val fromText = EnglishNextWordEngine.fromText("thank\tyou\nsee you\tsoon later\r\n\rgood morning\teveryone")
        assertEquals(fromLines.predict("thank", 4), fromText.predict("thank", 4))
        assertEquals(fromLines.predict("see you", 4), fromText.predict("see you", 4))
        assertEquals(fromLines.predict("good morning", 4), fromText.predict("good morning", 4))
        val withBom = EnglishNextWordEngine.fromText("\uFEFFthank\tyou\n")
        assertEquals(listOf("you"), withBom.predict("thank", 4))
    }

    @Test
    fun `预测是纯函数且返回结果不泄漏内部状态`() {
        val first = seed.predict("thank you", 4)
        val second = seed.predict("thank you", 4)
        assertEquals(first, second)
        @Suppress("UNCHECKED_CAST")
        val exposed = first as MutableList<String>
        exposed.clear()
        assertEquals(listOf("for", "so", "very", "again"), seed.predict("thank you", 4))
        // 同一输入在其它预测之间反复调用结果稳定。
        seed.predict("I would like", 3)
        seed.predict("", 10)
        assertEquals(second, seed.predict("thank you", 4))
    }
}
