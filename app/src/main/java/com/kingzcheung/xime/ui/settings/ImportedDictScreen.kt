package com.kingzcheung.xime.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.R
import com.kingzcheung.xime.dictionary.ImportedDictManager
import com.kingzcheung.xime.i18n.tr
import com.kingzcheung.xime.settings.DictEntry
import com.kingzcheung.xime.viewmodel.ImportedDictUiItem
import com.kingzcheung.xime.viewmodel.ImportedDictUiState
import com.kingzcheung.xime.viewmodel.ImportedDictViewModel

/**
 * 「词库管理 → 导入词库」。
 *
 * 一个入口统一导入所有外部词库格式（搜狗 / 百度 / Fcitx5 / 讯飞 / Rime 文本码表），
 * 支持从文件、浏览器、URL 导入；列表里管理挂载方案、启停与删除，点开可查看、搜索、编辑词条。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportedDictContent(
    onBack: () -> Unit,
    initialId: String? = null,
) {
    val viewModel: ImportedDictViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var initialOpenApplied by rememberSaveable(initialId) { mutableStateOf(false) }
    LaunchedEffect(initialId, uiState.isLoading) {
        if (!initialOpenApplied && initialId != null && !uiState.isLoading) {
            initialOpenApplied = true
            viewModel.open(initialId)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.previewFile(uri) }

    var exportId by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val id = exportId
        if (uri != null && id != null) viewModel.exportDict(id, uri)
        exportId = null
    }

    var showMenu by remember { mutableStateOf(false) }
    var pendingRebind by remember { mutableStateOf<ImportedDictUiItem?>(null) }
    var pendingWeb by remember { mutableStateOf(false) }
    var wirelessSchemes by remember { mutableStateOf<List<String>?>(null) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var pendingUrl by remember { mutableStateOf<String?>(null) }

    val opened = uiState.openedId != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (opened) uiState.openedName else tr(R.string.s_daoruciku),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (opened) viewModel.closeOpened() else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr(R.string.s_fanhui))
                    }
                },
                actions = {
                    if (opened) {
                        val allSelected = uiState.filtered.isNotEmpty() &&
                            uiState.filtered.all { inSelected(it, uiState.selectedKeys) }
                        TextButton(onClick = {
                            if (uiState.selecting) viewModel.toggleSelectAll() else viewModel.enterSelecting()
                        }) {
                            Text(
                                when {
                                    !uiState.selecting -> tr(R.string.s_duoxuan)
                                    allSelected -> tr(R.string.s_quxiao)
                                    else -> tr(R.string.s_quanxuan)
                                }
                            )
                        }
                        IconButton(onClick = { showMenu = true }, enabled = !uiState.isWorking) {
                            Icon(Icons.Default.MoreVert, contentDescription = tr(R.string.s_gengduocaozuo))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(tr(R.string.s_tianjia_citiao)) },
                                onClick = {
                                    showMenu = false
                                    viewModel.startAddEntry()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(tr(R.string.s_daochu_wenbenmabiao)) },
                                onClick = {
                                    showMenu = false
                                    exportId = uiState.openedId
                                    exportLauncher.launch((uiState.openedName.ifBlank { "dict" }) + ".txt")
                                },
                            )
                        }
                    } else {
                        IconButton(onClick = { showMenu = true }, enabled = !uiState.isWorking) {
                            Icon(Icons.Default.MoreVert, contentDescription = tr(R.string.s_gengduo))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(tr(R.string.s_daoruciku_congwenjian)) },
                                onClick = {
                                    showMenu = false
                                    importLauncher.launch(arrayOf("*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(tr(R.string.s_liulanqidaoru)) },
                                onClick = {
                                    showMenu = false
                                    pendingWeb = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(tr(R.string.s_daoruciku_congurl)) },
                                onClick = {
                                    showMenu = false
                                    urlInput = ""
                                    showUrlDialog = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = settingsPageContainerColor(),
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (opened) viewModel.startAddEntry() else importLauncher.launch(arrayOf("*/*"))
                },
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = if (opened) tr(R.string.s_tianjia_citiao) else tr(R.string.s_daoruciku_tianjia),
                )
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            if (uiState.isWorking) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
            if (opened) {
                DictDetail(
                    uiState = uiState,
                    onQueryChange = viewModel::setQuery,
                    onToggleSelect = viewModel::toggleSelect,
                    onEdit = viewModel::startEdit,
                    onDeleteSelected = viewModel::deleteSelected,
                    onExitSelecting = viewModel::exitSelecting,
                )
            } else if (uiState.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (uiState.items.isEmpty()) {
                EmptyImportedDict(
                    onImport = { importLauncher.launch(arrayOf("*/*")) },
                    onWebImport = { pendingWeb = true },
                    onUrlImport = {
                        urlInput = ""
                        showUrlDialog = true
                    },
                )
            } else {
                DictList(
                    uiState = uiState,
                    onOpen = viewModel::open,
                    onEnabledChange = viewModel::setEnabled,
                    onRebind = { pendingRebind = it },
                    onDelete = { viewModel.requestDeleteDict(it.id) },
                )
            }
        }
    }

    uiState.message?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMessage,
            confirmButton = { TextButton(onClick = viewModel::dismissMessage) { Text(tr(R.string.s_zhidaole)) } },
            text = { Text(message) },
        )
    }

    uiState.pendingImport?.let { pending ->
        ImportConfirmDialog(
            pending = pending,
            schemeOptions = uiState.schemeOptions,
            onConfirm = viewModel::confirmImport,
            onDismiss = viewModel::cancelImport,
        )
    }

    uiState.pendingDeleteId?.let { id ->
        val name = uiState.items.firstOrNull { it.id == id }?.displayName ?: id
        AlertDialog(
            onDismissRequest = viewModel::cancelDeleteDict,
            title = { Text(tr(R.string.s_daoruciku_shanchu)) },
            text = { Text(tr(R.string.s_daoruciku_shanchu_queren, name)) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDeleteDict) {
                    Text(tr(R.string.s_shanchu), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDeleteDict) { Text(tr(R.string.s_quxiao)) }
            },
        )
    }

    uiState.editing?.let { editing ->
        AlertDialog(
            onDismissRequest = viewModel::cancelEdit,
            title = {
                Text(if (uiState.addingNew) tr(R.string.s_tianjia_citiao) else tr(R.string.s_bianjicitiao))
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = editing.newWord,
                        onValueChange = { viewModel.updateEditing(it, editing.newCode) },
                        label = { Text(tr(R.string.s_ci)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = editing.newCode,
                        onValueChange = { viewModel.updateEditing(editing.newWord, it) },
                        label = { Text(tr(R.string.s_bianma)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (uiState.addingNew) viewModel.commitAddEntry() else viewModel.commitEdit()
                }) { Text(tr(R.string.s_baocun)) }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelEdit) { Text(tr(R.string.s_quxiao)) } },
        )
    }

    pendingRebind?.let { item ->
        SchemePickerDialog(
            options = uiState.schemeOptions,
            initialSelected = item.schemeIds.toSet(),
            onDismiss = { pendingRebind = null },
            onConfirm = { schemeIds ->
                pendingRebind = null
                viewModel.rebind(item, schemeIds)
            },
        )
    }

    if (pendingWeb) {
        SchemePickerDialog(
            options = uiState.schemeOptions,
            initialSelected = emptySet(),
            onDismiss = { pendingWeb = false },
            onConfirm = { schemeIds ->
                pendingWeb = false
                wirelessSchemes = schemeIds
            },
        )
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text(tr(R.string.s_daoruciku_congurl)) },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("URL") },
                    placeholder = { Text("https://example.com/dict.scel") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUrlDialog = false
                        pendingUrl = urlInput.trim()
                    },
                    enabled = urlInput.isNotBlank(),
                ) { Text(tr(R.string.s_queding)) }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) { Text(tr(R.string.s_quxiao)) }
            },
        )
    }

    pendingUrl?.let { url ->
        SchemePickerDialog(
            options = uiState.schemeOptions,
            initialSelected = emptySet(),
            onDismiss = { pendingUrl = null },
            onConfirm = { schemeIds ->
                pendingUrl = null
                viewModel.importFromUrl(url, schemeIds)
            },
        )
    }

    wirelessSchemes?.let { schemeIds ->
        WirelessImportSheet(
            onDismiss = {
                wirelessSchemes = null
                viewModel.load()
            },
            onRefresh = { viewModel.load() },
            lexiconSchemeIds = schemeIds,
        )
    }
}

@Composable
private fun EmptyImportedDict(
    onImport: () -> Unit,
    onWebImport: () -> Unit,
    onUrlImport: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            tr(R.string.s_daoruciku_kong),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            tr(R.string.s_daoruciku_shuoming),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onImport) {
            Text(tr(R.string.s_daoruciku_tianjia))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onWebImport) { Text(tr(R.string.s_liulanqidaoru)) }
            TextButton(onClick = onUrlImport) { Text(tr(R.string.s_daoruciku_congurl)) }
        }
    }
}

@Composable
private fun DictList(
    uiState: ImportedDictUiState,
    onOpen: (String) -> Unit,
    onEnabledChange: (ImportedDictUiItem, Boolean) -> Unit,
    onRebind: (ImportedDictUiItem) -> Unit,
    onDelete: (ImportedDictUiItem) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
    ) {
        item {
            Text(
                text = tr(R.string.s_daoruciku_shuoming),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        items(uiState.items, key = { it.id }) { item ->
            ImportedDictCard(
                item = item,
                busy = uiState.isWorking,
                onOpen = { onOpen(item.id) },
                onEnabledChange = { onEnabledChange(item, it) },
                onRebind = { onRebind(item) },
                onDelete = { onDelete(item) },
            )
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun ImportedDictCard(
    item: ImportedDictUiItem,
    busy: Boolean,
    onOpen: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onRebind: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${item.formatName} · ${item.codeSystem} · " +
                            tr(R.string.s_daoruciku_tiaoshu, item.entryCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = item.enabled,
                    onCheckedChange = onEnabledChange,
                    enabled = !busy && item.schemeIds.isNotEmpty(),
                )
                IconButton(onClick = onDelete, enabled = !busy) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = tr(R.string.s_daoruciku_shanchu))
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tr(
                        R.string.s_daoruciku_guazai,
                        item.schemeNames.joinToString("、").ifEmpty { tr(R.string.s_ciku_weiguazai) },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRebind, enabled = !busy) {
                    Text(tr(R.string.s_daoruciku_genggaifangan))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    item.schemeIds.isEmpty() -> StatusBadge(
                        tr(R.string.s_ciku_weiguazai),
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                    !item.enabled -> StatusBadge(
                        tr(R.string.s_daoruciku_tingyong),
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    item.compiled -> StatusBadge(
                        tr(R.string.s_daoruciku_yibianyi),
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    else -> StatusBadge(
                        tr(R.string.s_daoruciku_weibianyi),
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = content,
        modifier = Modifier
            .background(container, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun DictDetail(
    uiState: ImportedDictUiState,
    onQueryChange: (String) -> Unit,
    onToggleSelect: (DictEntry) -> Unit,
    onEdit: (DictEntry) -> Unit,
    onDeleteSelected: () -> Unit,
    onExitSelecting: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = uiState.query,
            onValueChange = onQueryChange,
            placeholder = { Text(tr(R.string.s_sousuo_citiao_huobianma)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                tr(R.string.s_gong_tiao_ciku, uiState.filtered.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (uiState.selecting) {
                TextButton(onClick = onExitSelecting) { Text(tr(R.string.s_quxiao)) }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.clickable(
                        enabled = uiState.selectedKeys.isNotEmpty(),
                        onClick = onDeleteSelected,
                    ),
                ) {
                    Text(
                        tr(R.string.s_shanchu_xuanzhong_tiao, uiState.selectedKeys.size),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.onError,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(uiState.filtered, key = { it.word + "\u0000" + it.code }) { entry ->
                val selected = inSelected(entry, uiState.selectedKeys)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { if (uiState.selecting) onToggleSelect(entry) else onEdit(entry) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (uiState.selecting) {
                        Checkbox(checked = selected, onCheckedChange = { onToggleSelect(entry) })
                        Spacer(Modifier.width(4.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            entry.word,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            entry.code,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!uiState.selecting) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = tr(R.string.s_bianji),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
private fun ImportConfirmDialog(
    pending: ImportedDictUiState.PendingImport,
    schemeOptions: List<ImportedDictManager.SchemeOption>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val optionIds = schemeOptions.map { it.id }.toSet()
    var selected by remember(pending, optionIds) {
        mutableStateOf(if (optionIds.size == 1) optionIds else emptySet())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.s_daoruciku_tianjia)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(pending.displayName, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${pending.formatName} · ${tr(R.string.s_gong_tiao_ciku, pending.count)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (pending.samples.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    pending.samples.forEach { sample ->
                        Text(
                            sample.word + "　" + sample.code,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    tr(R.string.s_daoruciku_xuanzefangan),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (schemeOptions.isEmpty()) {
                    Text(
                        tr(R.string.s_daoruciku_wukexuan),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    schemeOptions.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selected = if (option.id in selected) selected - option.id else selected + option.id
                            }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = option.id in selected,
                                onCheckedChange = { checked ->
                                    selected = if (checked) selected + option.id else selected - option.id
                                },
                            )
                            Text(option.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected.toList()) }, enabled = selected.isNotEmpty()) {
                Text(tr(R.string.s_daoru))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.s_quxiao)) } },
    )
}

@Composable
private fun SchemePickerDialog(
    options: List<ImportedDictManager.SchemeOption>,
    initialSelected: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    val optionIds = options.map { it.id }.toSet()
    var selected by remember(initialSelected, optionIds) {
        mutableStateOf(initialSelected.intersect(optionIds))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.s_daoruciku_xuanzefangan)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            ) {
                if (options.isEmpty()) {
                    Text(
                        tr(R.string.s_daoruciku_wukexuan),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    options.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (option.id in selected) {
                                        selected - option.id
                                    } else {
                                        selected + option.id
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = option.id in selected,
                                onCheckedChange = { checked ->
                                    selected = if (checked) selected + option.id else selected - option.id
                                },
                            )
                            Text(option.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected.toList()) }, enabled = selected.isNotEmpty()) {
                Text(tr(R.string.s_queding))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.s_quxiao)) } },
    )
}

private fun inSelected(entry: DictEntry, keys: Set<String>): Boolean =
    (entry.word + "\u0000" + entry.code) in keys
