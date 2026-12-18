package com.kingzcheung.xime.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.util.FileLogger
import java.io.IOException

/**
 * 讯飞用户词库导入：读取 `user_dict.txt`，为没有拼音码的词条生成空格音节全拼。
 * 管理副本存到 [ImportedDictStore]，同时通过 [XunfeiDictMerge] 合并进当前 Rime 用户词库。
 */
object XunfeiDictImporter {
    private const val TAG = "XunfeiDictImporter"

    /** 文本词库上限；词库容量 16384 条，正常文件远小于此值。 */
    internal const val MAX_BYTES = 16 * 1024 * 1024

    data class Preview(
        /** 建议的词库展示名。 */
        val dictionaryName: String,
        /** 用户选择的文件名，用于预览确认。 */
        val sourceName: String,
        val entries: List<DictEntry>,
        val skippedLines: Int,
        val duplicateWords: Int,
        val unsupportedWords: Int,
        val contactCount: Int,
    ) {
        val count: Int get() = entries.size
        val samples: List<DictEntry> get() = entries.take(SAMPLE_COUNT)
    }

    data class BuildResult(
        val entries: List<DictEntry>,
        val unsupportedWords: Int,
        val contactCount: Int,
    )

    private const val SAMPLE_COUNT = 5

    /**
     * 解析并生成预览；不写任何文件。
     *
     * @throws IllegalArgumentException 选错文件、没有可导入词条等可读原因
     * @throws IOException 文件过大或读取失败
     */
    fun preview(context: Context, uri: Uri): Preview {
        val bytes = readBytes(context, uri)
        val parsed = XunfeiDictParser.parse(bytes)
        if (parsed.words.isEmpty()) {
            throw IllegalArgumentException("没有在文件里找到讯飞词条。请确认选择的是 user_dict.txt")
        }
        val readings = XunfeiPinyin.readings(context)
        val built = buildEntries(parsed.words, readings, lookupProvider())
        if (built.entries.isEmpty()) {
            throw IllegalArgumentException("这些词条无法生成拼音编码，请确认文件内容是讯飞文本词库（user_dict.txt）")
        }
        val sourceName = sourceFileName(context, uri)
        return Preview(
            dictionaryName = suggestedName(sourceName),
            sourceName = sourceName,
            entries = built.entries,
            skippedLines = parsed.skippedLines,
            duplicateWords = parsed.duplicateWords,
            unsupportedWords = built.unsupportedWords,
            contactCount = built.contactCount,
        )
    }

    /**
     * 把解析出的词条转成可写入导入词库的 `DictEntry`。
     * 先尝试当前 Rime 反查的整词拼音，失败后逐字取常用读音。
     */
    internal fun buildEntries(
        words: List<XunfeiDictParser.Word>,
        readings: Map<Char, List<String>>,
        lookup: (String) -> String = { "" },
    ): BuildResult {
        val entries = ArrayList<DictEntry>(words.size)
        var unsupported = 0
        var contacts = 0
        for (word in words) {
            val text = word.text
            val isAscii = text.all { it in 'a'..'z' || it in 'A'..'Z' }
            val code = if (isAscii) {
                text.lowercase()
            } else {
                XunfeiPinyin.chooseLookupCode(text, lookup(text), readings)
                    ?: XunfeiPinyin.fallbackCode(text, readings)
            }
            if (code.isNullOrBlank()) {
                unsupported++
                continue
            }
            entries += DictEntry(text, code)
            if (word.type == 1) contacts++
        }
        return BuildResult(entries, unsupported, contacts)
    }

    data class ImportedResult(
        val dict: ImportedDictStore.ImportedDict,
        /** 合并到的当前用户积累词库名。 */
        val book: String,
        val merged: Int,
        val alreadyPresent: Int,
    )

    /**
     * 写一份管理副本，并把词条合并进当前 Rime 用户积累词库。
     *
     * 管理副本供查看、编辑、多选删除；合并清单记录真正由本次导入写入的词条，
     * 用户词库中原本已有的同词同码不重复写入，也不会在删除导入词库时被误删。
     */
    fun importIntoUserDict(
        context: Context,
        dictionaryName: String,
        entries: List<DictEntry>,
        slug: String,
    ): ImportedResult {
        require(entries.isNotEmpty()) { "没有可导入的词条" }
        if (entries.size > ImportedDictStore.MAX_ENTRIES) {
            error("词条过多，超过 ${ImportedDictStore.MAX_ENTRIES} 条上限")
        }
        val source = ImportedDictStore.importManagedSource(context, dictionaryName, entries, slug)
        try {
            val merge = XunfeiDictMerge.mergeNew(context, slug, entries)
            val dict = ImportedDictStore.list(context).find { it.slug == slug } ?: source.copy(xunfeiBook = merge.book)
            FileLogger.i(TAG, "imported xunfei dict '$dictionaryName': ${dict.count} entries, merged ${merge.merged} into ${merge.book}")
            return ImportedResult(dict, merge.book, merge.merged, merge.alreadyPresent)
        } catch (e: Throwable) {
            runCatching { XunfeiDictMerge.removeDictionary(context, slug) }
            ImportedDictStore.deleteSourceOnly(context, slug)
            throw e
        }
    }

    /** 读取所选文件的展示名（保留扩展名，方便用户确认选的是 user_dict.txt）。 */
    fun sourceFileName(context: Context, uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()
        return name.substringAfterLast('/').ifBlank { "user_dict.txt" }
    }

    /** 词库展示名：默认用讯飞用户词库；用户重命名过文件时沿用文件名。 */
    internal fun suggestedName(sourceName: String): String {
        val base = sourceName.substringBeforeLast('.').trim()
        return if (base.isBlank() || base.startsWith("user_dict", ignoreCase = true)) "讯飞用户词库" else base
    }

    /** 同名导入时追加序号，避免列表里出现多个同名条目。 */
    internal fun uniqueDisplayName(base: String, existing: Collection<String>): String {
        if (base !in existing) return base
        var i = 2
        while ("$base $i" in existing) i++
        return "$base $i"
    }

    private fun lookupProvider(): (String) -> String {
        if (!RimeEngine.isInitialized()) return { "" }
        val engine = RimeEngine.getInstance()
        // 设置页直接打开时可能还没有输入会话；反查不到会自然退回逐字读音。
        runCatching { engine.ensureSession() }
        return { word -> runCatching { engine.lookupText(word) }.getOrDefault("") }
    }

    private fun readBytes(context: Context, uri: Uri): ByteArray {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            UserDictIoManager.readAllBytesLimited(input, MAX_BYTES)
        } ?: throw IOException("无法读取所选文件")
        if (bytes.size > MAX_BYTES) {
            throw IOException("文件过大，超过 ${MAX_BYTES / 1024 / 1024}MB")
        }
        return bytes
    }
}
