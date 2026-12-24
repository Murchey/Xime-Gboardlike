package com.kingzcheung.xime.rime

import java.util.Base64

/**
 * 以文本方式维护方案 custom.yaml 中由本应用托管的 OpenCC 字形补丁。
 * 只操作带标记的行；被覆盖的用户原行用注释保存，关闭强制替换时原样恢复。
 */
internal object TraditionalVariantPatch {
    private const val MARK = "# xime-traditional-variant"
    private const val ORIGINAL_PREFIX = "# xime-traditional-variant-original "
    private val MANAGED_LINE = Regex("""^\s*["']?([^"'#:]+?)["']?\s*:\s*(\S+)\s+# xime-traditional-variant\s*$""")
    private val OPENCC_LINE = Regex("""^\s*opencc_config\s*:\s*\S+""")
    private val OPTION_LINE = Regex("""^\s*option_name\s*:\s*[^#\s]""")
    private val KEY_LINE = Regex("""^(\s*)["']?([^"'#:]+?)["']?\s*:""")

    private val OPTION_VALUE_LINE = Regex("""^\s*option_name\s*:\s*["']?([^"'#\s]+)""")
    private val SWITCH_NAME_LINE = Regex("""^\s*-\s*name\s*:\s*["']?([^"'#\s]+)""")
    private val STATES_INLINE_LINE = Regex("""^\s*states\s*:\s*\[([^\]]*)\]""")
    private val STATES_HEADER_LINE = Regex("""^\s*states\s*:""")

    /** 找出方案中控制简繁切换并引用 opencc_config 的 simplifier 段，排除 emoji 等独立转换。 */
    fun targetKeys(schemaYaml: String): List<String> {
        val traditionalOptions = traditionalOptionNames(schemaYaml)
        val result = mutableListOf<String>()
        var section: String? = null
        var optionName: String? = null
        var hasOpencc = false
        fun flush() {
            val name = section
            if (name != null && optionName in traditionalOptions && hasOpencc &&
                name !in setOf("schema", "engine", "switches", "speller", "translator", "patch")
            ) result += "$name/opencc_config"
        }
        for (raw in schemaYaml.removePrefix("\uFEFF").replace("\r\n", "\n").lines()) {
            if (raw.isNotEmpty() && raw[0] != ' ' && raw[0] != '\t') {
                flush()
                section = null
                optionName = null
                hasOpencc = false
                if (!raw.startsWith("#") && !raw.startsWith("-")) {
                    val m = KEY_LINE.find(raw)
                    if (m != null && m.groupValues[1].isEmpty()) section = m.groupValues[2].trim()
                }
                continue
            }
            if (section == null) continue
            val trimmed = raw.trim()
            if (trimmed.startsWith("#")) continue
            if (OPTION_LINE.containsMatchIn(raw)) {
                optionName = OPTION_VALUE_LINE.find(raw)?.groupValues?.get(1)
            }
            if (OPENCC_LINE.containsMatchIn(raw)) hasOpencc = true
        }
        flush()
        return result.distinct()
    }

    /** 解析 switches，只接受状态含简/繁（或简体/繁体）的开关名称。 */
    private fun traditionalOptionNames(schemaYaml: String): Set<String> {
        val result = mutableSetOf<String>()
        var inSwitches = false
        var current: String? = null
        var statesText = StringBuilder()
        var readingStates = false
        fun flush() {
            val name = current ?: return
            val states = statesText.toString()
            val hasSimplified = states.contains('简') || states.contains('簡')
            val hasTraditional = states.contains('繁') || states.contains('正')
            if (hasSimplified && hasTraditional) result += name
        }
        for (raw in schemaYaml.removePrefix("\uFEFF").replace("\r\n", "\n").lines()) {
            if (raw.isNotEmpty() && raw[0] != ' ' && raw[0] != '\t') {
                flush()
                current = null
                statesText = StringBuilder()
                readingStates = false
                inSwitches = raw.trim() == "switches:"
                continue
            }
            if (!inSwitches) continue
            val trimmed = raw.trim()
            if (trimmed.startsWith("#")) continue
            val switchName = SWITCH_NAME_LINE.find(raw)?.groupValues?.get(1)
            if (switchName != null) {
                flush()
                current = switchName
                statesText = StringBuilder()
                readingStates = false
                continue
            }
            val inline = STATES_INLINE_LINE.find(raw)
            if (inline != null) {
                statesText.append(' ').append(inline.groupValues[1])
                readingStates = false
                continue
            }
            if (STATES_HEADER_LINE.containsMatchIn(raw)) {
                readingStates = true
                continue
            }
            if (readingStates && trimmed.startsWith("-")) {
                statesText.append(' ').append(trimmed.removePrefix("-").trim().trim('"', '\''))
            } else if (readingStates && trimmed.isNotEmpty()) {
                readingStates = false
            }
        }
        flush()
        return result
    }

    /** 强制把指定键写为 config；已有用户行会被标记并暂存以便恢复。 */
    fun apply(existing: String?, keys: List<String>, config: String): String? {
        val restored = restore(existing)
        if (keys.isEmpty()) return restored
        // 其他运行配置可能继续追加在托管行之后；已正确的补丁必须原样保留，
        // 否则每次启动都会改写文件、改变部署哈希并触发无意义的重编译。
        if (existing != null && isAlreadyApplied(existing, keys, config)) return existing
        val base = restored.orEmpty().removePrefix("\uFEFF").replace("\r\n", "\n").trimEnd('\n')
        val lines = if (base.isBlank()) mutableListOf() else base.split('\n').toMutableList()
        mergePatchSections(lines)
        var patchIdx = lines.indexOfFirst(::isPatchHeader)
        if (patchIdx < 0) {
            if (lines.isNotEmpty() && lines.last().isNotBlank()) lines.add("")
            lines.add("patch:")
            patchIdx = lines.lastIndex
        }
        for (key in keys) {
            val keyPattern = Regex("""^\s*["']?${Regex.escape(key)}["']?\s*:""")
            val idx = lines.indexOfFirst { !it.trimStart().startsWith("#") && keyPattern.containsMatchIn(it) }
            val marker = "  '$key': $config  $MARK"
            if (idx >= 0) {
                val original = lines.removeAt(idx)
                val originalComment = ORIGINAL_PREFIX + Base64.getEncoder().encodeToString(original.toByteArray(Charsets.UTF_8))
                lines.add(idx, marker)
                lines.add(idx, originalComment)
            } else {
                val insertAt = patchBodyInsertionIndex(lines, patchIdx)
                lines.add(insertAt, marker)
            }
            patchIdx = lines.indexOfFirst(::isPatchHeader)
        }
        mergePatchSections(lines)
        return normalize(lines)
    }

    private fun isAlreadyApplied(existing: String, keys: List<String>, config: String): Boolean {
        if (keys.isEmpty()) return false
        val found = mutableMapOf<String, String>()
        for (line in existing.removePrefix("\uFEFF").lines()) {
            if (!isMarker(line)) continue
            val m = MANAGED_LINE.matchEntire(line.trimEnd()) ?: return false
            val key = m.groupValues[1]
            if (found.put(key, m.groupValues[2]) != null) return false
        }
        return found.size == keys.size && keys.all { found[it] == config }
    }

    /** 移除本工具写入的行，并恢复被覆盖的用户原行；null 表示文件已无内容可保留。 */
    fun restore(existing: String?): String? {
        if (existing == null) return null
        val raw = existing.removePrefix("\uFEFF").replace("\r\n", "\n")
        if (raw.isEmpty()) return null
        val lines = raw.split('\n').toMutableList()
        var changed = false
        var i = lines.lastIndex
        while (i >= 0) {
            if (isMarker(lines[i])) {
                changed = true
                if (i > 0 && lines[i - 1].startsWith(ORIGINAL_PREFIX)) {
                    val original = runCatching {
                        String(Base64.getDecoder().decode(lines[i - 1].removePrefix(ORIGINAL_PREFIX).trim()), Charsets.UTF_8)
                    }.getOrNull()
                    if (original != null) lines[i] = original else lines.removeAt(i)
                    lines.removeAt(i - 1)
                    i -= 2
                } else {
                    lines.removeAt(i)
                    i--
                }
            } else i--
        }
        if (!changed) return existing
        mergePatchSections(lines)
        val result = normalize(lines)
        val meaningful = result.lineSequence().any { it.isNotBlank() && it.trim() != "patch:" }
        return if (meaningful) result else null
    }

    private fun isMarker(line: String): Boolean = line.trimEnd().endsWith(MARK)
    private fun isPatchHeader(line: String): Boolean =
        line.removePrefix("\uFEFF").trim() == "patch:" && line.isNotEmpty() && line[0] != ' ' && line[0] != '\t'

    private fun patchBodyInsertionIndex(lines: MutableList<String>, patchIdx: Int): Int {
        var end = patchIdx + 1
        while (end < lines.size && (lines[end].isBlank() || lines[end][0] == ' ' || lines[end][0] == '\t')) end++
        while (end > patchIdx + 1 && lines[end - 1].isBlank()) end--
        return end
    }

    private fun normalize(lines: List<String>): String =
        lines.joinToString("\n").trimEnd('\n') + "\n"

    private fun mergePatchSections(lines: MutableList<String>) {
        val headers = lines.indices.filter { isPatchHeader(lines[it]) }
        if (headers.size <= 1) return
        val first = headers.first()
        val bodies = mutableListOf<String>()
        val remove = mutableSetOf<Int>()
        for ((n, h) in headers.withIndex()) {
            var end = h + 1
            while (end < lines.size) {
                val line = lines[end]
                if (line.isNotBlank() && line[0] != ' ' && line[0] != '\t') break
                end++
            }
            for (i in h + 1 until end) bodies.add(lines[i])
            val from = if (n == 0) h + 1 else h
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
