package com.kingzcheung.xime.rerank

import com.kingzcheung.xime.util.FileLogger
import java.io.File

/**
 * 实验候选重排开启时，给 script_translator 方案写小预算 n-best 参数：
 * - translator/max_sentences = 4
 * - translator/sentence_cutoff_threshold = 0.5（放宽 Poet 的相对权重截断，避免只留一句）
 * 两个键独立尊重用户手写值；关闭时仅删本工具带标记的行。
 */
object CandidateRerankSchemaPatch {
    private const val TAG = "CandidateRerankSchemaPatch"
    private const val MARKER = "# xime-candidate-rerank"
    private val ENTRIES = listOf(
        "translator/max_sentences" to CandidateRerankConfig.MAX_SENTENCES.toString(),
        "translator/sentence_cutoff_threshold" to CandidateRerankConfig.SENTENCE_CUTOFF_THRESHOLD.toString(),
    )
    private val MARKED_LINE = Regex("""xime-candidate-rerank""")

    private fun entryLine(key: String, value: String) = "  '$key': $value  $MARKER"

    private fun keyLineRegex(key: String) =
        Regex("""^["']?${Regex.escape(key)}["']?\s*:""")

    private fun isKeyLine(line: String, key: String): Boolean {
        val trimmed = line.trimStart()
        return !trimmed.startsWith("#") && keyLineRegex(key).containsMatchIn(trimmed)
    }

    /**
     * 纯文本补丁：
     * - 开启：逐个键检查，已有用户值不动；缺失的键在第一个 patch 块下追加标记行；
     * - 关闭：只删除本工具的标记行，用户自己写的键/值永远保留。
     * @return null 表示不需要改动。
     */
    internal fun apply(existing: String?, enabled: Boolean): String? {
        val text = (existing ?: "").replace("\r\n", "\n")
        val lines = text.split('\n').toMutableList()
        if (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.lastIndex)
        if (!enabled) {
            val before = lines.size
            lines.removeAll { MARKED_LINE.containsMatchIn(it) }
            if (lines.size == before) return null
            mergePatchSections(lines)
            return normalize(lines, hadTrailingNewline = true)
        }
        val missing = ENTRIES.filter { (key, _) ->
            lines.none { isKeyLine(it, key) }
        }
        if (missing.isEmpty()) return null
        val patchIdx = lines.indexOfFirst(::isPatchHeader)
        if (patchIdx < 0) {
            if (text.isBlank()) {
                return buildString {
                    append("patch:\n")
                    for ((key, value) in missing) append(entryLine(key, value)).append('\n')
                }
            }
            val prefix = if (text.endsWith("\n")) text else text + "\n"
            return buildString {
                append(prefix).append("patch:\n")
                for ((key, value) in missing) append(entryLine(key, value)).append('\n')
            }
        }
        var insertAt = patchIdx + 1
        for ((key, value) in missing) {
            lines.add(insertAt++, entryLine(key, value))
        }
        mergePatchSections(lines)
        return normalize(lines, hadTrailingNewline = text.endsWith("\n"))
    }

    private fun normalize(lines: List<String>, hadTrailingNewline: Boolean): String =
        lines.joinToString("\n") + if (hadTrailingNewline || lines.isNotEmpty()) "\n" else ""

    private fun isPatchHeader(line: String): Boolean =
        line.removePrefix("\uFEFF").trim() == "patch:" &&
            line.isNotEmpty() && line[0] != ' ' && line[0] != '\t'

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

    /**
     * 对启用方案应用/撤销实验补丁；只碰含 script_translator 的 schema，T9 由调用方排除。
     * 部署 hash 包含 custom.yaml，改动会在随后 ensureDeployment 中触发增量编译。
     */
    fun ensureAll(
        userDataDir: String,
        enabled: Boolean,
        eligible: (schemaId: String) -> Boolean = { true },
    ): Int {
        val dir = File(userDataDir)
        val schemas = dir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") } ?: return 0
        var changed = 0
        for (schema in schemas) {
            val schemaId = schema.name.removeSuffix(".schema.yaml")
            if (!eligible(schemaId)) continue
            val source = runCatching { schema.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            if (!source.contains("script_translator")) continue
            val custom = File(dir, "$schemaId.custom.yaml")
            val existing = if (custom.isFile) runCatching { custom.readText(Charsets.UTF_8) }.getOrNull() else null
            val updated = apply(existing, enabled) ?: continue
            runCatching {
                custom.writeText(updated, Charsets.UTF_8)
                changed++
            }.onFailure { FileLogger.w(TAG, "write ${custom.name} failed: ${it.message}") }
        }
        if (changed > 0) FileLogger.i(TAG, "candidate rerank schema patch enabled=$enabled changed=$changed")
        return changed
    }
}
