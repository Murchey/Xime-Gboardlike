package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.util.FileLogger
import java.io.File

/**
 * 讯飞词库的「合并副本」：把管理副本中的词条写入当前 Rime 用户积累词库（`<book>.userdb`）。
 *
 * 管理副本仍是 `imported/<slug>.txt`，用于查看、编辑和删除；另存一份同目录的
 * `<slug>.xunfei` 清单，记录目标词库名和真正由本次导入写入的词条。
 * 用户词库里原本就有的同词同码不归导入词库所有，删除导入词库时不会误删用户自己的词。
 */
object XunfeiDictMerge {
    private const val TAG = "XunfeiDictMerge"
    private const val MANIFEST_SUFFIX = ".xunfei"
    private const val BOOK_PREFIX = "# book "
    private val WHITESPACE = Regex("\\s+")

    /** 合并副本的初始词频：与用户词库新增词条一致。 */
    internal const val COMMITS = UserDictIoManager.DEFAULT_COMMITS

    data class Manifest(val book: String, val entries: List<DictEntry>)
    data class MergeResult(val book: String, val merged: Int, val alreadyPresent: Int)

    private fun manifestFile(context: Context, slug: String): File =
        File(File(SchemaManager.getRimeDir(context), "imported"), "$slug$MANIFEST_SUFFIX")

    fun bookOf(context: Context, slug: String): String? = readManifest(context, slug)?.book

    /** 词条编码统一为单个空格分隔，供 userdb 的键匹配。 */
    internal fun normalizeCode(code: String): String =
        code.trim().split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")

    internal fun entryKey(word: String, code: String): String =
        word.trim() + "\u0000" + normalizeCode(code)

    internal fun parseManifest(text: String): Manifest? {
        var book: String? = null
        val entries = ArrayList<DictEntry>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith(BOOK_PREFIX)) {
                book = line.removePrefix(BOOK_PREFIX).trim()
                continue
            }
            if (line.startsWith("#")) continue
            val parts = line.split('\t')
            if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                entries += DictEntry(parts[0].trim(), normalizeCode(parts[1]))
            }
        }
        val target = book?.takeIf { it.isNotEmpty() } ?: return null
        return Manifest(target, entries.distinctBy { entryKey(it.word, it.code) })
    }

    internal fun renderManifest(book: String, entries: List<DictEntry>): String = buildString {
        append(BOOK_PREFIX).append(book.trim()).append('\n')
        for (entry in entries.distinctBy { entryKey(it.word, it.code) }) {
            append(entry.word.trim()).append('\t').append(normalizeCode(entry.code)).append('\n')
        }
    }

    fun readManifest(context: Context, slug: String): Manifest? {
        val file = manifestFile(context, slug)
        if (!file.isFile) return null
        return runCatching { parseManifest(file.readText(Charsets.UTF_8)) }
            .onFailure { FileLogger.w(TAG, "read manifest $slug failed: ${it.message}") }
            .getOrNull()
    }

    internal fun writeManifest(context: Context, slug: String, book: String, entries: List<DictEntry>) {
        val file = manifestFile(context, slug)
        file.parentFile?.mkdirs()
        file.writeText(renderManifest(book, entries), Charsets.UTF_8)
    }

    internal fun removeManifest(context: Context, slug: String) {
        manifestFile(context, slug).delete()
    }

    /**
     * 把导入词条合并进当前用户积累词库。
     *
     * 用户词库中已存在的同词同码不重复写入，也不记入合并清单，删除词库时不会误删。
     */
    fun mergeNew(context: Context, slug: String, entries: List<DictEntry>): MergeResult {
        val book = UserDictBookManager.active(context)
        ensureBook(context, book)
        val existing = userDbKeys(context, book)
        val owned = entries.filter { entryKey(it.word, it.code) !in existing }
        writeManifest(context, slug, book, owned)
        if (owned.isNotEmpty()) importEntries(context, book, owned)
        FileLogger.i(TAG, "merged $slug into $book: ${owned.size}/${entries.size} entries")
        return MergeResult(book, owned.size, entries.size - owned.size)
    }

    /** 管理页新增词条后同步到用户词库；若词库中本来就有则不记为导入所有。 */
    fun addEntry(context: Context, slug: String, entry: DictEntry) {
        val manifest = readManifest(context, slug) ?: return
        val normalized = entry.copy(word = entry.word.trim(), code = normalizeCode(entry.code))
        if (normalized.word.isEmpty() || normalized.code.isEmpty()) return
        val key = entryKey(normalized.word, normalized.code)
        if (manifest.entries.any { entryKey(it.word, it.code) == key }) return
        if (key in userDbKeys(context, manifest.book)) return
        importEntries(context, manifest.book, listOf(normalized))
        writeManifest(context, slug, manifest.book, manifest.entries + normalized)
    }

    /** 管理页编辑词条后同步：替换自己合并过的旧词，新词写入用户词库。 */
    fun replaceEntry(context: Context, slug: String, old: DictEntry, new: DictEntry) {
        val manifest = readManifest(context, slug) ?: return
        val oldEntry = old.copy(word = old.word.trim(), code = normalizeCode(old.code))
        val newEntry = new.copy(word = new.word.trim(), code = normalizeCode(new.code))
        if (newEntry.word.isEmpty() || newEntry.code.isEmpty()) return
        val oldKey = entryKey(oldEntry.word, oldEntry.code)
        val newKey = entryKey(newEntry.word, newEntry.code)
        if (oldKey == newKey) return
        val oldOwned = manifest.entries.any { entryKey(it.word, it.code) == oldKey }
        var owned = manifest.entries.filterNot { entryKey(it.word, it.code) == oldKey }
        if (oldOwned) {
            deleteOwned(context, manifest.book, listOf(oldEntry))
        }
        if (newKey !in userDbKeys(context, manifest.book) &&
            owned.none { entryKey(it.word, it.code) == newKey }) {
            importEntries(context, manifest.book, listOf(newEntry))
            owned = owned + newEntry
        }
        writeManifest(context, slug, manifest.book, owned)
    }

    /** 管理页删除选中词条后同步：只撤销本词库真正写入的那部分。 */
    fun removeEntries(context: Context, slug: String, entries: List<DictEntry>) {
        val manifest = readManifest(context, slug) ?: return
        val keys = entries.map { entryKey(it.word, it.code) }.toSet()
        val owned = manifest.entries.filter { entryKey(it.word, it.code) in keys }
        if (owned.isNotEmpty()) deleteOwned(context, manifest.book, owned)
        writeManifest(context, slug, manifest.book, manifest.entries.filterNot { entryKey(it.word, it.code) in keys })
    }

    /** 整库删除前调用：撤销该词库合并进用户词库的全部自有词条，再清掉合并清单。 */
    fun removeDictionary(context: Context, slug: String) {
        val manifest = readManifest(context, slug) ?: return
        if (manifest.entries.isNotEmpty()) deleteOwned(context, manifest.book, manifest.entries)
        removeManifest(context, slug)
    }

    /** 生成 userdb 导入文本：`词<TAB>音节 码<TAB>频率`。 */
    internal fun buildImportText(entries: List<DictEntry>): String = buildString {
        for (entry in entries) {
            val word = entry.word.trim()
            val code = normalizeCode(entry.code)
            if (word.isEmpty() || code.isEmpty()) continue
            append(word).append('\t').append(code).append('\t').append(COMMITS).append('\n')
        }
    }

    private fun importEntries(context: Context, book: String, entries: List<DictEntry>) {
        val text = buildImportText(entries)
        if (text.isBlank()) return
        UserDictIoManager.importFromText(context, book, text).getOrThrow()
    }

    private fun deleteOwned(context: Context, book: String, entries: List<DictEntry>) {
        if (entries.isEmpty() || UserDictIoManager.list(context).none { it.name == book }) return
        UserDictIoManager.deleteEntries(context, book, entries).getOrThrow()
    }

    private fun userDbKeys(context: Context, book: String): Set<String> =
        UserDictIoManager.readEntries(book).map { entryKey(it.word, it.code) }.toSet()

    private fun ensureBook(context: Context, book: String) {
        if (UserDictIoManager.list(context).none { it.name == book }) {
            UserDictBookManager.create(context, book).getOrThrow()
        }
    }
}
