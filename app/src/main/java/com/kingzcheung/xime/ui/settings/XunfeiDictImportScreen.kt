package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.R
import com.kingzcheung.xime.i18n.tr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.viewmodel.XunfeiDictImportUiState
import com.kingzcheung.xime.viewmodel.XunfeiDictImportViewModel

/** 「导入讯飞用户词库」二级页：明确引导选 `user_dict.txt`，预览后导入，再进入导入词库详情管理。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XunfeiDictImportContent(
    onBack: () -> Unit,
    onOpenImported: (String) -> Unit,
) {
    val viewModel: XunfeiDictImportViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.previewImport(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr(R.string.s_daoru_xunfei_ciku)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr(R.string.s_fanhui))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = settingsPageContainerColor(),
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            tr(R.string.s_xunfei_guide_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr(R.string.s_xunfei_guide_intro),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        XunfeiFileRow(
                            fileName = "user_dict.txt",
                            description = tr(R.string.s_xunfei_file_user_dict_desc),
                            selectable = true,
                        )
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        XunfeiFileRow(
                            fileName = "user_dict_bin.dic",
                            description = tr(R.string.s_xunfei_file_dic_desc),
                            selectable = false,
                        )
                        Spacer(Modifier.height(8.dp))
                        XunfeiFileRow(
                            fileName = "userAss.bin",
                            description = tr(R.string.s_xunfei_file_ass_desc),
                            selectable = false,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            tr(R.string.s_xunfei_guide_tip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                Text(tr(R.string.s_xunfei_steps_title), style = MaterialTheme.typography.titleMedium)
                Text(tr(R.string.s_xunfei_step_preview), style = MaterialTheme.typography.bodyMedium)
                Text(tr(R.string.s_xunfei_step_edit), style = MaterialTheme.typography.bodyMedium)
                Text(tr(R.string.s_xunfei_step_manage), style = MaterialTheme.typography.bodyMedium)
                Text(
                    tr(R.string.s_xunfei_pinyin_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    enabled = !uiState.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(R.string.s_xunfei_select_file))
                }
                Spacer(Modifier.height(16.dp))
            }
            if (uiState.busy) {
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
            }
        }
    }

    uiState.pending?.let { pending ->
        XunfeiImportConfirmDialog(
            pending = pending,
            onConfirm = viewModel::confirmImport,
            onDismiss = viewModel::cancelImport,
        )
    }

    uiState.message?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMessage,
            confirmButton = {
                TextButton(onClick = viewModel::dismissMessage) { Text(tr(R.string.s_zhidaole)) }
            },
            text = {
                Text(
                    message,
                    color = if (uiState.messageIsError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
                )
            },
        )
    }

    uiState.imported?.let { imported ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImported,
            title = { Text(tr(R.string.s_xunfei_imported_title)) },
            text = {
                Column {
                    Text(
                        tr(
                            R.string.s_xunfei_imported_message,
                            imported.name,
                            imported.count,
                            imported.book,
                            imported.merged,
                        ),
                    )
                    if (imported.alreadyPresent > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            tr(R.string.s_xunfei_imported_existing, imported.alreadyPresent),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissImported()
                    onOpenImported(imported.slug)
                }) { Text(tr(R.string.s_xunfei_view_edit)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissImported) { Text(tr(R.string.s_xunfei_continue_import)) }
            },
        )
    }
}

@Composable
private fun XunfeiFileRow(fileName: String, description: String, selectable: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (selectable) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            Text(
                tr(if (selectable) R.string.s_xunfei_pick_this else R.string.s_xunfei_skip_this),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall,
                color = if (selectable) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                fileName,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                color = if (selectable) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun XunfeiImportConfirmDialog(
    pending: XunfeiDictImportUiState.PendingImport,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.s_xunfei_preview_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(pending.dictionaryName, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    tr(R.string.s_xunfei_preview_source, pending.sourceName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Text(tr(R.string.s_xunfei_preview_summary, pending.entries.size), style = MaterialTheme.typography.bodyMedium)
                if (pending.skippedLines > 0 || pending.unsupportedWords > 0) {
                    Text(
                        tr(R.string.s_xunfei_preview_skipped, pending.skippedLines, pending.unsupportedWords),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pending.duplicateWords > 0) {
                    Text(
                        tr(R.string.s_xunfei_preview_duplicates, pending.duplicateWords),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pending.contactCount > 0) {
                    Text(
                        tr(R.string.s_xunfei_preview_contacts, pending.contactCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val samples = pending.entries.take(5)
                if (samples.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(tr(R.string.s_yulan_qian_tiao, samples.size), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(4.dp))
                    samples.forEach { sample ->
                        Text(
                            sample.word + "　" + sample.code,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    tr(R.string.s_xunfei_preview_auto_code),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(tr(R.string.s_daoru)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.s_quxiao)) } },
    )
}
