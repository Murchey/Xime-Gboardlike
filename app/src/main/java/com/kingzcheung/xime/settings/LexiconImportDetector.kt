package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.lexicon.LexiconCodeSystem
import com.kingzcheung.xime.lexicon.LexiconEntry
import com.kingzcheung.xime.lexicon.LexiconFormatException
import com.kingzcheung.xime.lexicon.LexiconFormats
import com.kingzcheung.xime.lexicon.LexiconParser
import com.kingzcheung.xime.lexicon.ParsedLexicon
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * 统一的外部词库识别与解析入口：
 * 1. [LexiconFormats] 注册的二进制/文本格式（搜狗、百度、Fcitx5/libime）；
 * 2. 讯飞用户词库 `user_dict.txt`（只有词与类型，需要生成拼音）；
 * 3. Rime 文本码表（`词<TAB>拼音[<TAB>权重]`，兼容旧版「导入文本码表」）。
 */
object LexiconImportDetector {

    sealed class Kind {
        data class Standard(val parser: LexiconParser) : Kind()
        object Xunfei : Kind()
        object RimeTable : Kind()
    }

    /** 支持格式说明（含本分支额外的讯飞与 Rime 文本码表）。 */
    fun supportedDescription(): String =
        LexiconFormats.supportedDescription() + "、讯飞用户词库、Rime 文本码表"

    /** 按扩展名判断是否可能是词库文件。 */
    fun mayBeLexicon(name: String): Boolean =
        LexiconFormats.candidates(name).isNotEmpty() || name.endsWith(".txt", ignoreCase = true)

    /** 探测格式（只读内容特征，不解析全文）。 */
    fun detect(name: String, bytes: ByteArray): Kind? {
        LexiconFormats.detect(name, bytes)?.let { return Kind.Standard(it) }
        if (!name.endsWith(".txt", ignoreCase = true)) return null
        if (XunfeiDictImporter.looksLike(bytes)) return Kind.Xunfei
        if (looksLikeRimeTable(bytes)) return Kind.RimeTable
        return null
    }

    /** 严格解析；格式内容损坏抛 [LexiconFormatException] 或 [IOException]。 */
    fun parse(context: Context, name: String, bytes: ByteArray, kind: Kind): ParsedLexicon = when (kind) {
        is Kind.Standard -> kind.parser.parse(name, bytes)
        Kind.Xunfei -> XunfeiDictImporter.parseLexicon(context, bytes, name)
        Kind.RimeTable -> parseRimeTable(name, bytes)
    }

    private fun looksLikeRimeTable(bytes: ByteArray): Boolean {
        val text = decodeUtf8Strict(bytes, 256 * 1024) ?: return false
        var lines = 0
        var matched = 0
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            lines++
            val parts = line.split('\t')
            if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank() &&
                parts[1].any { it in 'a'..'z' || it in 'A'..'Z' }
            ) {
                matched++
            }
        }
        return lines > 0 && matched * 10 >= lines * 6
    }

    internal fun parseRimeTable(name: String, bytes: ByteArray): ParsedLexicon {
        val text = decodeUtf8Strict(bytes, Int.MAX_VALUE)
            ?: throw LexiconFormatException("不是 UTF-8 文本，无法按 Rime 文本码表解析")
        val entries = ArrayList<LexiconEntry>()
        var skipped = 0
        var duplicates = 0
        val seen = HashSet<String>()
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split('\t')
            if (parts.size < 2) {
                skipped++
                continue
            }
            val word = parts[0].trim()
            val code = PinyinCodeSplitter.split(parts[1])
            if (word.isEmpty() || code.isEmpty()) {
                skipped++
                continue
            }
            if (!seen.add(word + '\u0000' + code)) {
                duplicates++
                continue
            }
            val weight = parts.getOrNull(2)?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 1
            entries += LexiconEntry(word, code, weight.coerceAtMost(1_000_000))
        }
        return ParsedLexicon(
            formatId = "rime-table",
            formatName = "Rime 文本码表",
            codeSystem = LexiconCodeSystem.PINYIN,
            entries = entries,
            skipped = skipped,
            duplicates = duplicates,
        )
    }

    internal fun displayName(sourceName: String): String {
        val base = sourceName.substringAfterLast('/').substringAfterLast('\\')
        val without = base.removeSuffix(".dict.yaml")
        val name = (if ('.' in without) without.substringBeforeLast('.') else without).trim()
        return name.ifEmpty { "导入词库" }.take(60)
    }

    private fun decodeUtf8Strict(bytes: ByteArray, limit: Int): String? {
        val head = if (bytes.size > limit) bytes.copyOf(limit) else bytes
        for (cut in 0..minOf(3, head.size)) {
            val slice = if (cut == 0) head else head.copyOf(head.size - cut)
            try {
                return Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(slice))
                    .toString()
            } catch (_: CharacterCodingException) {
                // 探测切片可能截断多字节字符，回退再试
            }
        }
        return null
    }
}
