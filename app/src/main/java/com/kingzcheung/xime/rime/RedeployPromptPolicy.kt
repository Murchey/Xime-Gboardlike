package com.kingzcheung.xime.rime

import android.content.Context
import com.kingzcheung.xime.settings.SettingsPreferences

/** 升级提示策略：只对已有部署记录且版本变化的用户提示一次，由用户自行触发重新部署。 */
internal object RedeployPromptPolicy {
    fun shouldPrompt(currentVersion: Int, deployedVersion: Int, acknowledgedVersion: Int): Boolean =
        currentVersion > 0 && deployedVersion > 0 && deployedVersion != currentVersion &&
            acknowledgedVersion != currentVersion

    fun shouldPrompt(context: Context): Boolean = shouldPrompt(
        RimeConfigHelper.appVersionCode(context),
        SettingsPreferences.getDeployedVersionCode(context),
        SettingsPreferences.getUpgradeRedeployNoticeShownVersion(context),
    )

    fun acknowledge(context: Context) {
        val version = RimeConfigHelper.appVersionCode(context)
        if (version > 0) SettingsPreferences.setUpgradeRedeployNoticeShownVersion(context, version)
    }
}
