package com.kingzcheung.xime.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.FileDownload
import androidx.compose.material.icons.twotone.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.i18n.tr
import com.kingzcheung.xime.personalngram.PersonalNgramImportResult
import com.kingzcheung.xime.personalngram.PersonalNgramPreferences
import com.kingzcheung.xime.personalngram.PersonalNgramRepository
import com.kingzcheung.xime.personalngram.PersonalNgramScheduler
import com.kingzcheung.xime.personalngram.PersonalNgramTrainResult
import com.kingzcheung.xime.personalngram.PersonalNgramTrainer
import com.kingzcheung.xime.personalngram.PersonalNgramTrigger
import com.kingzcheung.xime.settings.GramImporter
import com.kingzcheung.xime.settings.UserDictIoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 语法模型页的“个人 N-gram 微调”区：旧 .gram 不动，只训练个人重排层。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonalNgramSettingsSection(
    onModelChanged: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshKey by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(PersonalNgramRepository.status(context)) }
    var training by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showUserDictPicker by remember { mutableStateOf(false) }
    var availableDicts by remember { mutableStateOf<List<UserDictIoManager.UserDict>>(emptyList()) }
    var pickingDicts by remember { mutableStateOf<Set<String>>(emptySet()) }
    val timeFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    val importModelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    PersonalNgramTrainer.import(context, uri)
                }
                importing = false
                val message = when (result) {
                    is PersonalNgramImportResult.Success -> tr(
                        R.string.s_personal_ngram_import_success,
                        GramImporter.formatSize(result.modelBytes),
                        result.sentences,
                        result.chars,
                    )
                    is PersonalNgramImportResult.Failed -> tr(R.string.s_personal_ngram_import_failed, result.message)
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                refreshKey++
            }
        }
    }
    val exportModelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    PersonalNgramRepository.exportModel(context, uri)
                }
                val message = result.fold(
                    onSuccess = { bytes -> tr(R.string.s_personal_ngram_export_success, GramImporter.formatSize(bytes)) },
                    onFailure = { error -> tr(R.string.s_personal_ngram_export_failed, error.message ?: "") },
                )
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(refreshKey) {
        status = withContext(Dispatchers.IO) { PersonalNgramRepository.status(context) }
        onModelChanged(status.modelBytes)
    }

    fun hourMinute(hour: Int, minute: Int): String = String.format(Locale.US, "%02d:%02d", hour, minute)

    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
        Text(
            text = tr(R.string.s_personal_ngram_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = tr(R.string.s_personal_ngram_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (status.modelExists) {
                val timeText = if (status.lastTrainAt > 0L) timeFormat.format(Date(status.lastTrainAt)) else "-"
                val triggerText = PersonalNgramTrigger.fromWire(status.lastTrigger)?.displayName ?: "-"
                tr(R.string.s_personal_ngram_model_ready, timeText, triggerText)
            } else {
                tr(R.string.s_personal_ngram_model_none)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !training && !importing) {
                    scope.launch {
                        val loaded = withContext(Dispatchers.IO) { UserDictIoManager.list(context) }
                        availableDicts = loaded
                        val names = loaded.map { it.name }.toSet()
                        pickingDicts = status.selectedUserDicts.filter { it in names }.toSet()
                        showUserDictPicker = true
                    }
                }
                .padding(vertical = 8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tr(R.string.s_personal_ngram_user_dict),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = tr(R.string.s_personal_ngram_user_dict_pick),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = if (status.selectedUserDicts.isEmpty()) {
                    tr(R.string.s_personal_ngram_user_dict_none)
                } else {
                    tr(R.string.s_personal_ngram_user_dict_selected, status.selectedUserDicts.joinToString("、"))
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (status.selectedUserDicts.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tr(R.string.s_personal_ngram_rerank),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = status.rerankEnabled,
                onCheckedChange = { enabled ->
                    if (enabled && !PersonalNgramRepository.hasModel(context)) {
                        Toast.makeText(context, tr(R.string.s_personal_ngram_rerank_need_model), Toast.LENGTH_SHORT).show()
                    } else {
                        PersonalNgramPreferences.setRerankEnabled(context, enabled)
                    }
                    refreshKey++
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (training || importing) return@Button
                training = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        PersonalNgramTrainer.train(context, PersonalNgramTrigger.MANUAL)
                    }
                    training = false
                    val message = when (result) {
                        is PersonalNgramTrainResult.Success ->
                            tr(R.string.s_personal_ngram_train_success, result.sentences, result.chars)
                        is PersonalNgramTrainResult.InsufficientData ->
                            tr(R.string.s_personal_ngram_insufficient, result.chars, result.required)
                        is PersonalNgramTrainResult.Failed ->
                            tr(R.string.s_personal_ngram_train_failed, result.message)
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    refreshKey++
                }
            },
            enabled = !training && !importing,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (training) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(tr(if (training) R.string.s_personal_ngram_training else R.string.s_personal_ngram_train))
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                if (!training && !importing) {
                    importModelLauncher.launch(arrayOf("*/*"))
                }
            },
            enabled = !training && !importing,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.TwoTone.FileUpload,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(tr(R.string.s_personal_ngram_import))
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                if (!training && !importing && status.modelExists) {
                    exportModelLauncher.launch(PERSONAL_MODEL_EXPORT_FILE_NAME)
                }
            },
            enabled = status.modelExists && !training && !importing,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.TwoTone.FileDownload,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(tr(R.string.s_personal_ngram_export))
        }

        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tr(R.string.s_personal_ngram_schedule),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = status.scheduleEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        PersonalNgramScheduler.enable(context, status.scheduleHour, status.scheduleMinute)
                        Toast.makeText(
                            context,
                            tr(R.string.s_personal_ngram_schedule_saved, hourMinute(status.scheduleHour, status.scheduleMinute)),
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        PersonalNgramScheduler.disable(context)
                        Toast.makeText(context, tr(R.string.s_personal_ngram_schedule_off), Toast.LENGTH_SHORT).show()
                    }
                    refreshKey++
                },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showTimePicker = true }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr(R.string.s_personal_ngram_schedule_time, hourMinute(status.scheduleHour, status.scheduleMinute)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = tr(R.string.s_personal_ngram_schedule_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        PersonalNgramScheduler.disable(context)
                        PersonalNgramPreferences.setRerankEnabled(context, false)
                        PersonalNgramRepository.clearData(context)
                    }
                    Toast.makeText(context, tr(R.string.s_personal_ngram_cleared), Toast.LENGTH_SHORT).show()
                    refreshKey++
                }
            },
            enabled = !training && !importing,
        ) {
            Text(tr(R.string.s_personal_ngram_clear))
        }
    }

    if (showUserDictPicker) {
        AlertDialog(
            onDismissRequest = { showUserDictPicker = false },
            title = { Text(tr(R.string.s_personal_ngram_user_dict_dialog_title)) },
            text = {
                Column {
                    Text(
                        text = tr(R.string.s_personal_ngram_user_dict_dialog_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (availableDicts.isEmpty()) {
                        Text(
                            text = tr(R.string.s_personal_ngram_user_dict_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 340.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            availableDicts.forEach { dict ->
                                val checked = dict.name in pickingDicts
                                val toggle = {
                                    pickingDicts = if (checked) pickingDicts - dict.name else pickingDicts + dict.name
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { toggle() }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = checked, onCheckedChange = { toggle() })
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 8.dp),
                                    ) {
                                        Text(dict.name, style = MaterialTheme.typography.bodyLarge)
                                        val modified = if (dict.lastModified > 0L) timeFormat.format(Date(dict.lastModified)) else "-"
                                        Text(
                                            text = tr(R.string.s_personal_ngram_user_dict_modified, modified),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val selected = pickingDicts.toList()
                    PersonalNgramPreferences.setSelectedUserDicts(context, selected)
                    showUserDictPicker = false
                    val message = if (selected.isEmpty()) {
                        tr(R.string.s_personal_ngram_user_dict_cleared)
                    } else {
                        tr(R.string.s_personal_ngram_user_dict_saved, selected.size)
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    refreshKey++
                }) {
                    Text(tr(R.string.s_queding))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUserDictPicker = false }) {
                    Text(tr(R.string.action_cancel))
                }
            },
        )
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = status.scheduleHour,
            initialMinute = status.scheduleMinute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text(tr(R.string.s_personal_ngram_time_dialog_title)) },
            text = { TimePicker(state = timeState, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    val hour = timeState.hour
                    val minute = timeState.minute
                    showTimePicker = false
                    PersonalNgramPreferences.setSchedule(context, status.scheduleEnabled, hour, minute)
                    if (status.scheduleEnabled) PersonalNgramScheduler.scheduleNext(context)
                    refreshKey++
                }) {
                    Text(tr(R.string.s_queding))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text(tr(R.string.action_cancel))
                }
            },
        )
    }
}

private const val PERSONAL_MODEL_EXPORT_FILE_NAME = "xime-personal-ngram-model.json"
