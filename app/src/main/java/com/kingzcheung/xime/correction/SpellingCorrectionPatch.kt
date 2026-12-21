package com.kingzcheung.xime.correction

import com.kingzcheung.xime.util.FileLogger
import java.io.File

/**
 * 在 `rime_ice.custom.yaml` 中启用 Rime 原生拼写纠错（`translator/enable_correction`）。
 *
 * 只写 rime_ice 的用户补丁，不改 rime_ice.schema.yaml：t9 通过 __include 继承该方案，
 * 14/17/18 键方案也从其文本派生，直接改源方案会把这些方案一起带上。
 */
object SpellingCorrectionPatch {
    const val SCHEMA_ID = "rime_ice"
    private const val TAG = "SpellingCorrectionPatch"
    internal const val KEY = "translator/enable_correction"
    private const val ENTRY = "  \"$KEY\": true"

    /** 写入用户补丁；返回 true 表示文件发生变化（需要重新部署）。 */
    fun ensure(userDataDir: String): Boolean {
        val file = File(userDataDir, "$SCHEMA_ID.custom.yaml")
        val existing = if (file.isFile) file.readText(Charsets.UTF_8) else null
        val updated = apply(existing) ?: return false
        file.writeText(updated, Charsets.UTF_8)
        FileLogger.i(TAG, "enabled $KEY in ${file.name}")
        return true
    }

    /**
     * 纯文本变换：没有该键时在 patch 下追加 true；已存在（包括用户显式写 false）时不覆盖。
     * 返回 null 表示无需修改。
     */
    internal fun apply(existing: String?): String? {
        val text = (existing ?: "").replace("\r\n", "\n")
        val lines = text.lines().toMutableList()
        mergePatchSections(lines)
        if (lines.any(::isOurKeyLine)) return null

        val patchIdx = lines.indexOfFirst(::isPatchHeader)
        if (patchIdx < 0) {
            val prefix = when {
                text.isBlank() -> ""
                text.endsWith("\n") -> text
                else -> text + "\n"
            }
            return prefix + "patch:\n" + ENTRY + "\n"
        }
        lines.add(patchIdx + 1, ENTRY)
        return lines.joinToString("\n")
    }

    private val KEY_LINE = Regex("""^(?:["']?translator/enable_correction["']?|enable_correction)\s*:""")

    private fun isOurKeyLine(line: String): Boolean {
        val trimmed = line.trim()
        return !trimmed.startsWith("#") && KEY_LINE.containsMatchIn(trimmed)
    }

    private fun isPatchHeader(line: String): Boolean =
        line.removePrefix("\uFEFF").trim() == "patch:" &&
            line.isNotEmpty() && line[0] != ' ' && line[0] != '\t'

    /** 合并重复的 patch 块，避免 YAML 同名键只保留最后一块而丢掉已有补丁。 */
    private fun mergePatchSections(lines: MutableList<String>) {
        val headers = lines.indices.filter { isPatchHeader(lines[it]) }
        if (headers.size <= 1) return
        val first = headers.first()
        val bodies = mutableListOf<String>()
        val remove = mutableSetOf<Int>()
        for ((n, header) in headers.withIndex()) {
            var end = header + 1
            while (end < lines.size) {
                val line = lines[end]
                if (line.isNotBlank() && line[0] != ' ' && line[0] != '\t') break
                end++
            }
            for (i in header + 1 until end) bodies.add(lines[i])
            val from = if (n == 0) header + 1 else header
            for (i in from until end) remove.add(i)
        }
        val result = mutableListOf<String>()
        for (i in lines.indices) {
            if (i in remove) continue
            result.add(lines[i])
            if (i == first) result.addAll(bodies)
        }
        lines.clear()
        lines.addAll(result)
    }
}
