package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.R

import com.kingzcheung.xime.i18n.tr

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingzcheung.xime.settings.ImportKind
import com.kingzcheung.xime.settings.ImportManager
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.declarative.SettingValue
import com.kingzcheung.xime.viewmodel.KeyEffectSettingsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyEffectSettingsContent(
    onBack: () -> Unit
) {
    val viewModel: KeyEffectSettingsViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 声明式设置层：与 SettingsPreferences 共用同一份 SharedPreferences
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importingSound by remember { mutableStateOf(false) }
    var selectedSoundStyle by remember { mutableStateOf(SettingsPreferences.getSoundStyle(context)) }
    var soundListVersion by remember { mutableIntStateOf(0) }
    var styleChipsRefreshKey by remember { mutableIntStateOf(0) }
    val customSounds = remember(soundListVersion) {
        SchemaManager.getSoundsDir(context).listFiles()
            ?.filter { it.isFile && SchemaManager.isSound(it.name) }
            ?.map { it.name }
            ?.sortedBy { it.lowercase() }
            .orEmpty()
    }
    fun useSound(ref: String) {
        SettingsPreferences.setSoundStyle(context, ref)
        selectedSoundStyle = ref
        // 重建声明式音色 chips，避免自定义音色选中后「手机触控音/电脑键盘音」仍显示选中
        styleChipsRefreshKey++
    }
    val soundPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = ImportManager.queryDisplayName(context, uri)
            ?.let { SchemaManager.sanitizeDisplayName(it) }
        if (name == null || !SchemaManager.isSound(name)) {
            Toast.makeText(context, tr(R.string.s_yinxiao_geshibuzhichi), Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        importingSound = true
        scope.launch {
            val result = ImportManager.import(context, uri)
            val message = when (result) {
                is ImportManager.ImportResult.Content -> when {
                    !result.success -> result.message ?: tr(R.string.s_daorushibai)
                    result.kind == ImportKind.SOUND -> tr(R.string.s_yinxiao_daoru_wancheng, name)
                    else -> result.message ?: tr(R.string.s_daoruchenggong)
                }
                is ImportManager.ImportResult.Failed -> tr(R.string.s_daorushibai_2, result.reason)
                is ImportManager.ImportResult.Unsupported -> tr(R.string.s_buzhichidewenjianleixing)
                is ImportManager.ImportResult.Plugin -> tr(R.string.s_daorushibai)
            }
            importingSound = false
            if (result is ImportManager.ImportResult.Content && result.success) {
                soundListVersion++
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    val settingsStore = remember(context) {
        com.kingzcheung.xime.settings.declarative.SharedPreferencesSettingsStore(
            SettingsPreferences.getPrefsPublic(context)
        )
    }

    // 振幅控制是设备能力，参与滑杆可见性；规格随能力变化重建
    val hapticSpecs = androidx.compose.runtime.remember(uiState.hasAmplitudeControl) {
        KeyEffectSettingsSpecs.haptic(uiState.hasAmplitudeControl)
    }

    SettingsPageScaffold(
        title = tr(R.string.s_anjianxiaoguo),
        onBack = onBack,
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = paddingValues,
            verticalArrangement = Arrangement.spacedBy(SettingsDimens.GroupGap)
        ) {
            item {
                SettingsGroup(title = tr(R.string.s_changganqipao), content = {
                    DeclarativeSettingItems(
                        specs = KeyEffectSettingsSpecs.longPressBubble,
                        store = settingsStore,
                        onChange = { spec, value ->
                            if (spec.key == SettingsPreferences.KEY_LONG_PRESS_BUBBLE_DELAY_MS) {
                                viewModel.setLongPressBubbleDelayMs((value as SettingValue.Number).value)
                            }
                        }
                    )
                })
            }

            item {
                SettingsGroup(title = tr(R.string.s_anjianyinxiao), content = {
                    key(styleChipsRefreshKey) {
                        DeclarativeSettingItems(
                            specs = KeyEffectSettingsSpecs.sound,
                            store = settingsStore,
                            onChange = { spec, value ->
                                if (spec.key == SettingsPreferences.KEY_SOUND_STYLE) {
                                    selectedSoundStyle = (value as SettingValue.Text).value
                                }
                            },
                        )
                    }
                    customSounds.forEach { soundName ->
                        val ref = "sounds/$soundName"
                        val selected = selectedSoundStyle == ref
                        SettingsRow(
                            title = soundName,
                            summary = if (selected) tr(R.string.s_dangqianshiyongzhong)
                            else tr(R.string.s_yinxiao_zidingyi_dianji),
                            icon = Icons.TwoTone.GraphicEq,
                            onClick = { useSound(ref) },
                            trailing = {
                                RadioButton(
                                    selected = selected,
                                    onClick = { useSound(ref) },
                                )
                            },
                        )
                    }
                    SettingsItem(
                        icon = Icons.TwoTone.GraphicEq,
                        title = tr(R.string.s_yinxiao_daoru),
                        subtitle = tr(R.string.s_yinxiao_daoru_fu),
                        badgeText = if (importingSound) tr(R.string.s_jinxingzhong) else null,
                        showArrow = true,
                        onClick = {
                            if (!importingSound) {
                                soundPicker.launch(
                                    arrayOf(
                                        "audio/*", "application/ogg", "audio/ogg",
                                        "audio/wav", "audio/x-wav", "audio/mpeg", "*/*",
                                    )
                                )
                            }
                        },
                    )
                })
            }

            item {
                SettingsGroup(title = tr(R.string.s_zhendongfankui), content = {
                    DeclarativeSettingItems(
                        specs = hapticSpecs,
                        store = settingsStore,
                        onChange = { spec, value ->
                            when (spec.key) {
                                SettingsPreferences.KEY_HAPTIC_MODE ->
                                    viewModel.setHapticMode((value as SettingValue.Text).value)
                                SettingsPreferences.KEY_HAPTIC_ON_KEYUP ->
                                    viewModel.setHapticOnKeyUp((value as SettingValue.Flag).value)
                                SettingsPreferences.KEY_VIBRATION_PRESS_DURATION ->
                                    viewModel.setPressDuration((value as SettingValue.Number).value)
                                SettingsPreferences.KEY_VIBRATION_LONG_PRESS_DURATION ->
                                    viewModel.setLongPressDuration((value as SettingValue.Number).value)
                                SettingsPreferences.KEY_VIBRATION_PRESS_AMPLITUDE ->
                                    viewModel.setPressAmplitude((value as SettingValue.Number).value)
                                SettingsPreferences.KEY_VIBRATION_LONG_PRESS_AMPLITUDE ->
                                    viewModel.setLongPressAmplitude((value as SettingValue.Number).value)
                            }
                        }
                    )
                    if (uiState.hapticMode == KeyEffectSettingsSpecs.HAPTIC_ENABLED) {
                        Text(
                            text = tr(R.string.s_dangzidingyishizhanghezhenfuju_2bff0),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                        )
                    }
                })
            }
        }
    }
}
