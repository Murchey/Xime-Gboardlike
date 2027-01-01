package com.kingzcheung.xime.service

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T9 学习安全契约：full commit 直写用户库必须服从隐私/密码框门控；
 * partial 撤销只清捕获，不得写入删除墓碑；显式删词路径不在本契约范围。
 */
class T9LearningSafetyTest {
    @Test
    fun `仅非隐私且非密码框允许 T9 写入用户库`() {
        assertTrue(canMemorizeT9Selection(privacyInputEnabled = false, secretEditor = false))
        assertFalse(canMemorizeT9Selection(privacyInputEnabled = true, secretEditor = false))
        assertFalse(canMemorizeT9Selection(privacyInputEnabled = false, secretEditor = true))
        assertFalse(canMemorizeT9Selection(privacyInputEnabled = true, secretEditor = true))
    }

    @Test
    fun `WriteDictEntry 先检查学习总开关再写用户库`() {
        val body = cppMethodBody(t9ProcessorSource(), "bool T9Processor::WriteDictEntry(")
        val gate = Regex(
            """if\s*\(\s*!\s*IsUserDictLearningEnabled\(\s*\)\s*\)\s*return\s+false\s*;""",
        ).find(body)
        assertNotNull("WriteDictEntry 缺少 IsUserDictLearningEnabled 门控", gate)
        val update = body.indexOf("user_dict_->UpdateEntry")
        assertTrue("门控必须早于用户库写入", update > gate!!.range.first)
    }

    @Test
    fun `MemorizeEntry 的隐私门控早于 userdb 与数字词典回退且清空捕获`() {
        val body = cppMethodBody(t9ProcessorSource(), "bool T9Processor::MemorizeEntry(")
        val gate = Regex(
            """if\s*\(\s*!\s*IsUserDictLearningEnabled\(\s*\)\s*\)\s*return\s+false\s*;""",
        ).find(body)
        assertNotNull("MemorizeEntry 缺少 IsUserDictLearningEnabled 门控", gate)
        val gateStart = gate!!.range.first
        assertTrue("先取走批量捕获再门控", body.indexOf("captures.swap(pending_fullcommit_captures_)") in 0 until gateStart)
        assertTrue("同步清空 undo 捕获再门控", body.indexOf("undo_model_.ClearCommitCaptures()") in 0 until gateStart)
        assertTrue("门控必须早于 userdb 写入", body.indexOf("WriteDictEntry(text, entry.code, 1)") > gateStart)
        assertTrue("门控必须早于数字词典回退", body.indexOf("T9DigitUserDict::Instance().Memorize") > gateStart)
    }

    @Test
    fun `多段捕获逐段各学一次且不写拼接长句`() {
        val source = t9ProcessorSource()
        val selectBody = cppMethodBody(source, "bool T9Processor::SelectCandidate(")
        assertTrue(
            "每次右选必须追加而非覆盖捕获",
            selectBody.contains("pending_fullcommit_captures_.emplace_back(captured_text"),
        )
        val body = cppMethodBody(source, "bool T9Processor::MemorizeEntry(")
        val capturedStart = body.indexOf("if (used_captured)")
        val fallbackStart = body.indexOf("} else {", capturedStart)
        assertTrue("必须有完整捕获分支和旧解析 fallback 分支", capturedStart >= 0 && fallbackStart > capturedStart)
        val capturedBranch = body.substring(capturedStart, fallbackStart)
        assertTrue("完整捕获按段循环写库", capturedBranch.contains("for (const auto& item : learning_plan)"))
        assertTrue(
            "每段只写自己的 text 与真实 Code",
            capturedBranch.contains("WriteDictEntry(item.first, item.second, 1)"),
        )
        assertFalse("完整捕获分支不得写拼接长句", capturedBranch.contains("WriteDictEntry(text"))
        val fallbackBranch = body.substring(fallbackStart)
        assertTrue("捕获不完整时才走旧解析", fallbackBranch.contains("BuildEntryForPinyin(text, pinyin, &entry)"))
        val planBody = cppMethodBody(source, "bool BuildT9CapturedLearningPlan(")
        assertTrue(
            "逐段要求文本全部为中文且汉字数等于真实音节码数",
            planBody.contains("!CountT9HanCharacters(capture.first, &han_count)") &&
                planBody.contains("han_count != capture.second.size()"),
        )
        assertTrue("整批捕获拼接必须等于 full commit 文本", planBody.contains("joined_text != text"))
        assertTrue("整批捕获音节数必须等于上屏拼音音节数", planBody.contains("captured_syllables != syllables.size()"))
        assertTrue("先校验后提交学习计划", planBody.indexOf("plan->swap(built)") > planBody.indexOf("joined_text != text"))
    }

    @Test
    fun `ForgetEntry 只清捕获且不调用任何用户库写入`() {
        val body = cppMethodBody(t9ProcessorSource(), "bool T9Processor::ForgetEntry(")
        assertTrue("撤销仅移除匹配的 partial 捕获", body.contains("matches_partial(pending_fullcommit_captures_.back())"))
        assertTrue("partial 撤销必须同步消费 undo 捕获", body.contains("PopLastCommitCapture()"))
        assertTrue("显式 full 撤销只清未学习捕获批次", body.contains("pending_fullcommit_captures_.clear()"))
        assertTrue(
            "显式 full 撤销需识别整批捕获后跳过写库",
            body.contains("BuildT9CapturedLearningPlan(text, pinyin, pending_fullcommit_captures_,"),
        )
        listOf(
            "WriteDictEntry",
            "UpdateDictEntry",
            "user_dict_",
            "UpdateEntry",
            "-1",
            "T9DigitUserDict",
        ).forEach { forbidden ->
            assertFalse("ForgetEntry 不得写用户库或墓碑: $forbidden", body.contains(forbidden))
        }
    }

    @Test
    fun `ImeKeyRouter 唯一 t9Memorize 调用同时检查隐私输入和密码框`() {
        val source = source("src/main/java/com/kingzcheung/xime/service/ImeKeyRouter.kt")
        val calls = Regex("""\.t9Memorize\(""").findAll(source).toList()
        assertEquals("预期只有 full commit 一个写入点", 1, calls.size)
        val callIndex = calls.single().range.first
        val guardStart = source.lastIndexOf("if (", callIndex)
        assertTrue("t9Memorize 之前必须存在门控条件", guardStart >= 0)
        val guard = source.substring(guardStart, callIndex)
        assertTrue("路由门控必须调用可单测的布尔函数", guard.contains("canMemorizeT9Selection("))
        assertTrue("路由门控必须检查隐私输入", guard.contains("SettingsPreferences.isPrivacyInputEnabled(service)"))
        assertTrue("路由门控必须检查密码框", guard.contains("service.isSecretEditor()"))
    }

    @Test
    fun `full commit 的 UI 复位必须晚于学习`() {
        val source = source("src/main/java/com/kingzcheung/xime/service/ImeKeyRouter.kt")
        val learn = source.indexOf("service.rimeEngine.t9Memorize(fullCommitText, fullCommitPinyin)")
        val reset = source.indexOf("t9ResetSignal = service.uiState.value.t9ResetSignal + 1", learn)
        assertTrue("T9 上屏时暂缓复位", source.contains("t9ResetSignal = service.uiState.value.t9ResetSignal + if (isT9) 0 else 1"))
        assertTrue("学习完成后触发复位", learn >= 0 && reset > learn)
    }

    private fun t9ProcessorSource(): String = source("src/main/jni/librime-t9/src/t9_processor.cc")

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

    /** 提取 C++ 方法体，忽略注释和字符串中的花括号。 */
    private fun cppMethodBody(source: String, signature: String): String {
        val start = source.indexOf(signature)
        require(start >= 0) { "method not found: $signature" }
        var i = source.indexOf('{', start + signature.length)
        require(i >= 0) { "method body not found: $signature" }
        val bodyStart = i + 1
        var depth = 0
        while (i < source.length) {
            when {
                source.startsWith("//", i) -> {
                    i = source.indexOf('\n', i + 2).let { if (it < 0) source.length else it }
                    continue
                }
                source.startsWith("/*", i) -> {
                    i = source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 }
                    continue
                }
                source[i] == '"' || source[i] == '\'' -> {
                    val quote = source[i]
                    i++
                    while (i < source.length) {
                        if (source[i] == '\\') {
                            i += 2
                            continue
                        }
                        if (source[i] == quote) {
                            i++
                            break
                        }
                        i++
                    }
                    continue
                }
                source[i] == '{' -> depth++
                source[i] == '}' -> {
                    depth--
                    if (depth == 0) return source.substring(bodyStart, i)
                }
            }
            i++
        }
        error("unbalanced method body: $signature")
    }
}
