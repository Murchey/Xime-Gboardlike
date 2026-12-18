package com.kingzcheung.xime.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.settings.ImportedDictStore
import com.kingzcheung.xime.settings.XunfeiDictImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class XunfeiDictImportUiState(
    val busy: Boolean = false,
    val pending: PendingImport? = null,
    val message: String? = null,
    val messageIsError: Boolean = false,
    val imported: ImportedResult? = null,
) {
    data class PendingImport(
        val dictionaryName: String,
        val sourceName: String,
        val entries: List<DictEntry>,
        val skippedLines: Int,
        val duplicateWords: Int,
        val unsupportedWords: Int,
        val contactCount: Int,
    )

    data class ImportedResult(
        val slug: String,
        val name: String,
        val count: Int,
        val book: String,
        val merged: Int,
        val alreadyPresent: Int,
    )
}

/** 「导入讯飞用户词库」二级页：预览解析结果、确认导入、进入导入词库详情编辑。 */
class XunfeiDictImportViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext

    private val _uiState = MutableStateFlow(XunfeiDictImportUiState())
    val uiState: StateFlow<XunfeiDictImportUiState> = _uiState.asStateFlow()

    fun previewImport(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = null, imported = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { XunfeiDictImporter.preview(context, uri) }
            }
            _uiState.update { state ->
                result.fold(
                    onSuccess = { p ->
                        state.copy(
                            busy = false,
                            pending = XunfeiDictImportUiState.PendingImport(
                                dictionaryName = p.dictionaryName,
                                sourceName = p.sourceName,
                                entries = p.entries,
                                skippedLines = p.skippedLines,
                                duplicateWords = p.duplicateWords,
                                unsupportedWords = p.unsupportedWords,
                                contactCount = p.contactCount,
                            ),
                            message = null,
                            messageIsError = false,
                        )
                    },
                    onFailure = { e ->
                        state.copy(
                            busy = false,
                            pending = null,
                            message = "解析讯飞词库失败：${e.message ?: "未知错误"}",
                            messageIsError = true,
                        )
                    },
                )
            }
        }
    }

    fun cancelImport() {
        _uiState.update { it.copy(pending = null) }
    }

    fun confirmImport() {
        val pending = _uiState.value.pending ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, pending = null, message = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val existing = ImportedDictStore.list(context).map { it.displayName }
                    val name = XunfeiDictImporter.uniqueDisplayName(pending.dictionaryName, existing)
                    val slug = ImportedDictStore.uniqueSlug(context, name)
                    XunfeiDictImporter.importIntoUserDict(context, name, pending.entries, slug)
                }
            }
            _uiState.update { state ->
                result.fold(
                    onSuccess = { dict ->
                        state.copy(
                            busy = false,
                            imported = XunfeiDictImportUiState.ImportedResult(
                                slug = dict.dict.slug,
                                name = dict.dict.displayName,
                                count = dict.dict.count,
                                book = dict.book,
                                merged = dict.merged,
                                alreadyPresent = dict.alreadyPresent,
                            ),
                            message = null,
                            messageIsError = false,
                        )
                    },
                    onFailure = { e ->
                        state.copy(
                            busy = false,
                            message = "导入失败：${e.message ?: "未知错误"}",
                            messageIsError = true,
                        )
                    },
                )
            }
        }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(message = null, messageIsError = false) }
    }

    fun dismissImported() {
        _uiState.update { it.copy(imported = null) }
    }
}
