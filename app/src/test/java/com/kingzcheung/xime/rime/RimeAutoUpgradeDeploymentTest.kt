package com.kingzcheung.xime.rime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 升级后无需用户手动点「重新部署」：初始化必须自动识别版本变化。 */
class RimeAutoUpgradeDeploymentTest {
    @Test
    fun `版本升级后即使旧部署完整也触发自动部署`() {
        assertTrue(RimeConfigHelper.needsDeploymentOnInit(true, true, 20261223, 20261222))
        assertTrue(RimeConfigHelper.needsDeploymentOnInit(true, true, 20261223, 0))
    }

    @Test
    fun `未部署或产物不完整时自动部署`() {
        assertTrue(RimeConfigHelper.needsDeploymentOnInit(false, true, 20261222, 20261222))
        assertTrue(RimeConfigHelper.needsDeploymentOnInit(true, false, 20261222, 20261222))
    }

    @Test
    fun `同版本且部署完整时不重复部署`() {
        assertFalse(RimeConfigHelper.needsDeploymentOnInit(true, true, 20261222, 20261222))
        assertFalse(RimeConfigHelper.needsDeploymentOnInit(true, true, 0, 0))
    }
}
