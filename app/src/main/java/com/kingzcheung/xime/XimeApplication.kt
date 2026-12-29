package com.kingzcheung.xime

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.kingzcheung.xime.correction.CorrectionPriors
import com.kingzcheung.xime.correction.KeyTapLogger
import com.kingzcheung.xime.glide.GlideTraceRecorder
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.plugin.PluginConfigStoreImpl
import com.kingzcheung.xime.util.FileLogger
import com.kingzcheung.xime.plugin.core.runtime.PluginManager
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.model.ModelRuntime
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.settings.FontPreferences
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SchemaManifestManager
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class XimeApplication : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            // Coil 2 需显式注册 SvgDecoder，候选栏自定义图标/插件图标等外置 SVG 才能解码
            .components { add(coil.decode.SvgDecoder.Factory()) }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(16 * 1024 * 1024)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_cache"))
                    .maxSizeBytes(32L * 1024 * 1024)
                    .build()
            }
            .build()
    }
    
    companion object {
        private const val TAG = "XimeApplication"

        /** 进程级实例：供 [com.kingzcheung.xime.i18n.UiText] 在未显式初始化时兜底取词。 */
        @Volatile
        internal var instance: XimeApplication? = null
            private set

        /**
         * 该进程是否有权预初始化 Rime 引擎：只有主进程能碰 userdb。
         *
         * `:inference` / `:asr` 等子进程同样会走 onCreate，子进程抢不到主进程持有的
         * LevelDB 锁，librime 随即 RepairDB 把正在写的 log 归档进 lost/，自造词与调频
         * 每次重启都丢（upstream: 137427c7）。
         */
        internal fun shouldPreInitializeRime(processName: String?, packageName: String): Boolean =
            processName == packageName
    }
    
    private val applicationScope = CoroutineScope(Dispatchers.IO)
    
    override fun onCreate() {
        super.onCreate()
        instance = this
        if (shouldPreInitializeRime(Application.getProcessName(), packageName)) {
            applicationScope.launch { com.kingzcheung.xime.settings.AppUpdateDownloader.cleanInstalledCachedApks(this@XimeApplication) }
        }
        com.kingzcheung.xime.i18n.UiText.init(
            com.kingzcheung.xime.settings.AppLocale.wrap(this)
        )
        // 系统语言/区域变化时刷新全局取词 Context（界面由 Activity/IME 自行重建）
        registerComponentCallbacks(object : android.content.ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
                com.kingzcheung.xime.i18n.UiText.init(
                    com.kingzcheung.xime.settings.AppLocale.wrap(this@XimeApplication)
                )
            }

            override fun onLowMemory() = Unit
        })

        // 安装/升级后一次性关掉滑动输入（版本号标记，只跑一次）
        SettingsPreferences.applyGlideDefaultsIfNeeded(this)
        // ONNX → MNN：MNN 读不了 *.onnx，升级后清掉旧权重（每次版本变化只扫一次）
        applicationScope.launch {
            runCatching { com.kingzcheung.xime.model.ObsoleteModelMigration.runIfNeeded(this@XimeApplication) }
        }
        // 按键形状 / 视觉样式 / 玻璃效果：启动时先落到 Compose 状态，键盘首帧就用对的材质
        com.kingzcheung.xime.ui.theme.GlassEffect.enabled = SettingsPreferences.isGlassEffectEnabled(this)
        // 同一开关两处存储：启动时把材质参数里的 enabled 对齐，避免"背板已透出但键面不生效"这类撕裂
        com.kingzcheung.xime.settings.FrostedGlassPreferences.writeEnabled(
            this,
            com.kingzcheung.xime.ui.theme.GlassEffect.enabled,
        )
        com.kingzcheung.xime.ui.theme.KeyboardTopStyles.current = SettingsPreferences.getKeyboardTopStyle(this)
        FileLogger.init(this)
        KeyTapLogger.init(this)
        KeyTapLogger.enabled = SettingsPreferences.isKeyTapLogEnabled(this)
        GlideTraceRecorder.init(this)
        GlideTraceRecorder.enabled = SettingsPreferences.isGlideTraceEnabled(this)
        // FUTO 滑动编码器预热：失败只记日志，不阻塞启动；真正使用前还会再确认
        applicationScope.launch {
            runCatching {
                com.kingzcheung.xime.glide.neural.FutoSwipeEncoder.ensureInitialized(this@XimeApplication)
            }
        }
        // 邻键误触纠错（librime 插件版）：初始化先验推送器
        CorrectionPriors.init(this)
        CorrectionPriors.enabled = SettingsPreferences.isCorrectorEnabled(this)
        // 英文首字母自动大写的运行时开关（会话创建/方案切换时由 RimeEngine 同步为 option）
        com.kingzcheung.xime.rime.EnglishAutoCapState.enabled =
            SettingsPreferences.isEnglishAutoCapitalizeEnabled(this)
        // 引擎选择也要在冷启动恢复：此前只有进入设置页才会写入运行时，重启后总是回落到原版
        CorrectionPriors.engine = SettingsPreferences.getCorrectionEngine(this)
        // 启动自检：确认生效 schema 里挂上了 correction_translator（写文件日志）
        if (CorrectionPriors.enabled) {
            Thread {
                runCatching { Thread.sleep(4000) }
                runCatching { CorrectionPriors.selfCheck(SettingsPreferences.getCurrentSchema(this)) }
            }.start()
        }
        AppFonts.initialize(this)
        FontPreferences.migrateLegacyBuiltin(this)
        applicationScope.launch {
            runCatching { SchemaManifestManager.migrateLegacySchemas(this@XimeApplication) }
        }
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                FileLogger.e("CrashHandler", "Uncaught exception on thread: ${thread.name}", throwable)
                FileLogger.flushNow()
            } catch (_: Exception) {
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }

        val isDebug = BuildConfig.DEBUG
        if (isDebug) {
            // 插件 console 日志落盘（xipm dev/logs 轮询回显，规避 ROM 后台日志限流）
            com.kingzcheung.xime.plugin.PluginDevConsoleFileSink.install(this)
        }
        PluginManager.configStoreFactory =
            PluginManager.PluginConfigStoreFactory { app, pluginId ->
                PluginConfigStoreImpl(app, pluginId)
            }
        PluginManager.wsHostApiFactory = { pluginId ->
            com.kingzcheung.xime.plugin.ws.WsHostApiImpl(this, pluginId)
        }
        // 大文件句柄仓库（流式上传/下载用）：与 http 能力共享同一实例，
        // backup.push 登记的备份包句柄才能被 host.http.upload 解析到。
        val blobStore = com.kingzcheung.xime.plugin.http.PluginBlobStore(
            File(cacheDir, "plugin-blobs")
        )
        PluginManager.blobStoreFactory = { blobStore }
        PluginManager.httpHostApiFactory = { pluginId ->
            com.kingzcheung.xime.plugin.http.HttpHostApiImpl(this, pluginId, blobStore)
        }
        PluginManager.sseHostApiFactory = { pluginId ->
            com.kingzcheung.xime.plugin.http.SseHostApiImpl(this, pluginId)
        }
        PluginManager.cryptoHostApiFactory = {
            com.kingzcheung.xime.plugin.crypto.CryptoHostApiImpl()
        }
        PluginManager.quickSendHostApiFactory = { _ ->
            com.kingzcheung.xime.plugin.QuickSendHostApiImpl(this)
        }
        PluginManager.clipboardHostApiFactory = { _ ->
            com.kingzcheung.xime.plugin.ClipboardHostApiImpl(this)
        }
        com.kingzcheung.xime.plugin.core.security.PluginErrorLog.initialize(
            com.kingzcheung.xime.plugin.FilePluginErrorStore(
                File(filesDir, "logs/plugins/errors.jsonl")
            )
        )
        PluginManager.initialize(this) {
            if (isDebug) {
                PluginManager.installPluginsFromAssetsForDebug("plugins")
            }
            
            PluginManager.loadEnabledPlugins()
        }
        
        ExtensionManager.initialize(this)

        // 从 xime.yaml 加载配色方案
        KeyboardThemes.initFromConfig(this)

        // 从 xime.yaml 的 style 读取默认主题和显示模式
        // color_scheme 可指定 dynamic（Material You 动态配色，仅 Android 12+，
        // 低版本 getThemeById 自动回退到内置配色）
        SettingsPreferences.defaultKeyboardTheme = KeysConfigHelper.loadThemeIdForMode(this, isDark = false)
        SettingsPreferences.defaultDarkKeyboardTheme = KeysConfigHelper.loadThemeIdForMode(this, isDark = true)
        SettingsPreferences.defaultDarkMode = KeysConfigHelper.loadDefaultDarkMode(this)
        // 旧内置主题（如 lavender_purple）被替换后，已保存的选择回退到新默认主题
        KeyboardThemes.normalizeThemeSelection(this)

        // 初始化模型运行时（内存管理 + 生命周期）
        ModelRuntime.attach(this)

        // 键盘 YAML 解析在主线程同步执行会阻塞 200~400ms：启动后立刻在 IO 线程预热，
        // 与 Service 创建并行；IME 侧首次取配置时若已就绪可直接复用，减少主线程等待。
        if (!com.kingzcheung.xime.settings.KeysConfigHelper.isConfigLoaded()) {
            applicationScope.launch(Dispatchers.IO) {
                runCatching {
                    com.kingzcheung.xime.settings.KeysConfigHelper.loadConfig(this@XimeApplication)
                    com.kingzcheung.xime.settings.KeysConfigHelper.markConfigLoaded()
                }.onFailure {
                    com.kingzcheung.xime.util.FileLogger.w("XimeApplication", "preload keys config failed", it)
                }
            }
        }

        preInitializeRimeEngine()
    }
    
    private fun preInitializeRimeEngine() {
        if (!shouldPreInitializeRime(getProcessName(), packageName)) {
            return
        }
        if (RimeEngine.isInitialized()) {
            return
        }
        
        applicationScope.launch {
            try {
                // 恢复每日个人 N-gram 微调闹钟（应用升级/进程重启后幂等重排）。
                com.kingzcheung.xime.personalngram.PersonalNgramScheduler.rescheduleIfNeeded(this@XimeApplication)
                com.kingzcheung.xime.personalngram.PersonalNgramRepository.purgeLegacyCollectedCorpus(this@XimeApplication)
                // 旧版本切换数据目录后会留下整份私有副本（实测 69MB），链接有效时已无用途
                com.kingzcheung.xime.settings.RimeStorage.cleanupDefaultBackups(this@XimeApplication)
                val (userDataDir, sharedDataDir) = RimeConfigHelper.initializeRimeDataAsync(this@XimeApplication)
                val engine = RimeEngine.getInstance()
                engine.initialize(userDataDir, sharedDataDir)

                // 随包资源（旧版语法模型 + 手写模型）按版本覆盖：升级 APK 后新资产自动生效，
                // 用户自己导入过的文件不覆盖；沿用旧版 gram，神经重排仍默认关闭。
                com.kingzcheung.xime.settings.BundledResources.install(this@XimeApplication)
                // 实验候选重排：仅在功能启用且槽位文件齐全时后台加载 MNN，不阻塞首帧。
                com.kingzcheung.xime.rerank.CandidateRerankModelSlot.warmUpAsync(this@XimeApplication)
                // 老版本只写了 2 个 key：升级后补齐全部调参（幂等，仅版本变化时写）
                com.kingzcheung.xime.settings.GramActivation.ensureProfileMigrated(this@XimeApplication)

                // 仅首次安装时后台准备词库；APK 升级不再自动重部署用户方案，改由升级提示引导手动部署。
                if (!RimeConfigHelper.isUpgradePending(this@XimeApplication)) {
                    RimeConfigHelper.ensureDeployment(this@XimeApplication)
                }

            } catch (e: Exception) {
                Log.e(TAG, "Failed to pre-initialize Rime engine", e)
            }
        }
    }
}
