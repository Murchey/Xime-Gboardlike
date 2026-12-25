package com.kingzcheung.xime.settings

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 讯飞用户词库文本（`user_dict.txt`）解析。
 *
 * 格式：`#` 开头为注释，正文每行 `词条 类型`；类型 1 为联系人，0 或非法值按 0 处理。
 * 同目录的 `user_dict_bin.dic`、`userAss.bin` 是二进制文件，只给出明确引导，不导入。
 */
object XunfeiDictParser {

    data class Word(val text: String, val type: Int)

    data class Result(
        val words: List<Word>,
        /** 格式无效而跳过的正文行数。 */
        val skippedLines: Int,
        /** 同名词条合并的条数。 */
        val duplicateWords: Int,
    )

    private val WHITESPACE = Regex("\\s+")
    private val DIC_MAGIC = "adpt:usr".toByteArray(Charsets.US_ASCII)
    private val ASS_MAGIC = "ass\n".toByteArray(Charsets.US_ASCII)

    private const val ZIP_MESSAGE = "这是压缩包，请先解压，再选择里面的 user_dict.txt"
    private const val DIC_MESSAGE = "这是 user_dict_bin.dic，不是可导入的文本词库。请解压后选择 user_dict.txt"
    private const val ASS_MESSAGE = "这是 userAss.bin，不是词库文本。请解压后选择 user_dict.txt"
    private const val BINARY_MESSAGE = "这不是可导入的讯飞文本词库。请选择 user_dict.txt，而不是 .dic 或 .bin"

    /** 内容特征判断：是否像讯飞导出的 `user_dict.txt`（区别于普通文本与 Rime 码表）。 */
    fun looksLike(bytes: ByteArray): Boolean {
        val text = runCatching { decode(bytes) }.getOrNull() ?: return false
        if (text.contains("讯飞") || text.contains("user_dict", ignoreCase = true)) return true
        var body = 0
        var matched = 0
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            body++
            val parts = line.split(WHITESPACE)
            val word = parts.firstOrNull().orEmpty()
            val type = parts.getOrNull(1)
            if (parts.size == 2 && word.any { it.isLetter() } && type in setOf("0", "1")) {
                matched++
            }
        }
        return body > 0 && matched * 10 >= body * 8
    }

    /** 解析 `user_dict.txt` 的原始字节（支持 UTF-8 / UTF-16 / GB18030 文本）。 */
    fun parse(bytes: ByteArray): Result = parseText(decode(bytes))

    /** 解析已解码的文本。 */
    fun parseText(text: String): Result {
        val words = LinkedHashMap<String, Word>()
        var skipped = 0
        var duplicates = 0
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val parts = line.split(WHITESPACE)
            val word = parts.firstOrNull().orEmpty()
            if (word.isEmpty() || word.none { it.isLetter() }) {
                skipped++
                return@forEach
            }
            val type = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it == 1 } ?: 0
            val previous = words[word]
            if (previous == null) {
                words[word] = Word(word, type)
            } else {
                duplicates++
                if (type == 1 && previous.type == 0) words[word] = previous.copy(type = 1)
            }
        }
        return Result(words.values.toList(), skipped, duplicates)
    }

    /** 解码并区分选错文件时的提示。 */
    internal fun decode(bytes: ByteArray): String {
        require(bytes.isNotEmpty()) { "文件是空的，请选择 user_dict.txt" }
        if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            throw IllegalArgumentException(ZIP_MESSAGE)
        }
        if (startsWith(bytes, DIC_MAGIC)) throw IllegalArgumentException(DIC_MESSAGE)
        if (startsWith(bytes, ASS_MAGIC)) throw IllegalArgumentException(ASS_MESSAGE)

        val text = when {
            startsWith(bytes, byteArrayOf(0xFF.toByte(), 0xFE.toByte())) ->
                String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16LE"))
            startsWith(bytes, byteArrayOf(0xFE.toByte(), 0xFF.toByte())) ->
                String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16BE"))
            else -> decodeUtf8Strict(bytes) ?: String(bytes, Charset.forName("GB18030"))
        }.removePrefix("\uFEFF")
        require(text.none { it == '\u0000' || (it < ' ' && it !in "\r\n\t") }) { BINARY_MESSAGE }
        return text
    }

    private fun decodeUtf8Strict(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean =
        bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it] }
}
