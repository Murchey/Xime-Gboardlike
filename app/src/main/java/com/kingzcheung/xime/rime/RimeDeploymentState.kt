package com.kingzcheung.xime.rime

import android.content.Context
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 方案部署的后台执行与状态。
 *
 * 引导页选完方案后不该让用户盯着页面等：部署挂在应用级作用域上跑，
 * 用户切屏、退出应用页面都不会取消；编译期间拉起键盘时由键盘显示 loading。
 */
object RimeDeploymentState {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _deploying = MutableStateFlow(false)
    /** true 表示正在编译词库；键盘据此显示 loading 提示。 */
    val deploying: StateFlow<Boolean> = _deploying.asStateFlow()

    /**
     * 启用 [schemaIds] 并部署。已经在部署时不重复启动。
     * [onFinished] 在主线程回调，页面已销毁时不要依赖它做界面操作。
     */
    fun deployAsync(
        context: Context,
        schemaIds: List<String>,
        onFinished: (Boolean) -> Unit = {},
    ) {
        if (_deploying.value) return
        _deploying.value = true
        val appContext = context.applicationContext
        scope.launch {
            val ok = runCatching {
                SchemaManager.setEnabledSchemas(appContext, schemaIds)
                SettingsPreferences.setCurrentSchema(appContext, schemaIds.last())
                RimeConfigHelper.deployInstalledSchema(appContext)
            }.getOrDefault(false)
            _deploying.value = false
            withContext(Dispatchers.Main) { onFinished(ok) }
        }
    }
}
