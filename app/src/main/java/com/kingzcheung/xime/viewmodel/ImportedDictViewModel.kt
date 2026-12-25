package com.kingzcheung.xime.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.R
import com.kingzcheung.xime.dictionary.ImportedDictManager
import com.kingzcheung.xime.i18n.tr
import com.kingzcheung.xime.lexicon.LexiconCodeSystem
import com.kingzcheung.xime.lexicon.ParsedLexicon
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.LexiconImportDetector
import com.kingzcheung.xime.settings.PinyinCodeSplitter
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.UserDictIoManager
import com.kingzcheung.xime.settings.XunfeiDictImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

data class ImportedDictUiItem(
    val id: String,
    val displayName: String,
    val formatName: String,
    val codeSystem: String,
    val entryCount: Int,
    val schemeIds: List<String>,
    val schemeNames: List<String>,
    val enabled: Boolean,
    val compiled: Boolean,
)

data class ImportedDictUiState(
    val items: List<ImportedDictUiItem> = emptyList(),
    val isLoading: Boolean = true,
    val isWorking: Boolean = false,
    val message: String? = null,
    val schemeOptions: List<ImportedDictManager.SchemeOption> = emptyList(),
    val pendingImport: PendingImport? = null,
    val openedId: String? = null,
    val openedName: String = "",
    val entries: List<DictEntry> = emptyList(),
    val filtered: List<DictEntry> = emptyList(),
    val query: String = "",
    val selecting: Boolean = false,
    val selectedKeys: Set<String> = emptySet(),
    val pendingDeleteId: String? = null,
    val editing: EditingEntry? = null,
    val addingNew: Boolean = false,
) {
    data class PendingImport(
        val sourceName: String,
        val displayName: String,
        val formatName: String,
        val parsed: ParsedLexicon,
        val samples: List<DictEntry>,
    ) {
        val count: Int get() = parsed.entries.size
    }

    data class EditingEntry(
        val word: String,
        val code: String,
        val newWord: String,
        val newCode: String,
    )
}

/**
 * 「词库管理 → 导入词库」：统一导入（文件/URL/浏览器）、挂载方案、启停、删除，
 * 以及查看、搜索、编辑导入词条。
 */
class ImportedDictViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext

    private val _uiState = MutableStateFlow(ImportedDictUiState())
    val uiState: StateFlow<ImportedDictUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = _uiState.value.items.isEmpty()) }
            val (items, options) = withContext(Dispatchers.IO) {
                val rimeDir = SchemaManager.getRimeDir(context)
                val options = ImportedDictManager.compatiblePinyinSchemes(context)
                val items = ImportedDictManager.list(context).map { record ->
                    ImportedDictUiItem(
                        id = record.id,
                        displayName = record.displayName,
                        formatName = record.formatName.ifBlank { tr(R.string.s_ciku) },
                        codeSystem = codeSystemLabel(record.codeSystem),
                        entryCount = record.entryCount,
                        schemeIds = record.attachedSchemas,
                        schemeNames = record.attachedSchemas.map { schemaId ->
                            SchemaManager.getSchemaDisplayName(context, schemaId) ?: schemaId
                        },
                        enabled = record.enabled,
                        compiled = java.io.File(rimeDir, "build/${record.id}.table.bin").isFile,
                    )
                }
                items to options
            }
            _uiState.update { it.copy(items = items, schemeOptions = options, isLoading = false) }
        }
    }

    // ── 文件导入（统一识别所有词库格式） ──

    fun previewFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, message = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = queryDisplayName(uri)
                    val head = context.contentResolver.openInputStream(uri)?.use {
                        readAtMost(it, SNIFF_BYTES)
                    } ?: error(tr(R.string.s_wufaduquwenjian))
                    val kind = LexiconImportDetector.detect(name, head)
                        ?: error(tr(R.string.s_daoruciku_buzhichi, LexiconImportDetector.supportedDescription()))
                    val limit = when (kind) {
                        is LexiconImportDetector.Kind.Standard -> kind.parser.maxBytes
                        LexiconImportDetector.Kind.Xunfei -> XunfeiDictImporter.MAX_BYTES
                        LexiconImportDetector.Kind.RimeTable -> 64 * 1024 * 1024
                    }
                    val bytes = context.contentResolver.openInputStream(uri)?.use {
                        UserDictIoManager.readAllBytesLimited(it, limit)
                    } ?: error(tr(R.string.s_wufaduquwenjian))
                    if (bytes.size > limit) error(tr(R.string.s_ciku_wenjianguoda))
                    val parsed = LexiconImportDetector.parse(context, name, bytes, kind)
                    if (parsed.entries.isEmpty()) error(tr(R.string.s_ciku_wuneirong))
                    val display = when (kind) {
                        LexiconImportDetector.Kind.Xunfei -> XunfeiDictImporter.suggestedName(name)
                        else -> LexiconImportDetector.displayName(name)
                    }
                    ImportedDictUiState.PendingImport(
                        sourceName = name,
                        displayName = display,
                        formatName = parsed.formatName,
                        parsed = parsed,
                        samples = parsed.entries.take(5).map { DictEntry(it.word, it.code, it.weight) },
                    )
                }
            }
            _uiState.update {
                it.copy(
                    isWorking = false,
                    pendingImport = result.getOrNull(),
                    message = result.exceptionOrNull()?.let { e -> "解析词库失败：${e.message}" },
                )
            }
        }
    }

    fun cancelImport() {
        _uiState.update { it.copy(pendingImport = null) }
    }

    fun confirmImport(schemeIds: List<String>) {
        val pending = _uiState.value.pendingImport ?: return
        if (schemeIds.isEmpty()) {
            _uiState.update { it.copy(message = tr(R.string.s_daoruciku_qingxuanze)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, pendingImport = null, message = null) }
            val result = withContext(Dispatchers.IO) {
                ImportedDictManager.importLexicon(
                    context = context,
                    parsed = pending.parsed,
                    sourceName = pending.sourceName,
                    schemeIds = schemeIds,
                    displayName = pending.displayName,
                )
            }
            val items = loadItems()
            _uiState.update {
                it.copy(
                    isWorking = false,
                    items = items,
                    message = result.fold(
                        onSuccess = { record ->
                            val schemeId = record.attachedSchemas.firstOrNull()
                            val schemeName = schemeId?.let { id ->
                                SchemaManager.getSchemaDisplayName(context, id) ?: id
                            } ?: ""
                            tr(
                                R.string.s_ciku_daoruchenggong,
                                record.displayName,
                                record.entryCount,
                                schemeName,
                            ) + if (record.droppedCount > 0) {
                                tr(R.string.s_ciku_bianyi_shaoshi, record.droppedCount)
                            } else ""
                        },
                        onFailure = { e -> tr(R.string.s_daoruciku_caozuoshibai, e.message ?: tr(R.string.s_daorushibai)) },
                    ),
                )
            }
            reloadOptions()
        }
    }

    /** 从 URL 导入；调用方已让用户选好挂载方案。 */
    fun importFromUrl(url: String, schemeIds: List<String>) {
        if (schemeIds.isEmpty()) {
            _uiState.update { it.copy(message = tr(R.string.s_daoruciku_qingxuanze)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, message = null) }
            val result = withContext(Dispatchers.IO) {
                SchemaManager.importFromUrl(
                    context = context,
                    url = url,
                    lexiconSchemeIds = schemeIds,
                )
            }
            val items = loadItems()
            _uiState.update {
                it.copy(
                    isWorking = false,
                    items = items,
                    message = result.message ?: if (result.success) {
                        tr(R.string.s_daoruchenggong)
                    } else {
                        tr(R.string.s_daorushibai)
                    },
                )
            }
            reloadOptions()
        }
    }

    // ── 方案绑定 / 启停 / 删除 ──

    fun setEnabled(item: ImportedDictUiItem, enabled: Boolean) {
        if (item.schemeIds.isEmpty()) {
            _uiState.update { it.copy(message = tr(R.string.s_ciku_xuanzefangan)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, message = null) }
            val result = withContext(Dispatchers.IO) {
                ImportedDictManager.setEnabled(context, item.id, enabled)
            }
            afterMutation(result, item.displayName)
        }
    }

    fun rebind(item: ImportedDictUiItem, schemeIds: List<String>) {
        if (schemeIds.isEmpty()) {
            _uiState.update { it.copy(message = tr(R.string.s_daoruciku_qingxuanze)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, message = null) }
            val result = withContext(Dispatchers.IO) {
                ImportedDictManager.rebind(context, item.id, schemeIds)
            }
            afterMutation(result, item.displayName)
        }
    }

    fun requestDeleteDict(id: String) {
        _uiState.update { it.copy(pendingDeleteId = id) }
    }

    fun cancelDeleteDict() {
        _uiState.update { it.copy(pendingDeleteId = null) }
    }

    fun confirmDeleteDict() {
        val id = _uiState.value.pendingDeleteId ?: return
        val name = _uiState.value.items.firstOrNull { it.id == id }?.displayName ?: id
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, pendingDeleteId = null, message = null) }
            val result = withContext(Dispatchers.IO) {
                ImportedDictManager.delete(context, id)
            }
            val items = loadItems()
            _uiState.update { state ->
                val stillOpen = state.openedId?.takeIf { open -> items.any { it.id == open } }
                state.copy(
                    isWorking = false,
                    items = items,
                    openedId = stillOpen,
                    openedName = if (stillOpen == null) "" else state.openedName,
                    entries = if (stillOpen == null) emptyList() else state.entries,
                    filtered = if (stillOpen == null) emptyList() else state.filtered,
                    message = result.fold(
                        onSuccess = { tr(R.string.s_daoruciku_yishanchu, name) },
                        onFailure = { e -> tr(R.string.s_daoruciku_caozuoshibai, e.message ?: tr(R.string.s_daorushibai)) },
                    ),
                )
            }
            reloadOptions()
        }
    }

    private suspend fun afterMutation(result: Result<Unit>, displayName: String) {
        val items = loadItems()
        _uiState.update {
            it.copy(
                isWorking = false,
                items = items,
                message = result.fold(
                    onSuccess = { tr(R.string.s_daoruciku_yigengxin, displayName) },
                    onFailure = { e ->
                        tr(R.string.s_daoruciku_caozuoshibai, e.message ?: tr(R.string.s_daorushibai))
                    },
                ),
            )
        }
        reloadOptions()
    }

    private suspend fun loadItems(): List<ImportedDictUiItem> = withContext(Dispatchers.IO) {
        val rimeDir = SchemaManager.getRimeDir(context)
        ImportedDictManager.list(context).map { record ->
            ImportedDictUiItem(
                id = record.id,
                displayName = record.displayName,
                formatName = record.formatName.ifBlank { tr(R.string.s_ciku) },
                codeSystem = codeSystemLabel(record.codeSystem),
                entryCount = record.entryCount,
                schemeIds = record.attachedSchemas,
                schemeNames = record.attachedSchemas.map { schemaId ->
                    SchemaManager.getSchemaDisplayName(context, schemaId) ?: schemaId
                },
                enabled = record.enabled,
                compiled = java.io.File(rimeDir, "build/${record.id}.table.bin").isFile,
            )
        }
    }

    private fun reloadOptions() {
        viewModelScope.launch {
            val options = withContext(Dispatchers.IO) { ImportedDictManager.compatiblePinyinSchemes(context) }
            _uiState.update { it.copy(schemeOptions = options) }
        }
    }

    // ── 词条查看 / 搜索 / 编辑 ──

    fun open(id: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isWorking = true, query = "", selecting = false, selectedKeys = emptySet(),
                    editing = null, addingNew = false,
                )
            }
            val entries = withContext(Dispatchers.IO) { ImportedDictManager.readEntries(context, id) }
            val name = _uiState.value.items.find { it.id == id }?.displayName ?: id
            _uiState.update {
                it.copy(
                    isWorking = false,
                    openedId = id,
                    openedName = name,
                    entries = entries,
                    filtered = entries,
                )
            }
        }
    }

    fun closeOpened() {
        _uiState.update {
            it.copy(
                openedId = null,
                openedName = "",
                entries = emptyList(),
                filtered = emptyList(),
                query = "",
                selecting = false,
                selectedKeys = emptySet(),
                editing = null,
                addingNew = false,
            )
        }
    }

    fun setQuery(query: String) {
        _uiState.update { it.copy(query = query, filtered = filter(it.entries, query)) }
    }

    /** 词条筛选：词或码包含关键词（忽略大小写）。纯函数。 */
    internal fun filter(entries: List<DictEntry>, query: String): List<DictEntry> {
        val q = query.trim()
        if (q.isEmpty()) return entries
        return entries.filter {
            it.word.contains(q, ignoreCase = true) || it.code.contains(q, ignoreCase = true)
        }
    }

    fun enterSelecting() {
        if (_uiState.value.filtered.isEmpty()) return
        _uiState.update { it.copy(selecting = true, selectedKeys = emptySet()) }
    }

    fun exitSelecting() {
        _uiState.update { it.copy(selecting = false, selectedKeys = emptySet()) }
    }

    fun toggleSelect(entry: DictEntry) {
        val state = _uiState.value
        if (!state.selecting) return
        val k = key(entry)
        _uiState.update {
            it.copy(selectedKeys = if (k in it.selectedKeys) it.selectedKeys - k else it.selectedKeys + k)
        }
    }

    fun toggleSelectAll() {
        val state = _uiState.value
        if (!state.selecting) return
        val all = state.filtered.map { key(it) }.toSet()
        _uiState.update {
            it.copy(
                selectedKeys = if (all.isNotEmpty() && it.selectedKeys.containsAll(all)) {
                    it.selectedKeys - all
                } else {
                    it.selectedKeys + all
                },
            )
        }
    }

    fun deleteSelected() {
        val state = _uiState.value
        val id = state.openedId ?: return
        if (state.selectedKeys.isEmpty()) return
        val remaining = state.entries.filterNot { key(it) in state.selectedKeys }
        val count = state.selectedKeys.size
        if (remaining.isEmpty()) {
            _uiState.update { it.copy(message = "词库至少要保留一条词条") }
            return
        }
        saveEntries(id, state.openedName, remaining, state.query) {
            "已删除 $count 条词"
        }
    }

    fun startAddEntry() {
        _uiState.update {
            it.copy(editing = ImportedDictUiState.EditingEntry("", "", "", ""), addingNew = true)
        }
    }

    fun commitAddEntry() {
        val state = _uiState.value
        val editing = state.editing ?: return
        val id = state.openedId ?: return
        val word = editing.newWord.trim()
        val code = normalizeCode(editing.newCode)
        if (word.isEmpty() || code.isEmpty()) {
            _uiState.update {
                it.copy(message = "词和编码都不能为空", editing = null, addingNew = false)
            }
            return
        }
        if (state.entries.any { key(it) == key(DictEntry(word, code)) }) {
            _uiState.update { it.copy(message = "该词与编码已存在", editing = null, addingNew = false) }
            return
        }
        val updated = state.entries + DictEntry(word, code)
        saveEntries(id, state.openedName, updated, state.query, closeDialog = {
            it.copy(editing = null, addingNew = false)
        }) {
            "已添加「$word」"
        }
    }

    fun startEdit(entry: DictEntry) {
        _uiState.update {
            it.copy(
                editing = ImportedDictUiState.EditingEntry(entry.word, entry.code, entry.word, entry.code),
                addingNew = false,
            )
        }
    }

    fun updateEditing(newWord: String, newCode: String) {
        _uiState.update { s -> s.copy(editing = s.editing?.copy(newWord = newWord, newCode = newCode)) }
    }

    fun cancelEdit() {
        _uiState.update { it.copy(editing = null, addingNew = false) }
    }

    fun commitEdit() {
        val state = _uiState.value
        val editing = state.editing ?: return
        val id = state.openedId ?: return
        val word = editing.newWord.trim()
        val code = normalizeCode(editing.newCode)
        if (word.isEmpty() || code.isEmpty()) {
            _uiState.update { it.copy(message = "词和编码都不能为空", editing = null) }
            return
        }
        val oldKey = key(DictEntry(editing.word, editing.code))
        val newKey = key(DictEntry(word, code))
        val duplicate = state.entries.any { key(it) == newKey && key(it) != oldKey }
        if (duplicate) {
            _uiState.update { it.copy(message = "该词与编码已存在", editing = null) }
            return
        }
        val updated = state.entries.map {
            if (key(it) == oldKey) DictEntry(word, code, it.weight) else it
        }
        saveEntries(id, state.openedName, updated, state.query, closeDialog = { it.copy(editing = null) }) {
            "已保存"
        }
    }

    private fun saveEntries(
        id: String,
        name: String,
        updated: List<DictEntry>,
        query: String,
        closeDialog: (ImportedDictUiState) -> ImportedDictUiState = { it },
        successMessage: () -> String,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, message = null, selecting = false, selectedKeys = emptySet()) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    ImportedDictManager.replaceEntries(context, id, updated).getOrThrow()
                    ImportedDictManager.readEntries(context, id)
                }
            }
            val entries = result.getOrNull() ?: _uiState.value.entries
            val items = loadItems()
            _uiState.update { state ->
                val closed = closeDialog(state)
                closed.copy(
                    isWorking = false,
                    items = items,
                    openedName = name,
                    entries = entries,
                    filtered = filter(entries, query),
                    message = result.fold(
                        onSuccess = { successMessage() },
                        onFailure = { e -> "保存失败：${e.message}" },
                    ),
                )
            }
        }
    }

    fun exportDict(id: String, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, message = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ImportedDictManager.exportText(context, id)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("无法写入所选文件")
                }
            }
            _uiState.update {
                it.copy(
                    isWorking = false,
                    message = result.fold(
                        onSuccess = { "已导出" },
                        onFailure = { e -> "导出失败：${e.message}" },
                    ),
                )
            }
        }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun normalizeCode(raw: String): String {
        val cleaned = raw.trim().replace("\t", "").replace("\n", "")
        return PinyinCodeSplitter.split(cleaned)
    }

    private fun key(entry: DictEntry): String = entry.word + "\u0000" + entry.code

    private fun codeSystemLabel(value: String): String = when (value) {
        LexiconCodeSystem.PINYIN.name -> tr(R.string.subtype_label_pinyin)
        LexiconCodeSystem.WUBI.name -> tr(R.string.s_bianma_wubi)
        else -> tr(R.string.s_bianma_qita)
    }

    private fun queryDisplayName(uri: Uri): String {
        val raw = try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "dict"
        return SchemaManager.sanitizeDisplayName(raw)
    }

    private fun readAtMost(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(limit, 8 * 1024))
        val chunk = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val n = input.read(chunk, 0, minOf(chunk.size, limit - out.size()))
            if (n < 0) break
            out.write(chunk, 0, n)
        }
        return out.toByteArray()
    }

    private companion object {
        const val SNIFF_BYTES = 64 * 1024
    }
}
