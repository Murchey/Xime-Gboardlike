package com.kingzcheung.xime.rerank

import android.content.Context
import android.provider.Settings
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.settings.SettingsPreferences

/** 拼音前文排序独立开关：默认关闭，不随个人模型/候选重排启用；debug 全局实验开关保留。 */
object PinyinRankActivation {
    const val DEBUG_KEY = "xime_pinyin_rank_experiment"

    fun isPreferenceEnabled(context: Context): Boolean =
        SettingsPreferences.isPinyinRankEnabled(context)

    fun setPreferenceEnabled(context: Context, enabled: Boolean) {
        SettingsPreferences.setPinyinRankEnabled(context, enabled)
    }

    fun isEnabled(context: Context): Boolean =
        isPreferenceEnabled(context) || (BuildConfig.DEBUG && runCatching {
            Settings.Global.getInt(context.contentResolver, DEBUG_KEY, 0) == 1
        }.getOrDefault(false))
}
