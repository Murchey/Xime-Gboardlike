package com.kingzcheung.xime.rime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** APK 升级后不自动部署用户方案，只由手动部署/首次安装流程触发。 */
class RimeAutoUpgradeDeploymentTest {
    @Test
    fun `版本升级后即使旧部署不完整也不自动部署`() {
        assertFalse(RimeConfigHelper.needsDeploymentOnInit(true, true, 20261223, 20261222))
        assertFalse(RimeConfigHelper.needsDeploymentOnInit(true, false, 20261223, 20261222))
        assertTrue(RimeConfigHelper.isUpgradePending(20261223, 20261222))
    }

    @Test
    fun `未部署或产物不完整且非升级时自动部署`() {
        assertTrue(RimeConfigHelper.needsDeploymentOnInit(false, true, 20261222, 20261222))
        assertTrue(RimeConfigHelper.needsDeploymentOnInit(true, false, 20261222, 20261222))
        assertTrue(RimeConfigHelper.needsDeploymentOnInit(false, true, 20261222, 0))
    }

    @Test
    fun `同版本且部署完整时不重复部署`() {
        assertFalse(RimeConfigHelper.needsDeploymentOnInit(true, true, 20261222, 20261222))
        assertFalse(RimeConfigHelper.needsDeploymentOnInit(true, true, 0, 0))
        assertFalse(RimeConfigHelper.isUpgradePending(20261222, 0))
    }

    @Test
    fun `升级提示只针对已有部署且未确认当前版本的升级`() {
        assertTrue(RedeployPromptPolicy.shouldPrompt(20261223, 20261222, 0))
        assertFalse(RedeployPromptPolicy.shouldPrompt(20261223, 20261223, 0))
        assertFalse(RedeployPromptPolicy.shouldPrompt(20261223, 0, 0))
        assertFalse(RedeployPromptPolicy.shouldPrompt(20261223, 20261222, 20261223))
    }
}
