package com.kingzcheung.xime.service

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 候选点选统计源码契约：UI 回调不计数、router 唯一 TypingStats.onCandidatePicked 入口，
 * 且点选/展开页/插件候选都在选取成功后记录，敏感输入框与表情搜索态在入口处短路。
 */
class CandidatePickRecordingContractTest {
    private val routerPath = "src/main/java/com/kingzcheung/xime/service/ImeKeyRouter.kt"
    private val callbacksPath = "src/main/java/com/kingzcheung/xime/service/ImeKeyboardCallbacks.kt"

    @Test
    fun `候选点选统计不在UI回调中`() {
        val callbacks = source(callbacksPath)
        assertFalse("ImeKeyboardCallbacks 不得直接记录候选点选", callbacks.contains("onCandidatePicked"))
        val selectBody = lambdaBodyAfter(callbacks, "onCandidateSelect = {")
        assertTrue("软键盘点选回调应转发到 router", selectBody.contains("service.keyRouter.selectCandidate("))
        assertFalse("软键盘点选回调不得读取候选注释计数", selectBody.contains("candidateComments"))
        assertFalse("软键盘点选回调不得直接统计", selectBody.contains("TypingStats"))
        val globalBody = lambdaBodyAfter(callbacks, "onGlobalCandidateSelect = {")
        assertTrue("展开页点选回调应转发到 router", globalBody.contains("service.keyRouter.selectCandidateGlobal("))
        assertFalse("展开页点选回调不得直接统计", globalBody.contains("TypingStats"))
    }

    @Test
    fun `router只有一个TypingStats点选入口且位于recordCandidatePick`() {
        val router = source(routerPath)
        val sites = occurrences(router, "TypingStats.onCandidatePicked")
        assertEquals("ImeKeyRouter 只允许一个 TypingStats.onCandidatePicked 调用点", 1, sites.size)
        val body = functionBody(router, "recordCandidatePick")
        assertTrue("唯一入口必须位于 recordCandidatePick 函数体内", sites.single() in body.start until body.endExclusive)
    }

    @Test
    fun `selectCandidateAsync仅在selectRimeOk成功后记录`() {
        val router = source(routerPath)
        val body = functionBody(router, "selectCandidateAsync").text
        val guardIndex = body.indexOf("if (!selectRimeOk)")
        assertTrue("应保留 selectRimeOk 失败分支", guardIndex >= 0)
        val guard = ifBlockAfter(body, guardIndex)
        assertTrue("selectRimeOk 失败分支必须 return", guard.text.contains("return"))
        assertFalse("selectRimeOk 失败分支不得记录", guard.text.contains("recordCandidatePick"))
        val records = occurrences(body, "recordCandidatePick(")
        assertTrue("selectCandidateAsync 应记录候选点选", records.isNotEmpty())
        assertTrue("recordCandidatePick 必须晚于 selectRimeOk 成功判定", records.all { it > guard.endExclusive })
        val engineSelect = body.indexOf("service.rimeEngine.selectCandidate(")
        assertTrue("应保留 rimeEngine.selectCandidate 调用", engineSelect >= 0)
        assertTrue("recordCandidatePick 必须晚于引擎 selectCandidate", records.all { it > engineSelect })
    }

    @Test
    fun `展开页在全局索引选取成功后才记录`() {
        val router = source(routerPath)
        val body = functionBody(router, "selectCandidateGlobal").text
        val okGuardIndex = body.indexOf("if (!ok)")
        assertTrue("应保留全局选取失败分支", okGuardIndex >= 0)
        val guard = ifBlockAfter(body, okGuardIndex)
        assertTrue("全局选取失败分支必须 return@postRimeJob", guard.text.contains("return@postRimeJob"))
        assertFalse("全局选取失败分支不得记录", guard.text.contains("recordCandidatePick"))
        val records = occurrences(body, "recordCandidatePick(")
        assertTrue("展开页路径应记录候选点选", records.isNotEmpty())
        assertTrue("recordCandidatePick 必须晚于全局选取 ok 判定", records.all { it > guard.endExclusive })
        val engineSelect = body.indexOf("selectCandidateByGlobalIndex(")
        assertTrue("应保留全局候选选取调用", engineSelect >= 0)
        assertTrue("recordCandidatePick 必须晚于全局候选选取", records.all { it > engineSelect })
        val pluginIfIndex = body.indexOf("if (action != null && action.isPluginCandidate)")
        assertTrue("应保留插件候选分支", pluginIfIndex >= 0)
        val pluginBranch = ifBlockAfter(body, pluginIfIndex)
        assertTrue("插件候选分支应委托 commitPluginCandidate", pluginBranch.text.contains("commitPluginCandidate("))
        assertFalse("插件候选分支不得绕过非空校验直接记录", pluginBranch.text.contains("recordCandidatePick("))
    }

    @Test
    fun `插件候选在文本非空后才记录`() {
        val router = source(routerPath)
        val body = functionBody(router, "commitPluginCandidate").text
        val emptyCheck = body.indexOf("text.isEmpty()")
        assertTrue("应保留空文本失败分支", emptyCheck >= 0)
        val ifIndex = body.lastIndexOf("if (", emptyCheck)
        assertTrue("空文本分支应使用 if 判定", ifIndex >= 0)
        val guard = ifBlockAfter(body, ifIndex)
        assertTrue("空文本分支必须 return", guard.text.contains("return"))
        assertFalse("空文本分支不得记录", guard.text.contains("recordCandidatePick"))
        val records = occurrences(body, "recordCandidatePick(")
        assertTrue("插件候选成功后应记录", records.isNotEmpty())
        assertTrue("recordCandidatePick 必须晚于空文本校验", records.all { it > guard.endExclusive })
    }

    @Test
    fun `隐私输入与表情搜索门控早于记录`() {
        val router = source(routerPath)
        val body = functionBody(router, "recordCandidatePick").text
        val statsIndex = body.indexOf("TypingStats.onCandidatePicked(")
        assertTrue("recordCandidatePick 应调用 TypingStats.onCandidatePicked", statsIndex >= 0)
        val ifIndex = body.indexOf("if (")
        assertTrue("recordCandidatePick 应先做门控", ifIndex >= 0)
        val openParen = body.indexOf('(', ifIndex)
        val closeParen = matchParen(body, openParen)
        val condition = body.substring(openParen + 1, closeParen)
        assertTrue("门控必须检查敏感输入框", condition.contains("pluginEvents.isCurrentEditorSensitive"))
        assertTrue("门控必须检查表情搜索态", condition.contains("searchMode"))
        val guard = ifBlockAfter(body, ifIndex)
        assertTrue("门控命中必须 return", guard.text.contains("return"))
        assertTrue("TypingStats 记录必须晚于隐私/搜索门控", statsIndex > guard.endExclusive)
        assertEquals("searchMode 门控只出现一次", 1, occurrences(condition, "searchMode").size)
    }

    private data class Span(val start: Int, val endExclusive: Int, val text: String)

    private fun source(relativePath: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val direct = File(dir, relativePath)
            if (direct.isFile) return direct.readText().replace("\r\n", "\n")
            val underApp = File(dir, "app/$relativePath")
            if (underApp.isFile) return underApp.readText().replace("\r\n", "\n")
            dir = dir.parentFile
        }
        error("source not found: $relativePath")
    }

    private fun occurrences(text: String, needle: String): List<Int> {
        val out = mutableListOf<Int>()
        var i = text.indexOf(needle)
        while (i >= 0) {
            out.add(i)
            i = text.indexOf(needle, i + needle.length)
        }
        return out
    }

    private fun functionBody(source: String, name: String): Span {
        val marker = "fun $name("
        val funIndex = source.indexOf(marker)
        require(funIndex >= 0) { "未找到函数: $name" }
        val openParen = funIndex + marker.length - 1
        val closeParen = matchParen(source, openParen)
        val openBrace = source.indexOf('{', closeParen + 1)
        require(openBrace >= 0) { "未找到函数体: $name" }
        val closeBrace = matchBrace(source, openBrace)
        return Span(openBrace + 1, closeBrace, source.substring(openBrace + 1, closeBrace))
    }

    private fun lambdaBodyAfter(source: String, marker: String): String {
        val markerIndex = source.indexOf(marker)
        require(markerIndex >= 0) { "未找到回调: $marker" }
        val openBrace = markerIndex + marker.length - 1
        require(source[openBrace] == '{') { "回调标记未以 { 结尾: $marker" }
        val closeBrace = matchBrace(source, openBrace)
        return source.substring(openBrace + 1, closeBrace)
    }

    private fun ifBlockAfter(source: String, ifIndex: Int): Span {
        val openParen = source.indexOf('(', ifIndex)
        require(openParen >= 0) { "未找到 if 条件: $ifIndex" }
        val closeParen = matchParen(source, openParen)
        var i = closeParen + 1
        while (i < source.length && source[i].isWhitespace()) i++
        require(i < source.length) { "未找到 if 语句体: $ifIndex" }
        if (source[i] == '{') {
            val close = matchBrace(source, i)
            return Span(i + 1, close, source.substring(i + 1, close))
        }
        val lineEnd = source.indexOf('\n', i).let { if (it < 0) source.length else it }
        return Span(i, lineEnd, source.substring(i, lineEnd))
    }

    private fun matchParen(source: String, open: Int): Int {
        require(source[open] == '(') { "不是左括号: $open" }
        var depth = 0
        var i = open
        while (i < source.length) {
            val skipTo = skipNonCode(source, i)
            if (skipTo != null) {
                i = skipTo
                continue
            }
            when (source[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        error("括号不配对: $open")
    }

    private fun matchBrace(source: String, open: Int): Int {
        require(source[open] == '{') { "不是左花括号: $open" }
        var depth = 0
        var i = open
        while (i < source.length) {
            val skipTo = skipNonCode(source, i)
            if (skipTo != null) {
                i = skipTo
                continue
            }
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        error("花括号不配对: $open")
    }

    /** 跳过注释、字符串和字符字面量；返回非代码起点，null 表示当前是代码字符。 */
    private fun skipNonCode(source: String, i: Int): Int? {
        if (source.startsWith("//", i)) {
            val nl = source.indexOf('\n', i + 2)
            return if (nl < 0) source.length else nl + 1
        }
        if (source.startsWith("/*", i)) {
            val end = source.indexOf("*/", i + 2)
            return if (end < 0) source.length else end + 2
        }
        val code = source[i].code
        if (code == 34) {
            if (i + 2 < source.length && source[i + 1].code == 34 && source[i + 2].code == 34) {
                return skipRawString(source, i)
            }
            return skipQuoted(source, i, 34)
        }
        if (code == 39) return skipQuoted(source, i, 39)
        return null
    }

    private fun skipRawString(source: String, start: Int): Int {
        var i = start + 3
        while (i + 2 < source.length) {
            if (source[i].code == 34 && source[i + 1].code == 34 && source[i + 2].code == 34) return i + 3
            i++
        }
        return source.length
    }

    private fun skipQuoted(source: String, start: Int, quoteCode: Int): Int {
        var i = start + 1
        while (i < source.length) {
            if (source[i].code == 92) {
                i += 2
                continue
            }
            if (source[i].code == quoteCode) return i + 1
            i++
        }
        return source.length
    }
}
