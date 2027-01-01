package com.kingzcheung.xime.rime

import com.kingzcheung.xime.util.FileLogger
import android.content.Context
import android.util.Log
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.settings.BuiltinPackages
import com.kingzcheung.xime.settings.CompressedAssets
import com.kingzcheung.xime.settings.GridSchemaGenerator
import com.kingzcheung.xime.settings.GridSchemaInstaller
import com.kingzcheung.xime.settings.BuiltinSeedState
import com.kingzcheung.xime.settings.PersonalDictManager
import com.kingzcheung.xime.settings.SchemaConfigHelper
import com.kingzcheung.xime.settings.RimeSharedFiles
import com.kingzcheung.xime.settings.SchemaManifestManager
import com.kingzcheung.xime.settings.MarketVersionStore
import com.kingzcheung.xime.settings.RimeDependencyResolver
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.SharedPresetOverrides
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object RimeConfigHelper {
    private const val TAG = "RimeConfigHelper"
    private const val ASSETS_RIME_DIR = "rime"
    /** 内置 OpenCC 简繁转换数据目录（相对 assets）。 */
    private const val ASSETS_OPENCC_DIR = "rime/opencc"
    /** librime 查找 OpenCC 配置的目录名（相对 rime 数据目录）。 */
    private const val RIME_OPENCC_DIR = "opencc"

    /** OpenCC 数据里需要落盘的扩展名：转换配置(json) + 词典(txt/ocd2)。 */
    private val OPENCC_ASSET_EXTS = setOf("json", "txt", "ocd2")


    /** app 固定的 default.custom.yaml 模板（assets 根，与 xime.yaml 并列，不随 submodule 分发）。 */
    private const val ASSETS_DEFAULT_CUSTOM = "default.custom.yaml"
    private const val BUFFER_SIZE = 8192

    /** 市场索引中随 app 发布的内置默认方案集条目 id（见 rimes/index.yaml 的 `builtin`）。 */
    private const val BUILTIN_MARKET_ID = "builtin"
    /** 随 app 发布的默认方案集版本：对应 kingzcheung/rime-wubi 官方 2.2.2 标签。 */
    internal const val BUILTIN_PACKAGE_VERSION = "2.2.2"

    /** 部署互斥：Application 预初始化与输入法服务初始化可能并发触发部署，串行化避免重复/并发全量编译。 */
    private val deploymentLock = Any()
    
    /** 默认用户词库名：没有显式选择时所有方案共用这一本（沿用 rime_ice，保留全拼已积累的词）。 */
    internal const val UNIFIED_USER_DICT_NAME = "rime_ice"

    /**
     * 把「当前记录词库」补丁写进一份 custom.yaml 文本。
     *
     * - 已有 translator/user_dict 且值相同：返回 null（无需改动）；
     * - 已有但值不同：就地替换（切换记录词库）；
     * - 没有：追加到 patch 块末尾（没有 patch 块就新建）。
     */
    internal fun applyUnifiedUserDictPatch(text: String, name: String): String? {
        val keyRegex = Regex("""(?m)^(\s*"?translator/user_dict"?\s*:\s*)([^\s#]+)""")
        val found = keyRegex.find(text)
        if (found != null) {
            if (found.groupValues[2] == name) return null
            return text.substring(0, found.range.first) +
                found.groupValues[1] + name +
                text.substring(found.range.last + 1)
        }
        val patchLine = "  \"translator/user_dict\": " + name
        if (text.isBlank()) return "patch:\n" + patchLine + "\n"
        val lines = text.lines().toMutableList()
        if (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.lastIndex)
        val patchIdx = lines.indexOfFirst { it.trimEnd() == "patch:" }
        if (patchIdx < 0) {
            lines += ""
            lines += "patch:"
            lines += patchLine
        } else {
            var end = patchIdx + 1
            var i = patchIdx + 1
            while (i < lines.size) {
                val line = lines[i]
                if (line.isBlank()) { i++; continue }
                if (line.startsWith(" ") || line.startsWith("\t")) { end = i + 1; i++; continue }
                break
            }
            lines.add(end, patchLine)
        }
        return lines.joinToString("\n") + "\n"
    }

    /**
     * 把指定词库写成所有方案的 translator/user_dict（**所有** disk 上的方案，含未启用的）。
     *
     * 返回实际改动的方案文件数；调用方据此决定是否重置部署 hash。
     */
    internal fun unifyUserDictTo(context: Context, name: String): Int {
        val rimeDir = SchemaManager.getRimeDir(context)
        val schemas = rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") } ?: return 0
        var changed = 0
        for (schemaFile in schemas) {
            val id = schemaFile.name.removeSuffix(".schema.yaml")
            val custom = File(rimeDir, id + ".custom.yaml")
            val text = if (custom.isFile) runCatching { custom.readText() }.getOrDefault("") else ""
            val updated = applyUnifiedUserDictPatch(text, name) ?: continue
            runCatching {
                custom.parentFile?.mkdirs()
                custom.writeText(updated)
                changed++
            }.onFailure { FileLogger.w(TAG, "unify user dict patch failed for " + id + ": " + it.message) }
        }
        if (changed > 0) FileLogger.i(TAG, "unified user dict -> " + name + ": " + changed + " schema(s)")
        return changed
    }

    private val initDataMutex = Mutex()

    // Application 预初始化与 IME 服务会并发调用本方法：串行化避免两边同时改写
    // 方案/默认配置，导致部署 hash 竞态失配、连带触发重复部署。
    suspend fun initializeRimeDataAsync(context: Context): Pair<String, String> =
        initDataMutex.withLock {
        val rimeDir = SchemaManager.getRimeDir(context)
        
        // 迁移旧目录结构 (rime/shared/ + rime/user/) → 单一 rime/ 目录
        migrateOldStructure(context, rimeDir)
        
        // 迁移旧版 market 目录（rime/market/ → market/）
        migrateOldMarketDir(context)
        
        if (!rimeDir.exists()) {
            rimeDir.mkdirs()
        }
        
        copyAssetsToRimeDir(context, rimeDir)
        // 运行时派生的合并键方案（{base}_14jian…）：被旧版本清理掉时在这里补回来
        runCatching { GridSchemaInstaller.migrateLegacySchemas(context) }
            .onFailure { Log.w(TAG, "migrate legacy grid schemas failed", it) }
        runCatching { GridSchemaInstaller.restoreInstalled(context) }
            .onFailure { Log.w(TAG, "restore derived grid schemas failed", it) }
        // 首次安装/升级后补建内置包的 per-package 清单
        SchemaManifestManager.refreshBuiltinManifest(context)
        // 清理已安装方案的源包（历史版本安装后遗留的 market/*.zip，实测单包可达 40MB+）
        SchemaManager.cleanupInstalledArchives(context)
        // F1: assets 会用内置 default.yaml 覆盖，这里把启用方案重新写回 schema_list
        SchemaManager.applyEnabledSchemasToDefaultYaml(context)
        // 为所有启用方案打个人词库补丁
        PersonalDictManager.ensureSchemaPacks(context)
        // 方案包自带的 custom/ 补丁补到根目录（否则简拼等 speller 规则不生效）
        SchemaManager.seedCustomPatches(context)
        // 方案引用了不存在的语法模型时，librime 会在 octagram 初始化阶段卡死
        // （表现为加载方案后闪退/无响应，随后所有按键"吞拼音"）。部署前先自愈。
        // 注意顺序：必须在 assets 覆盖/补建之后再执行，否则会把自己写的补丁冲掉。
        neutraliseMissingGrammars(context)
        // 内置方案自动适配所选字形，第三方方案仅在实验开关开启时写入。
        TraditionalVariantManager.syncAll(context)
        // 不再在初始化阶段删 build：build 是否重建统一由 ensureDeployment()
        // 按增量优先策略决定，避免配置变化即全量重编译（60MB 词库持锁 30s+）。

        Pair(rimeDir.absolutePath, rimeDir.absolutePath)
        }

    /**
     * 统一部署入口（进程内互斥）：
     * - 部署 hash 一致 → build 已是最新，对齐 deploymentDone 标记，跳过编译；
     * - hash 缺失/不一致 → 优先增量维护（librime 按文件时间戳只编译变更），
     *   仅当 build 缺失/为空或增量失败时才清空全量编译。
     *
     * 必须由调用方保证 engine 已 initialize（deploy() 未初始化时返回 false）。
     * 该入口被 Application 预初始化与输入法服务共享，配合 deploymentLock
     * 避免两者并发触发两次全量编译。
     */
    fun ensureDeployment(context: Context, alwaysMaintain: Boolean = false): Boolean {
        synchronized(deploymentLock) {
            TraditionalVariantManager.syncAll(context)
            // 外部编辑器保存 YAML 可能写入 UTF-8 BOM，librime 不跳过 BOM，
            // 整份配置会解析失败（部署后无产物、打字无候选），部署前统一清掉。
            val bomFixed = stripBomFromUserYaml(File(context.filesDir, "rime"))
            if (bomFixed > 0) {
                FileLogger.w(TAG, "Stripped UTF-8 BOM from $bomFixed yaml file(s) before deploy")
            }
            // 解析不出 schema_id 的方案文件必定编译不出产物，提前记日志便于排查
            // 「导入的方案不可用」；不阻断部署，避免误伤语法特殊但可用的方案。
            val broken = SchemaManager.findBrokenSchemaFiles(File(context.filesDir, "rime"))
            if (broken.isNotEmpty()) {
                FileLogger.w(TAG, "Unparsable schema file(s): " + broken.joinToString())
            }
            val appVersion = appVersionCode(context)
            // 刚补回基础文件：旧 hash 与产物已不可信，强制重编
            if (ensureBuiltinBaseFiles(context) > 0) SettingsPreferences.setDeploymentHash(context, "")
            // assets 补建可能把用户 schema 覆盖回内置版本，这里再自愈一次才算真正生效
            val healed = neutraliseMissingGrammars(context)
            if (healed > 0) SettingsPreferences.setDeploymentHash(context, "")
            // 用户词库统一记录为一本：给每个已启用方案补 translator/user_dict（已有配置不动）
            val activeBook = SettingsPreferences.getUserDictActive(context)
            if (unifyUserDictTo(context, activeBook) > 0) SettingsPreferences.setDeploymentHash(context, "")
            // 全局模型可能早于这些方案启用；补齐配置后再计算 hash，不能因旧版本标记跳过。
            val gramFailures = com.kingzcheung.xime.settings.GramActivation.syncConfigured(context)
            if (gramFailures > 0) FileLogger.w(TAG, "Grammar patch sync failed for $gramFailures schema(s)")
            // 导入词库挂载块按清单重建（修复坏档/升级格式后恢复 packs），再算部署 hash。
            runCatching {
                runBlocking { com.kingzcheung.xime.dictionary.ImportedDictManager.reconcileBeforeDeploy(context) }
            }.onFailure { FileLogger.w(TAG, "reconcile imported lexicon blocks failed: ${it.message}") }
            val currentHash = computeDeploymentHash(context)
            // 产物也要齐全才算部署完成：只看 hash 会把「部分方案没编译出来」当成已部署永久跳过
            val missingBefore = missingDeploymentArtifacts(context)
            if (!alwaysMaintain &&
                currentHash.isNotEmpty() &&
                currentHash == SettingsPreferences.getDeploymentHash(context) &&
                missingBefore.isEmpty()
            ) {
                SettingsPreferences.setDeploymentDone(context, true)
                // 老版本升级上来的用户 build 里可能残留未启用方案的产物，这里补一次清理
                pruneUnusedSchemaArtifacts(context)
                if (appVersion > 0) SettingsPreferences.setDeployedVersionCode(context, appVersion)
                return true
            }
            if (missingBefore.isNotEmpty()) {
                FileLogger.w(TAG, "Missing build artifacts for enabled schemas: " + missingBefore.joinToString())
            }
            Log.i(TAG, "Deployment hash mismatch or missing")
            val buildDir = File(context.filesDir, "rime/build")
            val buildExists = buildDir.exists() && buildDir.listFiles()?.isNotEmpty() == true
            val engine = RimeEngine.getInstance()
            val deployed: Boolean
            if (buildExists) {
                // build 已就位但配置有变化：增量维护，只编译变更的 schema/dict，
                // 避免 custom.yaml 补丁等小幅改动触发 60MB 词库全量重编译（持锁 30s+）。
                Log.i(TAG, "Build exists, running incremental maintenance")
                if (engine.deployIncremental()) {
                    deployed = true
                } else {
                    FileLogger.w(TAG, "Incremental maintenance failed, falling back to full deploy")
                    buildDir.deleteRecursively()
                    buildDir.mkdirs()
                    deployed = engine.deploy()
                }
            } else {
                Log.i(TAG, "Build directory missing or empty, running full deploy")
                buildDir.mkdirs()
                deployed = engine.deploy()
            }
            if (!deployed) return false
            // 部署完成但仍有方案没产物（YAML 错误、依赖缺失等）：强制清空重建一次，
            // 否则「部署成功」会把导入的方案永久停在不可用状态。
            var stillMissing = missingDeploymentArtifacts(context)
            if (stillMissing.isNotEmpty()) {
                FileLogger.w(
                    TAG,
                    "Still missing after maintenance, forcing full rebuild: " + stillMissing.joinToString(),
                )
                buildDir.deleteRecursively()
                buildDir.mkdirs()
                engine.deploy()
                stillMissing = missingDeploymentArtifacts(context)
            }
            pruneUnusedSchemaArtifacts(context)
            storeDeploymentHash(context)
            SettingsPreferences.setDeploymentDone(context, stillMissing.isEmpty())
            // 部署成功才记录版本：失败时下次启动会再试一次，不需要用户手动部署
            if (appVersion > 0 && stillMissing.isEmpty()) {
                SettingsPreferences.setDeployedVersionCode(context, appVersion)
            }
            if (stillMissing.isNotEmpty()) {
                FileLogger.e(
                    TAG,
                    "Deployment finished but schemas are not compiled: " + stillMissing.joinToString(),
                )
                return false
            }
            return true
        }
    }
    
    /**
     * 清理**未启用**方案的编译产物。
     *
     * librime 部署会编译数据目录里所有 `*.schema.yaml`，与 `schema_list`（启用方案）无关，
     * 因此未启用方案的 table/prism/reverse.bin 会一直占空间（实测可达 30MB 以上）。
     *
     * 判定规则刻意保守：只删「不在启用列表」**且**「没有被任何启用方案的 yaml 提到」的
     * 方案产物——后者能覆盖 `dictionary:` / `prism:` / reverse_lookup 等隐式依赖
     * （例如 pinyin_simp 依赖 stroke、rime_frost 依赖 melt_eng，这些都不会被删）。
     * 产物只是缓存，日后启用该方案时增量部署会自动重建。
     */
    /**
     * 方案 `grammar/language` 指向的 `.gram` 不存在时，librime 的 octagram 初始化会卡住，
     * 用户侧表现为「加载万象拼音闪退 / 卡死」，之后按键全部吞掉（编码在涨但不出候选）。
     *
     * 这里在部署前把这类失效引用临时停用：保留原行（注释掉 language），并把 grammar 段
     * 改名成 grammar_disabled，等模型导入后重新部署即可恢复。
     *
     * @return 被临时停用的方案数。
     */
    fun neutraliseMissingGrammars(context: Context): Int {
        val rimeDir = SchemaManager.getRimeDir(context)
        val gramNames = rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".gram", ignoreCase = true) }
            ?.map { f -> f.name.removeSuffix(".gram").removeSuffix(".GRAM") }
            ?.toSet()
            ?: emptySet()
        var touched = 0
        val schemaFiles = rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") } ?: return 0
        for (schemaFile in schemaFiles) {
            val text = try { schemaFile.readText() } catch (_: Exception) { continue }
            if (!text.contains("grammar:")) continue
            val grammarBlock = text.substringAfter("grammar:", "")
            val language = Regex("(?m)^\\s*language:\\s*(\\S+)\\s*$")
                .find(grammarBlock)?.groupValues?.getOrNull(1)
                ?.trim('\'', '"') ?: continue
            if (language in gramNames) continue
            val patched = text.lines().joinToString("\n") { line ->
                when {
                    line.trimStart().startsWith("grammar:") -> line.replace("grammar:", "grammar_disabled:")
                    line.trimStart().startsWith("language:") && line.contains(language) -> "# " + line
                    else -> line
                }
            }
            if (patched == text) continue
            try {
                schemaFile.writeText(patched)
                touched++
                Log.w(TAG, "grammar model '" + language + "' missing, disabled in " + schemaFile.name)
            } catch (e: Exception) {
                Log.e(TAG, "failed to disable missing grammar in " + schemaFile.name, e)
            }
        }
        return touched
    }

    /** 用户配置 BOM 扫描上限：词典等大文件不参与（体积大且不应被编辑器改写）。 */
    private const val BOM_SCAN_MAX_BYTES = 4L * 1024 * 1024

    /**
     * 去掉用户 YAML 的 UTF-8 BOM，返回实际改写的文件数。
     *
     * 文件管理器/记事本类编辑器保存时可能写入 BOM；librime 的 YAML 解析不跳过 BOM，
     * 整份配置会解析失败，表现正是「导入的方案不可用」：部署看起来成功，但方案没有
     * 编译产物，打字没有候选。幂等：无 BOM 不写盘；跳过 `*.dict.yaml` 与超大文件。
     */
    internal fun stripBomFromUserYaml(rimeDir: File): Int {
        if (!rimeDir.isDirectory) return 0
        var fixed = 0
        rimeDir.listFiles()?.forEach { file ->
            if (!file.isFile || !file.name.endsWith(".yaml")) return@forEach
            if (file.name.endsWith(".dict.yaml") || file.length() > BOM_SCAN_MAX_BYTES) return@forEach
            runCatching {
                val bytes = file.readBytes()
                if (bytes.size >= 3 &&
                    bytes[0] == 0xEF.toByte() &&
                    bytes[1] == 0xBB.toByte() &&
                    bytes[2] == 0xBF.toByte()
                ) {
                    file.writeBytes(bytes.copyOfRange(3, bytes.size))
                    fixed++
                }
            }.onFailure { FileLogger.w(TAG, "strip BOM failed: " + file.name, it) }
        }
        return fixed
    }

    /**
     * 已启用但缺少编译产物的方案 id。
     *
     * librime 部署失败只写日志、部署任务本身仍返回成功；宿主若不自行校验，
     * 「部署完成」会掩盖方案未编译（导入的方案因此表现为「不可用」）。
     */
    fun missingCompiledSchemas(context: Context): List<String> {
        val rimeDir = File(context.filesDir, "rime")
        // 只看源码还在的启用方案：源码已卸载的残留项重编也补不出产物
        val enabled = SchemaManager.getEnabledSchemas(context)
            .filter { File(rimeDir, "$it.schema.yaml").isFile }
        return missingCompiledSchemas(enabled, File(rimeDir, "build"))
    }

    /** 纯文件校验（可单测）：启用方案是否都有至少一个编译产物。 */
    internal fun missingCompiledSchemas(enabled: List<String>, buildDir: File): List<String> =
        enabled.filter { schemaId ->
            !File(buildDir, "$schemaId.prism.bin").isFile &&
                !File(buildDir, "$schemaId.schema.yaml").isFile
        }

    /** 方案主翻译器（顶层 `translator:` 段）引用的词典名 / prism 名 / 是否脚本翻译器。 */
    internal data class SchemaArtifactNeeds(
        val dictionary: String? = null,
        val prism: String? = null,
        val scriptTranslator: Boolean = false,
    )

    /**
     * 读方案文本的顶层 `translator:` 段，取 dictionary 与 prism 名。
     * 只看主翻译器，不把 melt_eng / cn_en 等次翻译器的词典当成主词典。
     */
    internal fun mainTranslatorNames(schemaText: String): Pair<String?, String?> {
        var dictionary: String? = null
        var prism: String? = null
        var inTranslator = false
        var childIndent = -1
        for (raw in schemaText.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val indent = raw.takeWhile { it == ' ' }.length
            if (indent == 0) {
                inTranslator = line == "translator:" || line.startsWith("translator:")
                childIndent = -1
                continue
            }
            if (!inTranslator) continue
            if (childIndent < 0) childIndent = indent
            if (indent != childIndent) continue
            when {
                line.startsWith("dictionary:") -> dictionary = yamlScalar(line.substringAfter(":"))
                line.startsWith("prism:") -> prism = yamlScalar(line.substringAfter(":"))
            }
        }
        return dictionary to prism
    }

    /** 取 YAML 单行标量：去掉行尾注释与引号；空值返回 null。 */
    private fun yamlScalar(raw: String): String? {
        val v = raw.trim()
        if (v.isEmpty()) return null
        val noComment = if (v.startsWith("\"") || v.startsWith("'")) {
            val quote = v[0]
            v.substring(1).substringBefore(quote)
        } else {
            v.substringBefore(" #").substringBefore("\t#").trim()
        }
        return noComment.trim().takeIf { it.isNotEmpty() }
    }

    /**
     * 方案需要哪些真正编译出来的产物：
     * - 主词典的 `<dictionary>.table.bin`（所有带主词典的方案）；
     * - 脚本翻译器（script_translator）的 `<prism>.prism.bin`，prism 缺省取词典名。
     * 解析 `__include: base.schema.yaml:/` 继承（如 t9 继承 rime_ice 的 dictionary）。
     */
    internal fun schemaArtifactNeeds(rimeDir: File, schemaId: String): SchemaArtifactNeeds {
        val visited = HashSet<String>()
        var dictionary: String? = null
        var prism: String? = null
        var script = false
        fun visit(id: String, depth: Int) {
            if (depth > 4 || !visited.add(id)) return
            val file = File(rimeDir, "$id.schema.yaml")
            if (!file.isFile) return
            val text = runCatching { file.readText() }.getOrDefault("")
            val (d, p) = mainTranslatorNames(text)
            if (dictionary == null) dictionary = d
            if (prism == null) prism = p
            if (SCRIPT_TRANSLATOR_LINE.containsMatchIn(text)) script = true
            for (line in text.lines()) {
                val trimmed = line.trim()
                if (!trimmed.startsWith("__include:")) continue
                val ref = trimmed.substringAfter(":").trim().trim('\'', '"')
                val base = ref.substringBefore(":").removeSuffix(".schema.yaml")
                if (base.isNotEmpty() && base != id) visit(base, depth + 1)
            }
        }
        visit(schemaId, 0)
        return SchemaArtifactNeeds(dictionary, prism, script)
    }

    private val SCRIPT_TRANSLATOR_LINE = Regex("(?m)^\\s*-\\s*script_translator\\b")

    /**
     * 已启用方案里「主词典/脚本 prism 产物缺失」的 schema id。
     *
     * 旧校验只看 `<schemaId>.prism.bin` 或 `<schemaId>.schema.yaml`：prism 在、主词典
     * `<dictionary>.table.bin` 没编译出来（或只残留了 schema 副本）也会被判成功并写入
     * 部署 hash，之后不再补编——用户表现为只出词组、单字缺候选，只能手动重部署。
     * 词典源文件不存在的（依赖缺失）不在此列，交给依赖检查。
     */
    internal fun missingDictionaryArtifacts(rimeDir: File, buildDir: File, enabled: List<String>): List<String> =
        enabled.filter { schemaId ->
            if (!File(rimeDir, "$schemaId.schema.yaml").isFile) return@filter false
            val needs = schemaArtifactNeeds(rimeDir, schemaId)
            fun nonEmpty(name: String) = File(buildDir, name).let { it.isFile && it.length() > 0L }
            val dictMissing = needs.dictionary?.let { d ->
                File(rimeDir, "$d.dict.yaml").isFile && !nonEmpty("$d.table.bin")
            } ?: false
            // 只有脚本翻译器一定生成 prism；表翻译器的 prism 是可选缓存，不作硬性要求
            val prismName = when {
                !needs.scriptTranslator -> null
                needs.prism != null -> needs.prism
                else -> needs.dictionary
            }
            val prismMissing = prismName != null && !nonEmpty("$prismName.prism.bin")
            dictMissing || prismMissing
        }

    /** 部署产物完整性总检查（方案产物 + 主词典/prism）：返回仍缺产物的启用方案。 */
    private fun missingDeploymentArtifacts(context: Context): List<String> {
        val rimeDir = SchemaManager.getRimeDir(context)
        val buildDir = File(rimeDir, "build")
        val enabled = SchemaManager.getEnabledSchemas(context)
            .filter { File(rimeDir, "$it.schema.yaml").isFile }
        return (missingCompiledSchemas(enabled, buildDir) +
            missingDictionaryArtifacts(rimeDir, buildDir, enabled)).distinct()
    }

    fun pruneUnusedSchemaArtifacts(context: Context) {
        val rimeDir = SchemaManager.getRimeDir(context)
        val buildDir = File(rimeDir, "build")
        if (!buildDir.isDirectory) return
        val enabled = SchemaManager.getEnabledSchemas(context).toSet()
        if (enabled.isEmpty()) return
        // 每次都扫描：librime 部署会编译数据目录里的**所有** schema.yaml，
        // 未启用方案的产物会在每次部署后重新出现；旧的 stamp 短路正是残留累积的原因。
        // 扫描成本只是读几份 schema.yaml（<100KB），不值得用 stamp 省。
        runCatching { File(rimeDir, ".prune_stamp").delete() }

        val enabledText = buildString {
            for (id in enabled) {
                val f = File(rimeDir, "$id.schema.yaml")
                if (f.isFile) runCatching { append(f.readText()) }
                // 导入词库的 packs 只写在 custom.yaml 里，不纳入就会把派生词典产物当垃圾删掉
                val custom = File(rimeDir, "$id.custom.yaml")
                if (custom.isFile) runCatching { append(custom.readText()) }
            }
        }
        val stale = rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") }
            ?.map { it.name.removeSuffix(".schema.yaml") }
            ?.filter { it !in enabled && !enabledText.contains(it) }
            .orEmpty()
        val dictionaryIds = rimeDir.listFiles { f -> f.isFile && f.name.endsWith(".dict.yaml") }
            ?.map { it.name.removeSuffix(".dict.yaml") }?.toSet() ?: emptySet()
        val buildNames = buildDir.listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()
        val staleDictionaryArtifacts = SchemaManager.unusedDictionaryArtifacts(
            buildNames, dictionaryIds, enabled, enabledText,
        ).toSet()
        var freed = 0L
        var removed = 0
        val current = SettingsPreferences.getCurrentSchema(context)
        for (name in stale) {
            buildDir.listFiles { f -> f.isFile && f.name.startsWith("$name.") }?.forEach { f ->
                val len = f.length()
                if (f.delete()) {
                    freed += len
                    removed++
                }
            }
            // 未启用的异体键盘（派生方案）连方案文件一起删掉：只留编译产物的清理等于
            // "键盘还在、点开却用不了"，用户要的是没用过的整套直接删。
            if (name != current && com.kingzcheung.xime.settings.GridSchemaGenerator.isDerived(name)) {
                for (suffix in listOf(".schema.yaml", ".custom.yaml")) {
                    val f = File(rimeDir, name + suffix)
                    val len = f.length()
                    if (f.isFile && f.delete()) {
                        freed += len
                        removed++
                    }
                }
            }
        }
        for (name in staleDictionaryArtifacts) {
            val f = File(buildDir, name)
            val len = f.length()
            if (f.delete()) {
                freed += len
                removed++
            }
        }
        if (removed > 0) {
            Log.i(
                TAG,
                "Pruned $removed unused schema artifacts, freed ${freed / 1024}KB, " +
                    "enabled=${enabled.sorted()}"
            )
        }
    }

    fun initializeRimeData(context: Context): Pair<String, String> {
        val rimeDir = SchemaManager.getRimeDir(context)
        
        migrateOldStructure(context, rimeDir)
        
        if (!rimeDir.exists()) {
            rimeDir.mkdirs()
        }
        
        copyAssetsToRimeDir(context, rimeDir)
        // F1: 同步初始化路径也写回 default.yaml 的 schema_list
        SchemaManager.applyEnabledSchemasToDefaultYaml(context)
        runBlocking { PersonalDictManager.ensureSchemaPacks(context) }
        // build 重建统一由 ensureDeployment() 增量优先决策，此处不删 build
        
        return Pair(rimeDir.absolutePath, rimeDir.absolutePath)
    }
    
    fun storeDeploymentHash(context: Context) {
        val hash = computeDeploymentHash(context)
        if (hash.isNotEmpty()) {
            SettingsPreferences.setDeploymentHash(context, hash)
            val version = appVersionCode(context)
            if (version > 0) SettingsPreferences.setDeployedVersionCode(context, version)
        }
    }

    /**
     * 部署产物完整性检查（半成品检测）：librime 的 table/prism 产物文件头是固定
     * magic（"Rime::Table/" / "Rime::Prism/"，Metadata.format 位于文件偏移 0）。
     * 部署进行中进程被杀会留下空文件或截断的半成品——其 mtime 比源文件新，
     * librime 增量维护会视为"已是最新"而跳过重编，导致该方案查询永远零命中
     * （症状：九键方案切换正常、按键进 buffer，但候选恒空、候选栏恒 IDLE）。
     */
    internal fun isBrokenBuildArtifact(file: File): Boolean {
        val expectedMagic = when {
            file.name.endsWith(".prism.bin") -> "Rime::Prism/"
            file.name.endsWith(".table.bin") -> "Rime::Table/"
            // 未知类型（如 reverse.bin、日志）不判损坏，避免误删触发部署循环
            else -> return false
        }
        if (!file.isFile || file.length() == 0L) return true
        if (file.length() < expectedMagic.length) return true
        return try {
            java.io.FileInputStream(file).use { input ->
                val head = ByteArray(expectedMagic.length)
                var read = 0
                while (read < head.size) {
                    val n = input.read(head, read, head.size - read)
                    if (n < 0) return true
                    read += n
                }
                !String(head, Charsets.US_ASCII).startsWith(expectedMagic)
            }
        } catch (_: IOException) {
            // 读不了不臆断损坏，交由 librime 运行时自检兜底
            false
        }
    }

    /** 当前 APK 的 versionCode；取不到时返回 0。 */
    internal fun appVersionCode(context: Context): Int = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
    }.getOrDefault(0)

    /**
     * 启动初始化是否自动部署：仅首次安装或产物不完整时；APK 升级后改为提示用户手动部署。
     */
    internal fun needsDeploymentOnInit(
        deploymentDone: Boolean,
        deploymentComplete: Boolean,
        appVersionCode: Int,
        deployedVersionCode: Int,
    ): Boolean = !isUpgradePending(appVersionCode, deployedVersionCode) &&
        (!deploymentDone || !deploymentComplete)

    internal fun isUpgradePending(appVersionCode: Int, deployedVersionCode: Int): Boolean =
        appVersionCode > 0 && deployedVersionCode > 0 && deployedVersionCode != appVersionCode

    fun isUpgradePending(context: Context): Boolean =
        isUpgradePending(appVersionCode(context), SettingsPreferences.getDeployedVersionCode(context))

    fun isDeploymentComplete(context: Context): Boolean {
        val rimeDir = SchemaManager.getRimeDir(context)
        val buildDir = File(rimeDir, "build")
        if (!buildDir.exists()) return false

        val enabledSchemas = SchemaManager.getEnabledSchemas(context)
        if (enabledSchemas.isEmpty()) return false

        // 损坏产物统一扫描：*.prism.bin / *.table.bin 存在但 magic 不对（部署中断
        // 半成品）→ 删除并判定未完成。产物被删除后 librime 增量维护才会重建它；
        // 同时清 stored hash，避免 ensureDeployment 因 hash 一致而短路跳过重建。
        // 词典产物按 dictionary 名生成，可能与 schemaId 不同名（如 t9_pinyin 用
        // pinyin_simp 词典），故扫描整个 build 目录而非按方案枚举。
        buildDir.listFiles()?.forEach { artifact ->
            if (artifact.isFile && isBrokenBuildArtifact(artifact)) {
                artifact.delete()
                SettingsPreferences.setDeploymentHash(context, "")
                FileLogger.w(TAG, "Broken build artifact removed: ${artifact.name}")
                return false
            }
        }

        if (missingCompiledSchemas(enabledSchemas, buildDir).isNotEmpty()) return false
        if (missingDictionaryArtifacts(rimeDir, buildDir, enabledSchemas).isNotEmpty()) return false

        val currentHash = computeDeploymentHash(context)
        if (currentHash.isEmpty()) return false

        val storedHash = SettingsPreferences.getDeploymentHash(context)
        if (storedHash.isEmpty()) return false

        if (currentHash != storedHash) {
            return false
        }

        return true
    }

    private fun fileUpdateDigest(digest: java.security.MessageDigest, file: File) {
        if (!file.exists()) return
        java.io.FileInputStream(file).use { input ->
            java.security.DigestInputStream(input, digest).use { dis ->
                val buffer = ByteArray(8192)
                while (dis.read(buffer) != -1) { }
            }
        }
    }

    private fun computeDeploymentHash(context: Context): String {
        val rimeDir = SchemaManager.getRimeDir(context)
        val digest = java.security.MessageDigest.getInstance("SHA-256")

        val enabledSchemas = SchemaManager.getEnabledSchemas(context)
        for (schemaId in enabledSchemas.sorted()) {
            val schemaFile = File(rimeDir, "$schemaId.schema.yaml")
            if (schemaFile.exists()) {
                digest.update(schemaId.toByteArray())
                fileUpdateDigest(digest, schemaFile)
            }
            val customFile = File(rimeDir, "$schemaId.custom.yaml")
            if (customFile.exists()) {
                fileUpdateDigest(digest, customFile)
            }
            // merged dict 由 app 生成、librime 实际编译，计入 hash 以便其变更（如转发器展开修复）触发重编译
            val mergedDictFile = File(rimeDir, "${schemaId}_merged.dict.yaml")
            if (mergedDictFile.exists()) {
                digest.update("${schemaId}_merged".toByteArray())
                fileUpdateDigest(digest, mergedDictFile)
            }
        }

        // 所有词典文件（内置词典与个人词库）纳入 hash：
        // 否则词典新增/变更（如 pinyin_simp.dict.yaml）不会改变 hash，
        // build 目录不重建、不重新部署，导致 table.bin 缺失（运行时反复报错）。
        rimeDir.walkTopDown()
            .onEnter { it == rimeDir || !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && it.name.endsWith(".dict.yaml") }
            .sortedBy { it.relativeTo(rimeDir).path }
            .forEach { dictFile ->
                val relative = dictFile.relativeTo(rimeDir).path.replace(File.separatorChar, '/')
                digest.update(relative.toByteArray())
                fileUpdateDigest(digest, dictFile)
            }

        val defaultYaml = File(rimeDir, "default.yaml")
        if (defaultYaml.exists()) {
            digest.update("default".toByteArray())
            fileUpdateDigest(digest, defaultYaml)
        }

        // default.custom.yaml 变化（patch 基线修补/方案列表启停）也要触发重部署：
        // librime 编译各方案时经 DefaultConfigPlugin include default 的 menu 等节，
        // 且其 __build_info/timestamps 记录了 default.custom.yaml 的 mtime，
        // hash 失配 → 增量维护 → 各方案配置重编 → 新 page_size 编入产物全局生效。
        val defaultCustomYaml = File(rimeDir, "default.custom.yaml")
        if (defaultCustomYaml.exists()) {
            digest.update("default.custom".toByteArray())
            fileUpdateDigest(digest, defaultCustomYaml)
        }

        // 方案普遍 __include: symbols:/，其变化也要触发重编
        val symbolsYaml = File(rimeDir, "symbols.yaml")
        if (symbolsYaml.exists()) {
            digest.update("symbols".toByteArray())
            fileUpdateDigest(digest, symbolsYaml)
        }

        return digest.digest().joinToString("") { String.format("%02x", it) }
    }


    /**
     * 补齐内置 OpenCC 简繁转换数据。
     *
     * librime 的 simplifier 按 `<user_data_dir>/opencc/<config>` 查找转换配置，
     * 缺目录时「简入繁出」（s2t / s2hk / s2tw 等）不生效，日志报
     * `opencc config not found: s2t.json`。已经装过第三方方案的用户走增量路径时
     * 不会触发全量资产复制，因此这里单独补齐。
     *
     * 只补缺失文件，不覆盖用户自有数据（方案包可能自带更新的词典）；
     * 资产包含 json、ocd2 与 emoji.txt，按扩展名白名单放行。
     *
     * @return 本次补齐的文件数。
     */
    internal fun ensureOpenccAssets(context: Context, rimeDir: File): Int {
        val names = try {
            context.assets.list(ASSETS_OPENCC_DIR)
        } catch (e: IOException) {
            FileLogger.e(TAG, "Failed to list opencc assets", e)
            null
        } ?: return 0

        val targetDir = File(rimeDir, RIME_OPENCC_DIR)
        var copied = 0
        for (name in names) {
            // 只落转换配置与词典；说明文件（LICENSE 等）不写进 rime 数据目录
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in OPENCC_ASSET_EXTS) continue
            val target = File(targetDir, name)
            if (target.isFile && target.length() > 0L) continue
            try {
                target.parentFile?.mkdirs()
                context.assets.open("$ASSETS_OPENCC_DIR/$name").use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                copied++
            } catch (e: IOException) {
                FileLogger.e(TAG, "Failed to copy opencc asset: $name", e)
            }
        }
        if (copied > 0) FileLogger.i(TAG, "Restored $copied builtin opencc file(s)")
        return copied
    }

    private fun copyAssetsToRimeDir(context: Context, targetDir: File): Boolean {
        // 判断 rime/ 是否已部署过任何方案（存在任意 <name>.schema.yaml）。
        // 全新安装时 rime/ 为空 → 全量复制内置默认方案与系统文件，保证开箱即用。
        // 一旦已部署过方案（内置旧版或从市场安装的第三方方案），app 更新时
        // 一律不再用内置 assets 覆盖，避免覆盖第三方同名文件造成污染；
        // 需要更新的方案统一走方案市场。此判定不依赖具体方案 id/文件名，天然鲁棒。
        val alreadyHasSchemas = targetDir.listFiles()
            ?.any { it.isFile && it.name.endsWith(".schema.yaml") } == true
        // 有内置包被卸载时也走增量路径，避免全量复制把已卸载的包灌回来。
        if (alreadyHasSchemas || BuiltinSeedState.isDisabled(context)) {
            // 增量路径不会全量复制资产，opencc 简繁数据要单独补齐
            // （不是编译输入，但会话懒加载，缺了「简入繁出」就不生效）
            ensureOpenccAssets(context, targetDir)
            // 仅兜底确保 default.yaml 存在（librime 入口必需），缺失时补一份，不覆盖已有。
            ensureDefaultYaml(context, targetDir)
            // 默认方案强制更新（维护者决策）：默认方案随 app 发布、由维护者统一
            // 维护，升级时以 assets 为准覆盖用户目录残留（治老版本升级残留废弃
            // 配置——如引用已废弃 t9_translator 的旧 t9_pinyin 方案导致九键零候选）。
            // 仅覆盖 assets 清单内的文件（内容比对，不同才写），清单外的第三方
            // 方案一律跳过不处理。覆盖后文件内容变化使部署 hash 失配，后续
            // ensureDeployment 按增量优先策略只重编受影响方案。
            val updated = updateBuiltinAssets(context, targetDir)
            if (updated > 0) {
                Log.i(TAG, "Updated $updated builtin asset file(s)")
            }
            // 内置方案被下架时（例如移除 pinyin_simp 全拼方案），旧设备上的
            // .schema.yaml 不会被 updateBuiltinAssets 删掉（它只覆盖/新增），
            // 残留文件仍会被当成可用方案出现在切换列表里。这里清理
            // 「用户目录有、assets 清单没有、且属于内置包」的方案文件。
            val removed = removeObsoleteBuiltinSchemas(context, targetDir)
            if (removed > 0) {
                Log.i(TAG, "Removed $removed obsolete builtin schema file(s)")
            }
            // 方案文件可能在上一次升级就已删除（removed=0），但用户 default.custom.yaml
            // 的 schema_list 里仍留着该方案条目——运行时会被 available() 过滤掉，
            // 但配置文件留着是隐患。因此清理独立于本次是否删除了文件。
            pruneUnavailableSchemasFromCustom(context, targetDir)
            syncBuiltinDefaultCustom(context, targetDir)
            seedBuiltinPackageVersion(context)
            return false
        }
        val copied = try {
            copyAssetsRecursively(context, ASSETS_RIME_DIR, targetDir)
        } catch (e: IOException) {
            FileLogger.e(TAG, "Failed to copy assets", e)
            false
        }
        if (copied) {
            seedBuiltinPackageVersion(context)
        }
        syncBuiltinDefaultCustom(context, targetDir)
        return copied
    }

    /**
     * 把 app 固定的 assets/default.custom.yaml 同步/修补到用户 rime 目录。
     *
     * 背景：menu/page_size 等全局默认经 default.custom.yaml patch 进 default.yaml，
     * 再由 librime DefaultConfigPlugin 编入每个方案的编译产物。submodule 里的同名
     * 文件只在全新安装复制一次（*.custom.yaml 被排除出强制更新），且旧版
     * setEnabledSchemas 启停方案时会把整文件重写成只剩 schema_list 的空壳——
     * page_size patch 就此丢失，候选数在 5（引擎兜底）与 20（运行时内存覆盖，
     * 重启/部署后失效）之间漂移。
     *
     * 规则：文件缺失 → 复制模板；已存在 → 内容对齐 app 设置值
     * （[patchDefaultCustomContent]，.custom.yaml 可以被覆盖，不保留 PC 遗留值）。
     * 文件变化使部署 hash 失配，由 ensureDeployment 增量重编后全局生效。
     */
    private fun syncBuiltinDefaultCustom(context: Context, targetDir: File) {
        val target = File(targetDir, ASSETS_DEFAULT_CUSTOM)
        val pageSize = SettingsPreferences.getPageSize(context).coerceAtLeast(1)
        try {
            if (!target.exists()) {
                copyAssetFile(context, ASSETS_DEFAULT_CUSTOM, target)
                // 模板基线（20）与用户设置不一致时（如 slider 调过）以设置为准
                val aligned = patchDefaultCustomContent(target.readText(), pageSize)
                if (aligned != null) {
                    target.writeText(aligned)
                }
                return
            }
            val patched = patchDefaultCustomContent(target.readText(), pageSize) ?: return
            target.writeText(patched)
            Log.i(TAG, "Aligned ${target.name} menu/page_size=$pageSize")
        } catch (e: IOException) {
            FileLogger.e(TAG, "Failed to sync $ASSETS_DEFAULT_CUSTOM", e)
        }
    }

    /**
     * default.custom.yaml 的基线对齐（纯函数）：
     * 1. 移除抢占双拼编码键的 key_binder 绑定——`semicolon`/`apostrophe` 在微软双拼
     *    等方案中是合法编码键（`;` = ing，`'` 为音节分隔符），而 key_binder 优先级高于
     *    speller，has_menu 时绑定会拦截按键，按 `;` 直接选词上屏、无法组码（issue #884）；
     * 2. 把 page_size 强制对齐为 app 当前设置值。
     * 注意 page_size 只是磁盘配置基线——方案自带的 menu/page_size（内置与第三方
     * 方案多为 PC 遗留默认 5，不适配手机）经 librime MergeTree 语义压过 default
     * 层，运行时的实际生效靠 JNI 层 setPageSize 直接注入（rime_jni.cc）。
     * 无需变化时返回 null。
     */
    internal fun patchDefaultCustomContent(text: String, pageSize: Int): String? {
        val sep = if (text.contains("\r\n")) "\r\n" else "\n"
        val lines = text.lines()
        var changed = false
        val updated = lines.toMutableList()

        // 1. 清理与双拼编码键冲突的 key_binder 绑定（旧版模板/用户目录残留）
        val kept = updated.filterNot { isConflictingKeyBindingLine(it) }
        if (kept.size != updated.size) {
            updated.clear()
            updated.addAll(kept)
            changed = true
        }

        // 2. 对齐 menu/page_size
        val pageSizeIdx = updated.indexOfFirst { it.trimStart().startsWith("page_size:") }
        if (pageSizeIdx >= 0) {
            val raw = updated[pageSizeIdx].trimStart().removePrefix("page_size:")
                .substringBefore('#').trim()
            if (raw.toIntOrNull() != pageSize) {
                val indent = updated[pageSizeIdx].takeWhile { it == ' ' || it == '\t' }
                updated[pageSizeIdx] = "${indent}page_size: $pageSize"
                changed = true
            }
        } else {
            val patchIdx = updated.indexOfFirst { it.trim() == "patch:" }
            if (patchIdx >= 0) {
                updated.add(patchIdx + 1, "  menu:")
                updated.add(patchIdx + 2, "    page_size: $pageSize")
                changed = true
            }
        }

        return if (changed) updated.joinToString(sep) else null
    }

    /**
     * 判断一行是否为抢占分号/单引号的 key_binder 绑定（如
     * `- { when: has_menu, accept: semicolon, send: 2 }`）。这类绑定在双拼方案下
     * 会拦截 `;`（ing）/`'`（音节分隔符），必须从配置中移除。
     */
    private fun isConflictingKeyBindingLine(line: String): Boolean {
        val trimmed = line.trim()
        if (!trimmed.startsWith("-") || trimmed.startsWith("#")) return false
        if (!trimmed.contains("send:")) return false
        return trimmed.contains("accept: semicolon") || trimmed.contains("accept: apostrophe")
    }

    /**
     * 记录随 app 发布的默认方案集版本，市场条目 `builtin` 据此判断是否还有更新。
     *
     * 版本号对应 kingzcheung/rime-wubi 的 git tag。升级覆盖内置资源后同步写入，
     * 旧安装留下的占位版本也会被纠正。
     */
    private fun seedBuiltinPackageVersion(context: Context) {
        val current = MarketVersionStore.getSchemeVersion(context, BUILTIN_MARKET_ID)
        if (current == null || current != BUILTIN_PACKAGE_VERSION) {
            MarketVersionStore.setSchemeVersion(context, BUILTIN_MARKET_ID, BUILTIN_PACKAGE_VERSION)
        }
    }

    /** 兜底确保 default.yaml 存在（首次复制失败/旧结构迁移时可能缺失），缺失才补且不覆盖已有内容。 */
    private fun ensureDefaultYaml(context: Context, targetDir: File) {
        val defaultYaml = File(targetDir, "default.yaml")
        if (defaultYaml.exists()) return
        copyAssetFile(context, "$ASSETS_RIME_DIR/default.yaml", defaultYaml)
    }
    
    /**
     * 默认方案强制更新：递归遍历 assets 内置清单，对 .yaml/.lua 文件做内容比对，
     * 缺失或内容不同才覆盖。assets 清单之外的第三方文件不受影响。
     *
     * 覆盖 default.yaml 会重置 schema_list，由调用方
     * [SchemaManager.applyEnabledSchemasToDefaultYaml] 紧随其后恢复用户启用列表。
     *
     * @return 覆盖（含新增）的文件数。
     */
    private fun updateBuiltinAssets(context: Context, targetDir: File): Int {
        var updated = 0
        val disabled = BuiltinSeedState.disabledPackages(context)
        fun sync(assetSub: String, targetSub: File) {
            val assetPath = if (assetSub.isEmpty()) ASSETS_RIME_DIR else "$ASSETS_RIME_DIR/$assetSub"
            for (fileName in context.assets.list(assetPath) ?: return) {
                val childAsset = if (assetSub.isEmpty()) fileName else "$assetSub/$fileName"
                val logicalName = CompressedAssets.logicalName(fileName)
                val childTarget = File(targetSub, logicalName)
                val subFiles = context.assets.list("$ASSETS_RIME_DIR/$childAsset")
                if (!subFiles.isNullOrEmpty()) {
                    childTarget.mkdirs()
                    sync(childAsset, childTarget)
                } else if (
                    logicalName.endsWith(".yaml") || logicalName.endsWith(".lua") ||
                    logicalName.endsWith(".txt") || logicalName.endsWith(".json") ||
                    logicalName.endsWith(".db")
                ) {
                    val logicalAsset = CompressedAssets.logicalName(childAsset)
                    if (BuiltinPackages.isSkippedAsset(logicalAsset, disabled)) continue
                    // *.custom.yaml 是补丁层文件（用户定制 + app 运行时写入：
                    // setEnabledSchemas 的启用列表、DoEnsureT9SchemaPatches 的
                    // T9 注入与个人词库 packs），覆盖会抹掉用户配置与第三方方案——
                    // 一律排除出默认覆盖范围
                    if (logicalName.endsWith(".custom.yaml")) continue
                    // 共享预设正被方案包覆盖：保留第三方内容
                    if (assetSub.isEmpty() && SharedPresetOverrides.hasActiveOverride(context, logicalName)) continue
                    // default.yaml 的 schema_list 由 applyEnabledSchemasToDefaultYaml 按启用方案维护，
                    // 每次启动拿 assets 覆盖会造成文件反复改写、部署 hash 竞态与无谓重编译。
                    if (assetSub.isEmpty() && logicalName == "default.yaml") continue
                    if (!childTarget.exists() || !assetContentEquals(context, "$ASSETS_RIME_DIR/$childAsset", childTarget)) {
                        copyAssetFile(context, "$ASSETS_RIME_DIR/$childAsset", childTarget)
                        updated++
                    }
                }
            }
        }
        sync("", targetDir)
        return updated
    }

    /**
     * 清理「用户目录存在、assets 清单里已没有」的内置方案文件。
     *
     * 只处理属于内置包（[BuiltinPackages.isBuiltinAsset]）且后缀为
     * `.schema.yaml` / `.dict.yaml` 的文件：第三方方案不在 assets 清单内，
     * 会被 isBuiltinAsset 判为非内置而跳过，不会误删。
     *
     * 返回删除的文件数。
     */
    private fun removeObsoleteBuiltinSchemas(context: Context, targetDir: File): Int {
        val builtin = RimeSharedFiles.allAssetNames(context)
        if (builtin.isEmpty()) return 0
        val disabled = BuiltinSeedState.disabledPackages(context)
        var removed = 0
        val candidates = targetDir.listFiles()?.filter { f ->
            f.isFile && (f.name.endsWith(".schema.yaml") || f.name.endsWith(".dict.yaml"))
        } ?: return 0
        for (file in candidates) {
            if (!shouldRemoveObsoleteBuiltinFile(file.name, builtin, disabled)) continue
            if (file.delete()) {
                removed++
                FileLogger.w(TAG, "Removed obsolete builtin asset: " + file.name)
            }
        }
        return removed
    }

    /**
     * 该文件是否属于"已下架的内置方案残留"，可以删（纯函数，便于单测）。
     *
     * 关键：第三方方案（万象、雾凇……）都以文件名散落在 rime 根目录，
     * BuiltinPackages.packageFor 对未知文件兜底返回 SHARED，而 SHARED 本身也是
     * 内置包之一——早期版本因此把用户装的所有 .schema.yaml / .dict.yaml 当成
     * "下架内置残留"删掉，方案随即消失，只剩英文直出、空格键显示 Space。
     */
    internal fun shouldRemoveObsoleteBuiltinFile(
        relPath: String,
        builtinAssets: Set<String>,
        disabledPackages: Set<String>,
    ): Boolean {
        if (builtinAssets.isEmpty()) return false
        if (relPath in builtinAssets) return false
        // 运行时派生的合并键方案（{base}_{14|17|18}jian[_abcde]）由 App 自己生成：
        // 它不在 assets 清单里，但绝不能按"下架内置残留"删掉，否则用户每次升级/重启
        // 都发现方案没了（schema_list 条目也随后被清）。
        if (GridSchemaGenerator.isDerived(relPath.removeSuffix(".schema.yaml"))) return false
        // 早期随包的合并键方案（pinyin_14jian 等）已由运行时派生取代：老装机目录里的残留要删掉，
        // 否则方案列表里会同时出现两套同名合并键方案。
        if (GridSchemaGenerator.legacyToDerived(relPath.removeSuffix(".schema.yaml")) != null) return true
        val pkg = BuiltinPackages.packageFor(relPath)
        // SHARED 是"未知文件"的兜底：用户装的第三方方案全落在这一档，绝不能删
        if (pkg == BuiltinPackages.SHARED) return false
        // 该内置包已整体下架或用户主动卸载 → 不碰
        if (builtinAssets.none { BuiltinPackages.packageFor(it) == pkg }) return false
        if (pkg in disabledPackages) return false
        return true
    }

/**
     * 从用户 `default.custom.yaml` 的 schema_list 移除方案文件已不存在的条目。
     *
     * 运行时 [SchemaManager.getEnabledSchemas] 本就会按 `available()` 过滤，
     * 这里只是把配置文件同步干净，避免残留已下架方案（如移除 pinyin_simp 后）。
     * 只动 schema_list 块，保留用户其他 patch 内容与换行风格。
     */
    private fun pruneUnavailableSchemasFromCustom(context: Context, targetDir: File) {
        val file = File(targetDir, ASSETS_DEFAULT_CUSTOM)
        if (!file.isFile) return
        try {
            val text = file.readText()
            val lines = text.lines()
            val sep = if (text.contains("\r\n")) "\r\n" else "\n"
            val kept = mutableListOf<String>()
            var inList = false
            var dropped = 0
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed == "schema_list:") { inList = true; kept += line; continue }
                if (inList && trimmed.startsWith("- schema:")) {
                    val id = trimmed.removePrefix("- schema:").trim()
                    if (id.isNotEmpty() && !File(targetDir, "$id.schema.yaml").isFile) {
                        dropped++
                        continue
                    }
                    kept += line
                    continue
                }
                // schema_list 块结束（下一个非列表项）
                if (inList && !trimmed.startsWith("- ") && trimmed.isNotEmpty()) inList = false
                kept += line
            }
            if (dropped > 0) {
                // 全被剪空：补回仍可用的内置方案，否则 librime 没有方案可用，
                // 键盘会退化成英文直出、空格键显示 Space
                val fallback = SchemaManager.BUILTIN_SCHEMAS.filter {
                    File(targetDir, it + ".schema.yaml").isFile
                }
                val refilled = refillSchemaListLines(kept, sep, fallback)
                if (refilled.size != kept.size) {
                    Log.w(TAG, "schema_list emptied by prune, refill with " + fallback.size + " builtin schema(s)")
                }
                file.writeText(refilled.joinToString(sep))
                Log.i(TAG, "Pruned $dropped unavailable schema(s) from ${file.name}")
            }
        } catch (e: Exception) {
            FileLogger.w(TAG, "Failed to prune unavailable schemas: ${e.message}")
        }
    }
    /**
     * schema_list 被剪空时的兜底（纯函数）：
     * 若列表里已没有任何 `- schema:` 条目，就用 [fallbackIds] 补回去。
     *
     * 补的理由：librime 没有方案可用时不会报错，而是把键盘退化成英文直出，
     * 空格键显示 Space——用户看到的就是"键盘像没部署方案一样"。
     */
    internal fun refillSchemaListLines(
        kept: List<String>,
        sep: String,
        fallbackIds: List<String>,
    ): List<String> {
        if (fallbackIds.isEmpty()) return kept
        if (kept.any { it.trim().startsWith("- schema:") }) return kept
        return kept + ("    - schema: " + fallbackIds.joinToString(sep + "    - schema: "))
    }

    /** 当前 assets 清单里实际存在文件的内置包集合。 */
    private fun builtinPackagesOf(builtin: Set<String>): Set<String> =
        builtin.mapTo(mutableSetOf()) { BuiltinPackages.packageFor(it) }

    /** 补齐缺失/空的内置共享文件（不覆盖已有内容），返回补齐数。 */
    fun ensureBuiltinBaseFiles(context: Context): Int {
        val rimeDir = SchemaManager.getRimeDir(context)
        if (!rimeDir.exists()) rimeDir.mkdirs()
        var restored = 0
        val names = mutableSetOf<String>()
        names += SchemaManifestManager.sharedFileNames(context)
        // 九键包未卸载时，t9_pinyin 依赖的 rime_ice 词库（rime_ice.dict.yaml 与 cn_dicts 目录）也要补齐缺失
        if (!BuiltinSeedState.isDisabled(context, BuiltinPackages.PINYIN_SIMP)) {
            names += RimeSharedFiles.pinyinSimpDictionaryAssets(context)
        }
        for (name in names) {
            val target = File(rimeDir, name)
            if (target.isFile && target.length() > 0L) continue
            val assetPath = RimeSharedFiles.assetPathFor(context, name) ?: continue
            copyAssetFile(context, assetPath, target)
            if (target.isFile && target.length() > 0L) {
                restored++
                FileLogger.w(TAG, "Restored missing builtin file: $name")
            }
        }
        return restored
    }

    /** 从 assets 恢复内置方案包（清掉用户卸载标记后重新复制并部署）。 */
    suspend fun restoreBuiltinSeed(context: Context): Boolean = withContext(Dispatchers.IO) {
        val rimeDir = SchemaManager.getRimeDir(context)
        if (!rimeDir.exists()) rimeDir.mkdirs()
        val previous = BuiltinSeedState.disabledPackages(context)
        BuiltinSeedState.clearAll(context)
        val copied = try {
            copyAssetsRecursively(context, ASSETS_RIME_DIR, rimeDir)
        } catch (e: IOException) {
            FileLogger.e(TAG, "Failed to restore builtin assets", e)
            false
        }
        if (!copied && !File(rimeDir, "rime_ice.schema.yaml").isFile &&
            !File(rimeDir, "t9_pinyin.schema.yaml").isFile &&
            !File(rimeDir, "wubi86.schema.yaml").isFile
        ) {
            previous.forEach { BuiltinSeedState.setDisabled(context, it, true) }
            return@withContext false
        }
        seedBuiltinPackageVersion(context)
        syncBuiltinDefaultCustom(context, rimeDir)
        SchemaManifestManager.refreshBuiltinManifest(context)
        deployInstalledSchema(context)
    }

    /**
     * 一键恢复内置方案部署：把键盘恢复到出厂部署状态。
     *
     * 与 [restoreBuiltinSeed] 的区别：那个只补文件；这里连「启用列表」和
     * 「编译产物」一起归位——导入第三方方案把部署搞乱后，点一下就能回到内置。
     *
     * 1. 清「已卸载」标记；
     * 2. 按内容比对回填内置资源（*.custom.yaml、用户短语、第三方覆盖不动）；
     * 3. 启用列表重置为内置方案；
     * 4. 清 build/ 与部署 hash，强制全量重编；
     * 5. 重新部署。
     *
     * 不会删除 rime/ 下的第三方方案文件，也不动用户词库。
     */
    suspend fun restoreBuiltinDeployment(context: Context): Boolean = withContext(Dispatchers.IO) {
        val rimeDir = SchemaManager.getRimeDir(context)
        if (!rimeDir.exists()) rimeDir.mkdirs()
        BuiltinSeedState.clearAll(context)
        runCatching { ensureOpenccAssets(context, rimeDir) }
        runCatching { ensureDefaultYaml(context, rimeDir) }
        runCatching { updateBuiltinAssets(context, rimeDir) }
        val available = (rimeDir.listFiles() ?: emptyArray())
            .map { it.name }
            .filter { it.endsWith(".schema.yaml") }
            .map { it.removeSuffix(".schema.yaml") }
            .toSet()
        val enabled = SchemaManager.builtinSchemasForRestore(available)
        if (enabled.isNotEmpty()) {
            SchemaManager.setEnabledSchemas(context, enabled)
        }
        // 清编译产物：第三方包残留的 .bin 会让重编走增量而留下旧行为
        runCatching { SchemaManager.getBuildDir(context).deleteRecursively() }
        SettingsPreferences.setDeploymentHash(context, "")
        SchemaManifestManager.refreshBuiltinManifest(context)
        deployInstalledSchema(context)
    }

    /** 从 assets 恢复单个内置包（其他已卸载包保持卸载状态）。 */
    suspend fun restoreBuiltinPackage(context: Context, packageId: String): Boolean = withContext(Dispatchers.IO) {
        if (!BuiltinPackages.isBuiltin(packageId) || packageId == BuiltinPackages.SHARED) return@withContext false
        val wasDisabled = BuiltinSeedState.isDisabled(context, packageId)
        BuiltinSeedState.setDisabled(context, packageId, false)
        val rimeDir = SchemaManager.getRimeDir(context)
        rimeDir.mkdirs()
        val copied = try {
            copyAssetsRecursively(context, ASSETS_RIME_DIR, rimeDir)
        } catch (e: IOException) {
            FileLogger.e(TAG, "Failed to restore builtin package $packageId", e)
            false
        }
        if (!copied) {
            // 文件可能已被其他包/上次残留保留：只要代表方案还在就继续补清单
            val schema = BuiltinPackages.versionSchema(packageId)
            if (schema == null || !File(rimeDir, "$schema.schema.yaml").isFile) {
                if (wasDisabled) BuiltinSeedState.setDisabled(context, packageId, true)
                return@withContext false
            }
        }
        seedBuiltinPackageVersion(context)
        syncBuiltinDefaultCustom(context, rimeDir)
        SchemaManifestManager.refreshBuiltinManifest(context)
        deployInstalledSchema(context)
    }

    /** 安装/导入后自动部署（补基线 → 词库补丁 → 增量部署，产物不完整再全量重编）。需在后台线程调用。 */
    fun deployInstalledSchema(context: Context): Boolean {
        ensureBuiltinBaseFiles(context)
        // 刚卸载过冲突方案时 schema_list 可能还指着已删方案，会让维护中断
        SchemaManager.applyEnabledSchemasToDefaultYaml(context)
        runBlocking { PersonalDictManager.ensureSchemaPacks(context) }
        val deployed = if (ensureDeployment(context) && isDeploymentComplete(context)) {
            true
        } else {
            // 产物不完整：清 hash 后全量重编一次
            SettingsPreferences.setDeploymentHash(context, "")
            RimeEngine.getInstance().deploy().also { if (it) storeDeploymentHash(context) }
        }
        if (deployed) restoreLiveSession(context)
        return deployed
    }

    /**
     * 部署后恢复运行中的输入会话。
     *
     * librime 的部署/维护会销毁当前会话。模糊音保存、方案导入、恢复备份等入口
     * 都可能在键盘正在使用时触发 [deployInstalledSchema]：不重建会话并切回用户
     * 当前方案，输入法就会停在「无会话 / 旧方案」上——症状正是开着模糊音打字
     * 无候选或候选不对，必须重启输入法才恢复。
     */
    private fun restoreLiveSession(context: Context) {
        if (!RimeEngine.isInitialized()) return
        val engine = RimeEngine.getInstance()
        // 关键：维护结束后旧会话可能已被 librime 销毁，而本地 session_id 仍非空
        // （僵死会话）。不显式重建的话，按键会一直落到死会话上——症状正是
        // 「能敲出编码、候选栏空、空格把原始编码上屏」，只能重启输入法恢复。
        engine.recreateSession()
        val schema = SettingsPreferences.getCurrentSchema(context)
        // 后台部署恢复会话时保留用户当前的会话级选项（否则英文态/全半角会被重置为方案默认值）
        val asciiBefore = engine.isAsciiMode()
        val directEnglish = SettingsPreferences.isEnglishDirectPrimaryEnabled(context) &&
            com.kingzcheung.xime.ui.keyboard.usesEnglishKeyboard(false, schema)
        val asciiTarget = if (directEnglish) true else asciiBefore
        val fullShapeBefore = engine.getOption("full_shape")
        val asciiPunctBefore = engine.getOption("ascii_punct")
        if (schema.isNotBlank() && engine.getCurrentSchema() != schema) {
            val ok = engine.switchSchema(schema)
            if (ok) {
                engine.setOption("ascii_mode", asciiTarget)
                engine.setOption("full_shape", fullShapeBefore)
                engine.setOption("ascii_punct", asciiPunctBefore)
            }
            FileLogger.i(
                TAG,
                "restoreLiveSession: reapply $schema -> $ok, current=${engine.getCurrentSchema()}"
            )
        } else if (directEnglish && !engine.isAsciiMode()) {
            engine.setOption("ascii_mode", true)
        }
    }

    /**
     * 已启用方案引用、但缺 `build/<dict>.table.bin` 的反查词典：librime 只编译方案的
     * 主词典，反查词典要它自己的方案被部署才生成产物。返回 方案 id → 缺失词典名。
     */
    fun missingReverseLookupTables(context: Context): List<Pair<String, String>> {
        val rimeDir = SchemaManager.getRimeDir(context)
        val buildDir = File(rimeDir, "build")
        val missing = mutableListOf<Pair<String, String>>()
        for (schemaId in SchemaManager.getEnabledSchemas(context)) {
            val schemaFile = File(rimeDir, "$schemaId.schema.yaml")
            if (!schemaFile.isFile) continue
            val refs = try {
                RimeDependencyResolver.scanSchemaRefs(schemaFile.readText(), null)
            } catch (e: IOException) {
                continue
            }
            for (dict in refs.reverseDicts) {
                if (!File(buildDir, "$dict.table.bin").exists()) missing.add(schemaId to dict)
            }
        }
        return missing
    }

    /** assets 文件（.xz 透明解压）与本地文件内容逐块比对（流式，避免大词典整读进内存）。 */
    private fun assetContentEquals(context: Context, assetPath: String, target: File): Boolean {
        return try {
            CompressedAssets.open(context, assetPath).use { assetStream ->
                java.io.FileInputStream(target).use { fileStream ->
                    val assetBuf = ByteArray(BUFFER_SIZE)
                    val fileBuf = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val nAsset = assetStream.read(assetBuf)
                        val nFile = fileStream.read(fileBuf)
                        if (nAsset != nFile) return false
                        if (nAsset < 0) return true
                        for (i in 0 until nAsset) {
                            if (assetBuf[i] != fileBuf[i]) return false
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    true
                }
            }
        } catch (_: IOException) {
            false
        }
    }

    private fun copyAssetsRecursively(
        context: Context,
        assetPath: String,
        targetDir: File,
        relativePath: String = "",
        disabled: Set<String> = BuiltinSeedState.disabledPackages(context),
    ): Boolean {
        val files = context.assets.list(assetPath)
        
        if (files.isNullOrEmpty()) {
            return false
        }
        
        var copiedAny = false
        
        for (fileName in files) {
            val fullAssetPath = "$assetPath/$fileName"
            // .xz 资产写入 rime 目录时使用逻辑文件名（去掉 .xz）并透明解压。
            val logicalName = CompressedAssets.logicalName(fileName)
            val targetFile = File(targetDir, logicalName)
            val relPath = if (relativePath.isEmpty()) logicalName else "$relativePath/$logicalName"
            
            try {
                val subFiles = context.assets.list(fullAssetPath)
                if (!subFiles.isNullOrEmpty()) {
                    if (!targetFile.exists()) {
                        targetFile.mkdirs()
                    }
                    if (copyAssetsRecursively(context, fullAssetPath, targetFile, relPath, disabled)) {
                        copiedAny = true
                    }
                } else if (
                    logicalName.endsWith(".yaml") || logicalName.endsWith(".lua") ||
                    logicalName.endsWith(".txt") || logicalName.endsWith(".json") ||
                    logicalName.endsWith(".db")
                ) {
                    // 除 yaml/lua 外，OpenCC 词典（.txt/.json/.ocd2）与 lua 数据（.db）也必须随
                    // assets 同步到用户 rime 目录，否则 simplifier 找不到 s2t.json/词典，
                    // 简繁切换会静默失效。
                    if (BuiltinPackages.packageFor(relPath) in disabled) {
                        // 已卸载包默认跳过；但九键包仍启用时 rime_ice 词库是它的依赖，
                        // 缺失时补回（已有内容不动，避免覆盖用户或第三方修改）。
                        if (BuiltinPackages.isSkippedAsset(relPath, disabled)) continue
                        if (targetFile.isFile && targetFile.length() > 0L) continue
                        copyAssetFile(context, fullAssetPath, targetFile)
                        copiedAny = true
                        continue
                    }
                    val needsCopy = !targetFile.exists() ||
                        !assetContentEquals(context, fullAssetPath, targetFile)
                    if (needsCopy) {
                        copyAssetFile(context, fullAssetPath, targetFile)
                        copiedAny = true
                    }
                }
            } catch (e: IOException) {
                FileLogger.e(TAG, "Failed to process: $fullAssetPath", e)
            }
        }
        
        return copiedAny
    }
    
    private fun copyAssetFile(context: Context, assetPath: String, targetFile: File) {
        try {
            if (targetFile.exists() && targetFile.name.contains("custom")) {
                return
            }

            targetFile.parentFile?.mkdirs()
            CompressedAssets.open(context, assetPath).use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            }
        } catch (e: IOException) {
            FileLogger.e(TAG, "Failed to copy: $assetPath", e)
        }
    }

    private fun migrateOldStructure(context: Context, rimeDir: File) {
        val oldSharedDir = File(context.filesDir, "rime/shared")
        val oldUserDir = File(context.filesDir, "rime/user")
        
        if (!oldSharedDir.exists() && !oldUserDir.exists()) return
        
        Log.i(TAG, "Migrating old rime directory structure to single rime/ dir...")
        
        if (!rimeDir.exists()) rimeDir.mkdirs()
        
        // 迁移 user 数据（用户配置、build 产物、userdb）
        if (oldUserDir.exists()) {
            oldUserDir.listFiles()?.forEach { file ->
                val target = File(rimeDir, file.name)
                if (!target.exists()) {
                    file.renameTo(target)
                }
            }
        }
        
        // 迁移 shared 数据（方案文件）
        if (oldSharedDir.exists()) {
            oldSharedDir.listFiles()?.forEach { file ->
                val target = File(rimeDir, file.name)
                if (!target.exists()) {
                    file.renameTo(target)
                }
            }
        }
        
        // 删除旧目录
        oldSharedDir.deleteRecursively()
        oldUserDir.deleteRecursively()
        
        Log.i(TAG, "Migration complete")
    }

    /** 迁移旧版 market 目录（rime/market/ → market/）。 */
    private fun migrateOldMarketDir(context: Context) {
        val oldMarket = File(context.filesDir, "rime/market")
        if (!oldMarket.exists()) return

        val newMarket = SchemaManager.getMarketDir(context)
        if (!newMarket.exists()) {
            // 新位置不存在，直接重命名
            if (oldMarket.renameTo(newMarket)) {
                Log.i(TAG, "Migrated rime/market/ -> market/")
            } else {
                FileLogger.w(TAG, "Failed to rename rime/market/ to market/")
            }
        } else {
            // 新位置已存在，逐项合并
            oldMarket.listFiles()?.forEach { sub ->
                val target = File(newMarket, sub.name)
                if (!target.exists()) {
                    sub.renameTo(target)
                }
            }
            oldMarket.deleteRecursively()
            Log.i(TAG, "Merged rime/market/ into market/")
        }
    }

}
