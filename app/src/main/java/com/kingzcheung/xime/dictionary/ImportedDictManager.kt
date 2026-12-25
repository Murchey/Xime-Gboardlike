package com.kingzcheung.xime.dictionary

import android.content.Context
import android.util.Log
import com.kingzcheung.xime.R
import com.kingzcheung.xime.i18n.tr
import com.kingzcheung.xime.lexicon.LexiconCodeSystem
import com.kingzcheung.xime.lexicon.LexiconFormats
import com.kingzcheung.xime.lexicon.ParsedLexicon
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.DictionaryHelper
import com.kingzcheung.xime.settings.ImportedDictPatch
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.PinyinCodeSplitter
import com.kingzcheung.xime.settings.SchemaCustomPatch
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.XunfeiDictMerge
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.random.Random

/**
 * 导入词库：把外部词库转换成派生 `.dict.yaml`，再通过
 * `<方案>.custom.yaml` 的 `translator/packs` 挂到方案上。
 *
 * 不改用户已有的 `.dict.yaml` / `.schema.yaml`，也不写 userdb/leveldb。
 * 具体格式由 [LexiconFormats] 里的解析器负责；本类只处理「统一词条模型 -> 派生词典 -> packs」。
 *
 * 本分支以 `imported/lexicons.json` 作为元数据清单（随 rime 目录一起备份），
 * 并在首次读取时把旧版 `imported/<slug>.txt` + 合并表迁移为派生词典。
 */
object ImportedDictManager {

    private const val TAG = "ImportedDict"

    private const val PACK_PREFIX = "xime_import_"
    private const val LEGACY_DIR = "imported"
    private const val MANIFEST_FILE = "lexicons.json"
    private const val LEGACY_MERGED_NAME = "imported_dicts"

    /** 当前线程正在由 [deploy] 应用的待落库清单；嵌套的部署前对齐不再读旧清单覆盖。 */
    private val deployingRecords = ThreadLocal<List<ImportedDict>?>()

    @Serializable
    data class ImportedDict(
        val id: String,
        val displayName: String,
        val entryCount: Int,
        val attachedSchemas: List<String> = emptyList(),
        val namespaces: Map<String, String> = emptyMap(),
        val createdAt: Long = 0L,
        /** 解析器格式 id。 */
        val formatId: String = "",
        /** 解析器格式名（如「搜狗细胞词库」），仅用于展示。 */
        val formatName: String = "",
        /** 用户选择的原文件名。 */
        val sourceName: String = "",
        /** [ParsedLexicon.codeSystem] 的名字，仅用于展示。 */
        val codeSystem: String = "PINYIN",
        /** 停用后保留文件和记录，只从 packs 托管块里摘掉。 */
        val enabled: Boolean = true,
        /**
         * 编译产物比原词库少的条数（方案音节表不接受的编码会被 librime 丢弃）。
         * 只在导入当次有意义，不落库。
         */
        val droppedCount: Int = 0,
    )

    @Serializable
    private data class Manifest(val items: List<ImportedDict> = emptyList())

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    data class SchemeOption(val id: String, val name: String)

    /** 可挂拼音词库的已启用方案；用户必须自己选，不能自动决定。 */
    fun compatiblePinyinSchemes(context: Context): List<SchemeOption> =
        SchemaManager.getEnabledSchemas(context)
            .filter { isPinyinScheme(context, it) }
            .map { schemaId ->
                SchemeOption(
                    id = schemaId,
                    name = SchemaManager.getSchemaDisplayName(context, schemaId) ?: schemaId,
                )
            }

    /**
     * 导入一本已解析的词库，挂到用户明确选择的方案上。
     *
     * 交互式导入要求 [schemeIds] 非空：多方案场景下 app 不能替用户决定。
     * 网页 / URL 等非交互入口传 [allowUnbound] = true，先入库不挂载，等用户到
     * 「词库管理」里选方案。
     */
    suspend fun importLexicon(
        context: Context,
        parsed: ParsedLexicon,
        sourceName: String,
        schemeIds: List<String>,
        allowUnbound: Boolean = false,
        displayName: String? = null,
    ): Result<ImportedDict> = runCatching {
        if (parsed.entries.isEmpty()) {
            throw IOException(tr(R.string.s_ciku_wuneirong))
        }
        if (parsed.codeSystem != LexiconCodeSystem.PINYIN) {
            throw IOException(
                tr(R.string.s_ciku_geshibuzhichi, LexiconFormats.supportedDescription())
            )
        }
        val selected = schemeIds.distinct()
        if (selected.isEmpty() && !allowUnbound) {
            throw IOException(tr(R.string.s_ciku_xuanzefangan))
        }
        val namespaces = if (selected.isEmpty()) emptyMap() else resolveNamespaces(context, selected)

        Log.i(TAG, "import ${parsed.formatId}: entries=${parsed.entries.size}, schemes=$selected")
        val entries = parsed.entries.map { DictEntry(it.word, it.code, it.weight) }
        importEntries(
            context = context,
            entries = entries,
            sourceName = sourceName,
            schemeIds = selected,
            namespaces = namespaces,
            parsedFormatId = parsed.formatId,
            parsedFormatName = parsed.formatName,
            parsedCodeSystem = parsed.codeSystem.name,
            displayNameOverride = displayName?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * 方案包安装/切换后对齐绑定。
     *
     * 派生词典作为用户数据跨包保留；记录里已不存在的方案从绑定中摘掉，
     * 失去全部方案的记录保留为「未挂载」，等用户重新选方案（不删用户导入的词库）。
     * 同时重写各方案 `.custom.yaml` 的 packs 托管块——包内容重建会丢掉旧 custom.yaml。
     */
    suspend fun reconcileAfterPackageChange(context: Context): Result<Unit> = runCatching {
        val rimeDir = SchemaManager.getRimeDir(context)
        val existing = installedSchemaIds(rimeDir)
        val all = list(context)
        val updated = ArrayList<ImportedDict>(all.size)
        var changed = false
        for (record in all) {
            val keep = record.attachedSchemas.filter { it in existing }
            val next = if (keep.size == record.attachedSchemas.size) {
                record
            } else {
                changed = true
                record.copy(
                    attachedSchemas = keep,
                    namespaces = record.namespaces.filterKeys { it in keep },
                    enabled = record.enabled && keep.isNotEmpty(),
                )
            }
            updated += next
        }
        if (changed) {
            saveRecords(context, updated)
            FileLogger.i(TAG, "reconciled imported lexicons after package change")
        }
        val schemes = updated.flatMap { it.attachedSchemas }.distinct()
        if (schemes.isNotEmpty()) {
            applyPacksForSchemes(context, schemes, updated)
        }
    }

    /**
     * 部署前对齐托管块；若当前正处于旧词库迁移（已持有 legacyMutex），
     * 直接读取已落盘清单，避免再次进入 list() 造成自锁。
     */
    suspend fun reconcileBeforeDeploy(context: Context) {
        if (deployingRecords.get() != null) return
        val records = if (legacyMutex.isLocked) readRecords(context) else list(context)
        val schemes = records.flatMap { it.attachedSchemas }.distinct()
        if (schemes.isNotEmpty()) {
            applyPacksForSchemes(context, schemes, records)
        }
    }

    /**
     * 按清单重写各方案的导入词库托管块。
     *
     * 部署前调用：`custom.yaml` 坏档被守卫删除后，这里能把块重建回来；
     * 平时也顺手纠正被外部工具改乱的块（幂等）。
     *
     * [records] 非 null 时用调用方尚未落库的最新清单，避免部署把刚写入的
     * 新导入/改绑/启停/删除结果覆盖回旧状态。
     */
    suspend fun reconcileManagedBlocks(
        context: Context,
        records: List<ImportedDict>? = null,
    ): Result<Unit> = runCatching {
        val all = records ?: list(context)
        val schemes = all.flatMap { it.attachedSchemas }.distinct()
        if (schemes.isNotEmpty()) {
            applyPacksForSchemes(context, schemes, all)
        }
    }

    /** 删除一本导入词库：摘掉 packs、删派生词典、部署、更新清单。 */
    suspend fun delete(context: Context, id: String): Result<Unit> = runCatching {
        val all = list(context)
        val record = all.firstOrNull { it.id == id }
            ?: throw IOException("词库记录不存在")
        val remaining = all.filter { it.id != id }
        val backups = applyPacksForSchemes(
            context = context,
            schemeIds = record.attachedSchemas,
            records = remaining,
            namespaceHints = record.namespaces,
        )
        val rimeDir = SchemaManager.getRimeDir(context)
        val dictFile = File(rimeDir, "${record.id}.dict.yaml")
        val backupFile = File(context.cacheDir, "${record.id}.dict.yaml.bak")
        val hadDict = dictFile.isFile
        try {
            if (hadDict) {
                dictFile.copyTo(backupFile, overwrite = true)
                dictFile.delete()
            }
            if (!deploy(context, remaining)) {
                throw IOException(tr(R.string.s_ciku_bushu_shibai))
            }
            File(rimeDir, "build/${record.id}.table.bin").delete()
            saveRecords(context, remaining)
        } catch (e: Exception) {
            if (hadDict) backupFile.copyTo(dictFile, overwrite = true)
            restorePacks(backups)
            runCatching { deploy(context, all) }
            backupFile.delete()
            throw e
        }
        backupFile.delete()
    }

    /** 启用/停用：停用只摘 packs，保留派生词典和记录。 */
    suspend fun setEnabled(context: Context, id: String, enabled: Boolean): Result<Unit> = runCatching {
        val all = list(context)
        val index = all.indexOfFirst { it.id == id }
        if (index < 0) throw IOException("词库记录不存在")
        if (all[index].attachedSchemas.isEmpty()) {
            throw IOException(tr(R.string.s_ciku_xuanzefangan))
        }
        val updated = all.toMutableList()
        updated[index] = all[index].copy(enabled = enabled)
        val record = updated[index]
        val backups = applyPacksForSchemes(
            context = context,
            schemeIds = record.attachedSchemas,
            records = updated,
            namespaceHints = record.namespaces,
        )
        try {
            if (!deploy(context, updated)) {
                throw IOException(tr(R.string.s_ciku_bushu_shibai))
            }
            if (enabled) {
                val table = File(SchemaManager.getRimeDir(context), "build/${record.id}.table.bin")
                if (!table.isFile) throw IOException(tr(R.string.s_ciku_meiyouchanwu, record.id))
            }
            saveRecords(context, updated)
        } catch (e: Exception) {
            restorePacks(backups)
            runCatching { deploy(context, all) }
            throw e
        }
    }

    private data class CustomBackup(val file: File, val original: String?)

    /** 按期望的清单重写各方案的 packs 托管块；返回原文件内容用于回滚。 */
    private fun applyPacksForSchemes(
        context: Context,
        schemeIds: Collection<String>,
        records: List<ImportedDict>,
        namespaceHints: Map<String, String> = emptyMap(),
    ): List<CustomBackup> {
        val rimeDir = SchemaManager.getRimeDir(context)
        val backups = mutableListOf<CustomBackup>()
        try {
            for (schemeId in schemeIds.distinct()) {
                val namespace = namespaceHints[schemeId]
                    ?: records.firstOrNull { schemeId in it.attachedSchemas }
                        ?.namespaces?.get(schemeId)
                    ?: "translator"
                val custom = File(rimeDir, "$schemeId.custom.yaml")
                // 九键原生补丁（rime_jni.cc DoEnsureT9SchemaPatches）会扫描包含
                // "translator/packs" 的行，块状 packs/+ 会被当成畸形补丁直接删掉。
                // T9 方案改用一行内联的 translator/packs，且把原生个人词库放在首位。
                val isT9 = runCatching {
                    KeysConfigHelper.loadConfig(context)
                    isT9Schema(schemeId)
                }.getOrDefault(false) || schemeId.contains("t9", ignoreCase = true)
                val existingText = SchemaCustomPatch.readText(custom)
                val (original, adopted) = if (isT9) {
                    adoptOutsideExplicitPacks(existingText, namespace)
                } else {
                    // 块外若已有同名 "packs/+"（第三方方案自带），先收编进我们的块，
                    // 否则 YAML 重复键会让其中一边静默丢失。
                    adoptOutsideAppendPacks(existingText, namespace)
                }
                val packs = activePackIds(records, schemeId, namespace)

                // 方案原文件里声明的 packs 可能指向不存在的词典（如 pinyin_simp 的
                // user_simp）。这种悬空项排在最前会让 librime 的 pack 循环丢掉
                // syllabary，导致后面导入词库编出 0 条目表；不碰原 schema，
                // 在 custom.yaml 里改成显式覆盖 packs，只保留有源文件的那几项。
                val schemaFile = File(rimeDir, "$schemeId.schema.yaml")
                val declared = if (schemaFile.isFile) {
                    parsePacks(schemaFile.readText(Charsets.UTF_8), namespace)
                } else {
                    emptyList()
                }
                val validDeclared = declared.filter { File(rimeDir, "$it.dict.yaml").isFile }
                val hasDangling = validDeclared.size != declared.size

                if (isT9) {
                    val nativePack = "user_" + schemeId.filter {
                        it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_'
                    }
                    if (nativePack.isNotEmpty()) ensureT9PackDictFile(rimeDir, nativePack)
                    // 原生补丁要求首个 token 为合法 user_*，否则会再次判为畸形并剥离。
                    val t9Packs = buildList {
                        if (nativePack.isNotEmpty()) add(nativePack)
                        addAll(validDeclared)
                        addAll(adopted)
                        addAll(packs)
                    }.distinct().filter { it.matches(Regex("[A-Za-z0-9_-]+")) }
                    if (original.isBlank() && t9Packs.isEmpty()) continue
                    backups += CustomBackup(custom, original.ifBlank { null })
                    SchemaCustomPatch.write(
                        custom,
                        upsertManagedPackBlock(
                            original,
                            namespace,
                            t9Packs,
                            replacePacks = true,
                            inline = true,
                        ),
                    )
                    continue
                }

                val finalPacks = if (hasDangling) {
                    (validDeclared + adopted + packs).distinct()
                } else {
                    (adopted + packs).distinct()
                }

                if (original.isBlank() && finalPacks.isEmpty()) continue
                backups += CustomBackup(custom, original.ifBlank { null })
                SchemaCustomPatch.write(
                    custom,
                    upsertManagedPackBlock(
                        original,
                        namespace,
                        finalPacks,
                        replacePacks = hasDangling,
                    ),
                )
            }
        } catch (e: Exception) {
            restorePacks(backups)
            throw e
        }
        return backups
    }

    /** 指定方案/命名空间下应挂载的已启用词库 pack（按记录顺序）。 */
    internal fun activePackIds(
        records: List<ImportedDict>,
        schemeId: String,
        namespace: String,
    ): List<String> = records
        .filter {
            it.enabled && schemeId in it.attachedSchemas &&
                (it.namespaces[schemeId] ?: "translator") == namespace
        }
        .map { it.id }

    private fun restorePacks(backups: List<CustomBackup>) {
        for (backup in backups) {
            val original = backup.original
            if (original == null) {
                backup.file.delete()
            } else {
                SchemaCustomPatch.write(backup.file, original)
            }
        }
    }

    /** 已导入的词库（元数据清单 + 文件索引）。 */
    suspend fun list(context: Context): List<ImportedDict> {
        migrateLegacy(context)
        return readRecords(context)
    }

    // ── 词条读取与编辑（替换派生词典内容后重新部署） ──

    /** 读某本导入词库的全部词条。 */
    fun readEntries(context: Context, id: String): List<DictEntry> {
        val file = File(SchemaManager.getRimeDir(context), "$id.dict.yaml")
        if (!file.isFile) return emptyList()
        return runCatching { DictionaryHelper.parseDictEntries(file.readText(Charsets.UTF_8)) }
            .onFailure { FileLogger.w(TAG, "read $id.dict.yaml failed: ${it.message}") }
            .getOrDefault(emptyList())
    }

    /** 导出为文本码表（`# name 展示名` + `词<TAB>码`）。 */
    suspend fun exportText(context: Context, id: String): String {
        val name = list(context).firstOrNull { it.id == id }?.displayName ?: id
        return buildString {
            append("# name ").append(name.replace('\n', ' ')).append('\n')
            for (entry in readEntries(context, id)) {
                append(entry.word).append('\t').append(entry.code).append('\n')
            }
        }
    }

    /** 用编辑后的词条列表替换派生词典并重新部署；词条为空时拒绝。 */
    suspend fun replaceEntries(
        context: Context,
        id: String,
        entries: List<DictEntry>,
    ): Result<Unit> = runCatching {
        if (entries.isEmpty()) throw IOException("词库至少要保留一条词条")
        val all = list(context)
        val index = all.indexOfFirst { it.id == id }
        if (index < 0) throw IOException("词库记录不存在")
        val old = all[index]
        val rimeDir = SchemaManager.getRimeDir(context)
        val dictFile = File(rimeDir, "$id.dict.yaml")
        val backup = if (dictFile.isFile) dictFile.readText(Charsets.UTF_8) else null
        val unique = entries.distinctBy { it.word + "\u0000" + it.code }
        val normalized = normalizeEntries(rimeDir, old.attachedSchemas.firstOrNull(), unique)
        writeDictYaml(dictFile, id, normalized, old.sourceName)
        try {
            val updated = all.toMutableList()
            updated[index] = old.copy(entryCount = normalized.size)
            if (!deploy(context, updated)) {
                throw IOException(tr(R.string.s_ciku_bushu_shibai))
            }
            saveRecords(context, updated)
        } catch (e: Exception) {
            if (backup != null) {
                dictFile.writeText(backup, Charsets.UTF_8)
            } else {
                dictFile.delete()
            }
            runCatching { deploy(context, all) }
            throw e
        }
    }

    internal fun buildDictYaml(
        id: String,
        entries: List<DictEntry>,
        sourceName: String = "",
    ): String {
        require(id.matches(Regex("[A-Za-z0-9_-]+"))) { "非法词库名：$id" }
        val sb = StringBuilder()
        sb.append("# Rime dictionary\n")
        sb.append("# encoding: utf-8\n")
        sourceName.trim().takeIf { it.isNotEmpty() }?.let {
            sb.append("# imported from: ").append(it.replace('\n', ' ').replace('\r', ' ')).append('\n')
        }
        sb.append("---\n")
        sb.append("name: ").append(id).append('\n')
        sb.append("version: \"1\"\n")
        sb.append("sort: by_weight\n")
        sb.append("use_preset_vocabulary: false\n")
        sb.append("...\n")
        for (entry in entries) {
            sb.append(entry.word).append('\t').append(entry.code)
            entry.weight?.let { sb.append('\t').append(it) }
            sb.append('\n')
        }
        return sb.toString()
    }

    /** 流式写派生词典，避免大词库在内存里再拼一份完整文本。 */
    internal fun writeDictYaml(
        file: File,
        id: String,
        entries: List<DictEntry>,
        sourceName: String = "",
    ) {
        require(id.matches(Regex("[A-Za-z0-9_-]+"))) { "非法词库名：$id" }
        file.parentFile?.mkdirs()
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.append("# Rime dictionary\n")
            writer.append("# encoding: utf-8\n")
            sourceName.trim().takeIf { it.isNotEmpty() }?.let {
                writer.append("# imported from: ")
                    .append(it.replace('\n', ' ').replace('\r', ' '))
                    .append('\n')
            }
            writer.append("---\n")
            writer.append("name: ").append(id).append('\n')
            writer.append("version: \"1\"\n")
            writer.append("sort: by_weight\n")
            writer.append("use_preset_vocabulary: false\n")
            writer.append("...\n")
            for (entry in entries) {
                writer.append(entry.word).append('\t').append(entry.code)
                entry.weight?.let { writer.append('\t').append(it.toString()) }
                writer.append('\n')
            }
        }
    }

    /**
     * 写入/替换 app 托管的 packs 块。保留 custom.yaml 里用户自己的内容。
     * [packNames] 为空时只移除托管块。
     */
    internal fun upsertManagedPackBlock(
        original: String,
        namespace: String,
        packNames: List<String>,
        /** true = 直接覆盖 `packs`；false = 追加到现有 `packs`。 */
        replacePacks: Boolean = false,
        /** 写成 `"packs": ["a", "b"]` 一行内联形式（T9 原生补丁兼容）。 */
        inline: Boolean = false,
    ): String {
        if (packNames.isEmpty()) {
            return SchemaCustomPatch.removeBlock(original, SchemaCustomPatch.IMPORTED_DICTS)
        }
        packNames.forEach {
            require(it.matches(Regex("[A-Za-z0-9_-]+"))) { "非法 packs 项：$it" }
        }
        if (inline) {
            val items = packNames.distinct().joinToString(", ") { "\"$it\"" }
            val body = "  \"$namespace/packs\": [$items]\n"
            return SchemaCustomPatch.replaceBlock(
                original,
                SchemaCustomPatch.IMPORTED_DICTS,
                body,
            )
        }
        val key = if (replacePacks) {
            "\"$namespace/packs\""
        } else {
            "\"$namespace/packs/+\""
        }
        val body = buildString {
            append("  ").append(key).append(":\n")
            packNames.distinct().forEach { append("    - ").append(it).append('\n') }
        }
        return SchemaCustomPatch.replaceBlock(
            original,
            SchemaCustomPatch.IMPORTED_DICTS,
            body,
        )
    }

    internal fun removeManagedBlock(text: String): String =
        SchemaCustomPatch.removeBlock(text, SchemaCustomPatch.IMPORTED_DICTS)

    /**
     * 收编块外已有的 `<namespace>/packs`（内联 `[...]` 或块状列表）并移除原行，
     * 供 T9 原生补丁兼容写法使用，避免同一个 YAML 键出现两份。
     */
    internal fun adoptOutsideExplicitPacks(
        text: String,
        namespace: String,
    ): Pair<String, List<String>> {
        val withoutOurs = SchemaCustomPatch.removeBlock(text, SchemaCustomPatch.IMPORTED_DICTS)
        if (withoutOurs.isBlank()) return text to emptyList()
        val keyLine = Regex(
            """^[ ]{2}"?${Regex.escape(namespace)}/packs(?!/\+)"?[ \t]*:[ \t]*(.*)$"""
        )
        val items = ArrayList<String>()
        val kept = ArrayList<String>()
        val lines = withoutOurs.lines()
        var i = 0
        var found = false
        while (i < lines.size) {
            val m = keyLine.matchEntire(lines[i])
            if (m != null) {
                found = true
                val inlineValue = m.groupValues[1].substringBefore('#').trim()
                if (inlineValue.startsWith("[")) {
                    inlineValue.trim('[', ']')
                        .split(',')
                        .map { it.trim().trim('"', '\'') }
                        .filter { it.isNotEmpty() }
                        .forEach { items += it }
                } else {
                    i++
                    while (i < lines.size && lines[i].trim().startsWith("- ")) {
                        items += lines[i].trim().removePrefix("- ").trim().trim('"', '\'')
                        i++
                    }
                    continue
                }
                i++
                continue
            }
            kept += lines[i]
            i++
        }
        if (!found) return text to emptyList()
        if (items.any { !it.matches(Regex("[A-Za-z0-9_-]+")) }) {
            FileLogger.w(TAG, "skip adopting unrecognized packs block (namespace=$namespace)")
            return text to emptyList()
        }
        val cleaned = kept.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trimEnd() + "\n"
        return cleaned to items
    }

    /** 与原生 T9 补丁 EnsureT9PackDictFile 一致：确保个人词库源文件存在。 */
    private fun ensureT9PackDictFile(rimeDir: File, packName: String) {
        val file = File(rimeDir, "$packName.dict.yaml")
        if (file.isFile) return
        runCatching {
            file.writeText(
                "# Rime dict\n---\nname: $packName\nversion: '1.0'\n" +
                    "sort: original\nuse_preset_vocabulary: false\n...\n",
                Charsets.UTF_8,
            )
        }.onFailure { FileLogger.w(TAG, "create T9 pack dict failed: ${it.message}") }
    }

    /**
     * 把托管块**之外**已有的 `<namespace>/packs/+` 收编进来。
     *
     * 第三方方案自带的 custom.yaml 可能也写了同名键，而我们只能用文本块追加；
     * 两个同名 YAML 键会互相覆盖（后写者赢），必须合并成一份。只认最规矩的
     * 块状列表写法，其余形态原样保留并记日志，避免误伤第三方内容。
     *
     * @return 摘掉块外 packs/+ 之后的文本 + 收编到的词库名
     */
    internal fun adoptOutsideAppendPacks(
        text: String,
        namespace: String,
    ): Pair<String, List<String>> {
        val withoutOurs = SchemaCustomPatch.removeBlock(text, SchemaCustomPatch.IMPORTED_DICTS)
        if (withoutOurs.isBlank()) return text to emptyList()

        val keyLine = Regex("""^[ ]{2}"?${Regex.escape(namespace)}/packs/\+"?[ \t]*:[ \t]*$""")
        val items = ArrayList<String>()
        val kept = ArrayList<String>()
        val lines = withoutOurs.lines()
        var i = 0
        var found = false
        while (i < lines.size) {
            if (!found && keyLine.matches(lines[i])) {
                found = true
                i++
                while (i < lines.size && lines[i].trim().startsWith("- ")) {
                    items += lines[i].trim().removePrefix("- ").trim().trim('"', '\'')
                    i++
                }
                continue
            }
            kept += lines[i]
            i++
        }
        if (!found) return text to emptyList()
        if (items.isEmpty() || items.any { !it.matches(Regex("[A-Za-z0-9_-]+")) }) {
            FileLogger.w(TAG, "skip adopting unrecognized packs/+ block (namespace=$namespace)")
            return text to emptyList()
        }
        val cleaned = kept.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trimEnd() + "\n"
        FileLogger.i(TAG, "adopted external packs/+ entries: $items")
        return cleaned to items
    }

    /**
     * 读取 schema 顶层的 `<namespace>/packs` 列表（纯文本解析，不引入完整 YAML 解析，
     * 也避免兼容 `__include`/锚点等 Rime 扩展写法）。
     */
    internal fun parsePacks(schemaText: String, namespace: String): List<String> {
        val result = ArrayList<String>()
        var inSection = false
        var inPacks = false
        for (raw in schemaText.lineSequence()) {
            val line = raw.substringBefore('#').trimEnd()
            if (line.isBlank()) continue
            val indent = line.length - line.trimStart().length
            val trimmed = line.trim()
            if (!inSection) {
                if (indent == 0 && trimmed == "$namespace:") inSection = true
                continue
            }
            if (indent == 0) break
            if (!inPacks) {
                if (indent == 2 && trimmed == "packs:") inPacks = true
                continue
            }
            if (trimmed.startsWith("- ")) {
                val name = trimmed.removePrefix("- ").trim().trim('"', '\'')
                if (name.isNotEmpty()) result += name
            } else if (indent <= 2) {
                inPacks = false
            }
        }
        return result
    }

    internal data class TranslatorInfo(val component: String, val namespace: String)

    /** 从 schema 的 `engine/translators` 里找第一个 table/script translator。 */
    internal fun parseMainTranslator(schemaText: String): TranslatorInfo? {
        var inTranslators = false
        for (raw in schemaText.lineSequence()) {
            val line = raw.trim()
            if (!inTranslators) {
                if (line == "translators:") inTranslators = true
                continue
            }
            if (line.isEmpty() || line.startsWith("#")) continue
            if (!line.startsWith("-")) break
            val item = line.removePrefix("-").substringBefore('#').trim()
            if (item.isEmpty()) continue
            val component = item.substringBefore('@').trim()
            val namespace = if ('@' in item) item.substringAfter('@').trim() else "translator"
            if (component == "table_translator" || component == "script_translator") {
                return TranslatorInfo(component, namespace)
            }
        }
        return null
    }

    private fun resolveNamespaces(
        context: Context,
        schemeIds: List<String>,
    ): Map<String, String> {
        val namespaces = LinkedHashMap<String, String>()
        for (schemaId in schemeIds) {
            if (!isPinyinScheme(context, schemaId)) {
                throw IOException(tr(R.string.s_ciku_fanganbujianrong, schemaId))
            }
            val namespace = detectTranslator(context, schemaId)?.namespace
                ?: throw IOException(tr(R.string.s_ciku_wufanyiqi))
            namespaces[schemaId] = namespace
        }
        return namespaces
    }

    internal fun isPinyinScheme(context: Context, schemaId: String): Boolean {
        val schemaText = runCatching {
            File(SchemaManager.getRimeDir(context), "$schemaId.schema.yaml")
                .readText(Charsets.UTF_8)
        }.getOrNull()
        return isPinyinSchema(schemaId, schemaText)
    }

    /**
     * 按翻译器类型判定能否挂拼音词库（可单测）。
     *
     * 九键（t9*）方案同样是 script_translator，packs 一样能挂；旧版按 id 前缀
     * 直接排除，导致内置「拼音九键」根本不出现在挂载方案列表里。
     */
    internal fun isPinyinSchema(schemaId: String, schemaText: String?): Boolean {
        if (schemaId.contains("handwriting")) return false
        if (schemaText.isNullOrBlank()) return false
        return parseMainTranslator(schemaText)?.component == "script_translator"
    }

    private fun detectTranslator(context: Context, schemaId: String): TranslatorInfo? {
        val schemaFile = File(SchemaManager.getRimeDir(context), "$schemaId.schema.yaml")
        if (!schemaFile.isFile) return null
        return runCatching {
            parseMainTranslator(schemaFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    /** 把词条编码改写成目标方案词典实际使用的音节形式；无带调方案时原样返回。 */
    private fun normalizeEntries(
        rimeDir: File,
        schemeId: String?,
        entries: List<DictEntry>,
    ): List<DictEntry> {
        if (schemeId == null || entries.isEmpty()) return entries
        val forms = runCatching {
            SyllableForms.resolve(rimeDir, schemeId, entries.map { it.code })
        }.getOrElse {
            FileLogger.w(TAG, "resolve syllable forms for $schemeId failed: ${it.message}")
            return entries
        }
        if (forms.isEmpty()) return entries
        var changed = 0
        val out = entries.map { entry ->
            val code = SyllableForms.rewriteCode(entry.code, forms)
            if (code != entry.code) changed++
            if (code == entry.code) entry else entry.copy(code = code)
        }
        if (changed > 0) {
            FileLogger.i(TAG, "normalized $changed/${entries.size} codes for $schemeId")
        }
        return out
    }

    private suspend fun importEntries(
        context: Context,
        entries: List<DictEntry>,
        sourceName: String,
        schemeIds: List<String>,
        namespaces: Map<String, String>,
        parsedFormatId: String,
        parsedFormatName: String,
        parsedCodeSystem: String,
        displayNameOverride: String? = null,
    ): ImportedDict {
        val rimeDir = SchemaManager.getRimeDir(context)
        val existing = list(context)
        val id = newId(rimeDir, sourceName)
        val dictFile = File(rimeDir, "$id.dict.yaml")
        val record = ImportedDict(
            id = id,
            displayName = displayNameOverride ?: displayName(sourceName),
            entryCount = entries.size,
            attachedSchemas = schemeIds,
            namespaces = namespaces,
            createdAt = System.currentTimeMillis(),
            formatId = parsedFormatId,
            formatName = parsedFormatName,
            sourceName = sourceName,
            codeSystem = parsedCodeSystem,
            // 未挂载的导入先停用，避免出现在「已启用」状态却没有方案可生效。
            enabled = schemeIds.isNotEmpty(),
        )
        val backups = mutableListOf<CustomBackup>()
        try {
            Log.i(TAG, "importEntries id=$id schemes=$schemeIds")
            // 方案的词典编码可能带声调（万象 `dàn`），外部词库是无调拼音（`dan`）；
            // 不改写的话 librime 会以 invalid syllable 整条丢弃。
            val normalized = normalizeEntries(rimeDir, schemeIds.firstOrNull(), entries)
            writeDictYaml(dictFile, id, normalized, sourceName)
            backups += applyPacksForSchemes(
                context = context,
                schemeIds = schemeIds,
                records = existing + record,
                namespaceHints = namespaces,
            )

            // 未挂载时不写 packs，也不会有 table 产物；等用户绑定后再编译。
            if (schemeIds.isNotEmpty()) {
                var deployed = deploy(context, existing + record)
                var table = File(rimeDir, "build/$id.table.bin")
                if (!table.isFile) {
                    // 首次增量部署有时只更新了编译后的方案配置而未编出新增 pack 表；
                    // 清掉部署 hash 再维护一次（通常走全量同步部署）即可补编。
                    FileLogger.w(TAG, "table missing after first deploy, retrying: $id")
                    SettingsPreferences.setDeploymentHash(context, "")
                    deployed = deploy(context, existing + record)
                    table = File(rimeDir, "build/$id.table.bin")
                }
                Log.i(TAG, "deploy ok=$deployed table=${table.isFile}")
                if (!table.isFile) {
                    throw IOException(
                        if (deployed) tr(R.string.s_ciku_meiyouchanwu, id)
                        else tr(R.string.s_ciku_bushu_shibai)
                    )
                }
                // 防御：librime 的 packs 编译曾出现「文件存在但 0 条目」的产物
                // （同一 schema 有多个 packs 且前一个源文件缺失时 syllabary 被搬空）。
                if (tableEntryCount(table) == 0) {
                    throw IOException(tr(R.string.s_ciku_bianyi_weikong, id))
                }
            }

            // 编译产物条数少于原词库：说明有编码不被方案音节表接受（librime 已丢弃）。
            var dropped = 0
            if (schemeIds.isNotEmpty()) {
                val compiled = tableEntryCount(File(rimeDir, "build/$id.table.bin"))
                if (compiled != null && compiled < normalized.size) {
                    dropped = normalized.size - compiled
                    FileLogger.w(
                        TAG,
                        "compiled $compiled < imported ${normalized.size} " +
                            "($dropped entries dropped by syllabary check)",
                    )
                }
            }

            saveRecords(context, existing + record)
            return record.copy(droppedCount = dropped)
        } catch (e: Exception) {
            Log.e(TAG, "importEntries failed: ${e.message}", e)
            dictFile.delete()
            restorePacks(backups)
            // 尽量把已部署的 pack 撤掉；失败也不再掩盖原始错误。
            runCatching { deploy(context, existing) }
            throw e
        }
    }

    /** 已导入词库改挂到新方案集合；旧方案不在新集合里就摘掉。 */
    suspend fun rebind(context: Context, id: String, schemeIds: List<String>): Result<Unit> = runCatching {
        val all = list(context)
        val index = all.indexOfFirst { it.id == id }
        if (index < 0) throw IOException("词库记录不存在")
        val selected = schemeIds.distinct()
        if (selected.isEmpty()) throw IOException(tr(R.string.s_ciku_xuanzefangan))
        val old = all[index]
        val namespaces = resolveNamespaces(context, selected)
        // 改绑到带调方案（万象）时，派生词典的编码也要跟着换写法，否则会被整条丢弃。
        runCatching {
            SyllableForms.normalizeDictFile(
                SchemaManager.getRimeDir(context),
                selected.first(),
                File(SchemaManager.getRimeDir(context), "${old.id}.dict.yaml"),
            )
        }.onFailure { FileLogger.w(TAG, "normalize dict codes on rebind failed: ${it.message}") }
        val updated = all.toMutableList()
        // 首次给未挂载词库绑定方案时自动启用。
        updated[index] = old.copy(
            attachedSchemas = selected,
            namespaces = namespaces,
            enabled = if (old.attachedSchemas.isEmpty()) true else old.enabled,
        )

        val affected = (old.attachedSchemas + selected).distinct()
        val hints = old.namespaces + namespaces
        val backups = applyPacksForSchemes(context, affected, updated, hints)
        try {
            if (!deploy(context, updated)) {
                throw IOException(tr(R.string.s_ciku_bushu_shibai))
            }
            val table = File(SchemaManager.getRimeDir(context), "build/${old.id}.table.bin")
            if (!table.isFile) throw IOException(tr(R.string.s_ciku_meiyouchanwu, old.id))
            saveRecords(context, updated)
        } catch (e: Exception) {
            restorePacks(backups)
            runCatching { deploy(context, all) }
            throw e
        }
    }

    /**
     * 读 `Rime::Table/4.0` 表头里的 num_entries（偏移 0x28，小端）。
     * 只认这个格式；其它版本返回 null（不做判断）。
     */
    private fun tableEntryCount(file: File): Int? = runCatching {
        file.inputStream().use { input ->
            val header = ByteArray(0x2C)
            var read = 0
            while (read < header.size) {
                val n = input.read(header, read, header.size - read)
                if (n <= 0) return null
                read += n
            }
            val format = String(header, 0, 32, Charsets.US_ASCII).trimEnd('\u0000')
            if (!format.startsWith("Rime::Table/")) return null
            (header[0x28].toInt() and 0xff) or
                ((header[0x29].toInt() and 0xff) shl 8) or
                ((header[0x2a].toInt() and 0xff) shl 16) or
                ((header[0x2b].toInt() and 0xff) shl 24)
        }
    }.getOrNull()

    private fun newId(rimeDir: File, sourceName: String): String {
        repeat(20) {
            val seed = "$sourceName|${System.currentTimeMillis()}|${Random.nextLong()}"
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(seed.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
                .take(8)
            val id = "$PACK_PREFIX$hash"
            if (!File(rimeDir, "$id.dict.yaml").exists()) return id
        }
        throw IOException("无法生成词库文件名")
    }

    private fun displayName(sourceName: String): String {
        val base = sourceName.substringAfterLast('/').substringAfterLast('\\')
        val withoutDictSuffix = base.removeSuffix(".dict.yaml")
        val name = (if ('.' in withoutDictSuffix) {
            withoutDictSuffix.substringBeforeLast('.')
        } else {
            withoutDictSuffix
        }).trim().ifEmpty { "导入词库" }
        return name.take(60)
    }

    // ── 部署 ──

    /** 重建 packs 块并触发部署；未初始化引擎时先初始化。 */
    private suspend fun deploy(context: Context, records: List<ImportedDict>): Boolean {
        reconcileManagedBlocks(context, records)
        ensureEngine(context)
        val previous = deployingRecords.get()
        deployingRecords.set(records)
        val ok = try {
            runCatching { RimeConfigHelper.ensureDeployment(context) }
                .onFailure { FileLogger.w(TAG, "deploy imported dicts failed: ${it.message}") }
                .getOrDefault(false)
        } finally {
            if (previous != null) deployingRecords.set(previous) else deployingRecords.remove()
        }
        runCatching {
            if (RimeEngine.isInitialized()) RimeEngine.getInstance().recreateSession()
        }.onFailure { FileLogger.w(TAG, "recreate session failed: ${it.message}") }
        return ok
    }

    private fun ensureEngine(context: Context) {
        if (RimeEngine.isInitialized()) return
        runCatching {
            val (userDataDir, sharedDataDir) = RimeConfigHelper.initializeRimeData(context)
            RimeEngine.getInstance().initialize(userDataDir, sharedDataDir)
        }.onFailure { FileLogger.w(TAG, "initialize engine before deploy failed: ${it.message}") }
    }

    // ── 元数据清单 ──

    private fun manifestFile(context: Context): File =
        File(File(SchemaManager.getRimeDir(context), LEGACY_DIR), MANIFEST_FILE)

    private fun readRecords(context: Context): List<ImportedDict> {
        val file = manifestFile(context)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(Manifest.serializer(), file.readText(Charsets.UTF_8)).items
        }.onFailure { FileLogger.w(TAG, "read imported lexicon manifest failed: ${it.message}") }
            .getOrDefault(emptyList())
    }

    private fun saveRecords(context: Context, records: List<ImportedDict>) {
        val file = manifestFile(context)
        file.parentFile?.mkdirs()
        val tmp = File.createTempFile("lexicons.", ".tmp", file.parentFile)
        try {
            tmp.writeText(json.encodeToString(Manifest.serializer(), Manifest(records)), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.delete()
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                }
            }
        } finally {
            tmp.delete()
        }
    }

    internal fun installedSchemaIds(rimeDir: File): Set<String> =
        rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") }
            ?.map { it.name.removeSuffix(".schema.yaml") }
            ?.toSet()
            .orEmpty()

    // ── 旧版导入词库迁移 ──

    private val legacyMutex = Mutex()

    /**
     * 旧版实现把词库存为 `imported/<slug>.txt` 并合并成 `imported_dicts.txt`，
     * 通过 `table_translator@imported_dicts` 挂到所有方案。这里把它们迁移为
     * 派生词典 + packs，并撤掉旧翻译器，避免升级后重复候选或数据消失。
     */
    private suspend fun migrateLegacy(context: Context) {
        legacyMutex.withLock {
            val rimeDir = SchemaManager.getRimeDir(context)
            val dir = File(rimeDir, LEGACY_DIR)
            val oldSources = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") }.orEmpty()
            val mergedFile = File(rimeDir, "$LEGACY_MERGED_NAME.txt")
            val hasLegacyPatch = hasLegacyTranslatorPatch(rimeDir)
            if (oldSources.isEmpty() && !mergedFile.isFile && !hasLegacyPatch) return
            if (oldSources.isEmpty()) {
                cleanupLegacyTranslators(rimeDir)
                mergedFile.delete()
                return
            }

            val existing = readRecords(context)
            val migrated = ArrayList<ImportedDict>()
            val compatible = compatiblePinyinSchemes(context).map { it.id }
            for (source in oldSources) {
                val slug = source.name.removeSuffix(".txt")
                val parsed = runCatching { parseLegacySource(source) }.getOrNull() ?: continue
                val (name, rawEntries) = parsed
                val entries = rawEntries.mapNotNull { e ->
                    val code = PinyinCodeSplitter.split(e.code)
                    if (e.word.isBlank() || code.isBlank()) null
                    else DictEntry(e.word.trim(), code, e.weight)
                }.distinctBy { it.word + "\u0000" + it.code }
                if (entries.isEmpty()) continue
                val isXunfei = File(dir, "$slug.xunfei").isFile
                val schemes = compatible
                val namespaces = if (schemes.isEmpty()) emptyMap()
                    else runCatching { resolveNamespaces(context, schemes) }
                        .getOrElse { schemes.associateWith { "translator" } }
                val id = newId(rimeDir, source.name)
                val record = ImportedDict(
                    id = id,
                    displayName = name.ifBlank { slug },
                    entryCount = entries.size,
                    attachedSchemas = schemes,
                    namespaces = namespaces,
                    createdAt = source.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis(),
                    formatId = if (isXunfei) "xunfei" else "legacy",
                    formatName = if (isXunfei) "讯飞用户词库" else "旧版导入词库",
                    sourceName = source.name,
                    enabled = schemes.isNotEmpty(),
                )
                val normalized = normalizeEntries(rimeDir, schemes.firstOrNull(), entries)
                writeDictYaml(File(rimeDir, "$id.dict.yaml"), id, normalized, source.name)
                migrated += record
            }

            val allMigrated = oldSources.isNotEmpty() &&
                oldSources.all { src -> migrated.any { it.sourceName == src.name } }
            if (migrated.isNotEmpty()) {
                val allRecords = existing + migrated
                runCatching {
                    applyPacksForSchemes(
                        context,
                        migrated.flatMap { it.attachedSchemas }.distinct(),
                        allRecords,
                    )
                }.onFailure { FileLogger.w(TAG, "apply migrated packs failed: ${it.message}") }
                saveRecords(context, allRecords)
                for (record in migrated) {
                    val slug = record.sourceName.removeSuffix(".txt")
                    val isXunfei = File(dir, "$slug.xunfei").isFile
                    if (isXunfei) {
                        // 旧版讯飞词库合并进 userdb 的词条改由派生词典提供，撤销旧合并；
                        // 只删本词库自有词条，不动用户自己积累的词。
                        runCatching { XunfeiDictMerge.removeDictionary(context, slug) }
                            .onFailure { FileLogger.w(TAG, "undo legacy xunfei merge $slug failed: ${it.message}") }
                        File(dir, "$slug.xunfei").delete()
                    }
                    File(dir, "$slug.txt").delete()
                }
                runCatching { deploy(context, allRecords) }
                    .onFailure { FileLogger.w(TAG, "deploy migrated lexicons failed: ${it.message}") }
                FileLogger.i(TAG, "migrated ${migrated.size} legacy imported dict(s)")
            }
            // 全部旧词库迁移成功才撤掉旧合并表与旧翻译器；有失败项时保留旧通道避免丢词。
            if (allMigrated) {
                cleanupLegacyTranslators(rimeDir)
                mergedFile.delete()
            } else {
                FileLogger.w(TAG, "legacy imported dicts partially migrated; keep legacy merged table")
            }
        }
    }

    private fun parseLegacySource(file: File): Pair<String, List<DictEntry>> {
        var name = ""
        val entries = ArrayList<DictEntry>()
        file.forEachLine(Charsets.UTF_8) { raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("# name ") -> name = line.removePrefix("# name ").trim()
                line.startsWith("#") -> Unit
                else -> {
                    val parts = line.split('\t')
                    if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                        val weight = parts.getOrNull(2)?.trim()?.toIntOrNull()
                        entries += DictEntry(parts[0].trim(), parts[1].trim(), weight)
                    }
                }
            }
        }
        return name to entries
    }

    private fun hasLegacyTranslatorPatch(rimeDir: File): Boolean =
        rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".custom.yaml") }?.any { f ->
            runCatching {
                val text = f.readText(Charsets.UTF_8)
                text.contains(LEGACY_MERGED_NAME) || text.contains("# >>> xime:imported-dicts")
            }.getOrDefault(false)
        } == true

    private fun cleanupLegacyTranslators(rimeDir: File) {
        val files = rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".custom.yaml") } ?: return
        for (file in files) {
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            if (!text.contains(LEGACY_MERGED_NAME) && !text.contains("# >>> xime:imported-dicts")) continue
            val schemaId = file.name.removeSuffix(".custom.yaml")
            val cleaned = runCatching {
                ImportedDictPatch.patchCustomYaml(text, enable = false, t9 = isT9Schema(schemaId))
            }.getOrNull() ?: continue
            if (cleaned != text) {
                runCatching { ImportedDictPatch.write(file, cleaned) }
            }
        }
    }
}
