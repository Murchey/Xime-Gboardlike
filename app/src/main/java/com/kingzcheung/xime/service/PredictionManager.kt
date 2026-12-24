package com.kingzcheung.xime.service

import android.content.Context
import android.util.Log
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.association.AssociationService
import com.kingzcheung.xime.association.BuiltinWordPredictEngine
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.plugin.ExtensionManager
import com.kingzcheung.xime.settings.PredictionSourcePreferences
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PredictionManager(
    private val context: Context,
    private val serviceScope: CoroutineScope,
    private val onPredictionResult: (List<String>) -> Unit,
) {
    companion object {
        private const val TAG = "PredictionManager"
        private const val MAX_CONTEXT_LENGTH = 96
        const val MAX_ASSOCIATION_COUNT = 20

        /**
         * 联想上下文是否值得推理：最后一个字符必须是**文字**（汉字/字母），数字结尾不推理。
         *
         * 空格、标点、表情本身不承载语义——若照常推理，模型对 " "、"，" 这类输入
         * 同样会吐出一批候选，于是空按个空格或刚打完句号，候选栏就凭空冒出与前文
         * 无关的联想词。这类上屏只清空候选栏，不触发推理（upstream: 8cc277e9）。
         *
         * 数字结尾同理排除（「2024」「第3」「12.5」）：后面接的通常是单位、量词或下一句，
         * 字符级模型给的多是虚词，纯属噪音，还会把刚输完的号码/金额候选栏弄乱。
         * 注意 [Character.isLetter] 对全角数字「１」同样返回 false，无需单独判断。
         */
        internal fun isValidPredictionContext(text: String): Boolean =
            com.kingzcheung.xime.association.AssociationContextPolicy.isValid(text)
    }
    
    private var _lastCommittedText = ""
    @Volatile private var englishNextWordEngine: EnglishNextWordEngine? = null
    val lastCommittedText: String get() = _lastCommittedText

    /**
     * 预测请求代际号：退格/清空等改变上下文的操作调用 [invalidatePendingPredictions]，
     * 使所有在途的异步预测结果失效。否则长按退格删除时，旧的联想结果会迟到并反复
     * 回填 associationCandidates，候选栏在"显示联想词 ↔ 空"之间闪动（一闪一闪）。
     */
    private var requestEpoch = 0L

    fun invalidatePendingPredictions() {
        requestEpoch++
    }

    /**
     * 单次联想抑制标志：联想候选上屏（点击/空格）前置位，使 commitText 触发的下一轮
     * 自动推理被跳过并清空联想候选（候选栏干净），等待用户下一次真实输入。
     * 连续联想模式不置位——commitText 的自动推理即为"一直上屏一直推理"。
     */
    @Volatile
    private var suppressNextPrediction = false

    fun suppressNextPredictionOnce() {
        suppressNextPrediction = true
    }
    
    fun appendCommittedText(text: String) {
        _lastCommittedText = (_lastCommittedText + text).takeLast(MAX_CONTEXT_LENGTH)
    }
    
    fun clearCommittedText() {
        _lastCommittedText = ""
    }
    
    fun deleteLastChar() {
        if (_lastCommittedText.isNotEmpty()) {
            _lastCommittedText = _lastCommittedText.dropLast(1)
        }
    }
    
    fun initialize() {
        FileLogger.i(TAG, "Initializing association system")
        
        serviceScope.launch(Dispatchers.IO) {
            try {
                val trieInit = AssociationService.initialize(context)
                if (trieInit) {
                    FileLogger.i(TAG, "Trie association service initialized")
                } else {
                    FileLogger.w(TAG, "Trie association service initialization failed")
                }
                
                if (!ExtensionManager.isInitialized()) {
                    FileLogger.d(TAG, "ExtensionManager not initialized, initializing...")
                    ExtensionManager.initialize(context)
                }
                
                if (SettingsPreferences.isSmartPredictionEnabled(context)) {
                    if (usesBuiltinSource()) {
                        // 内置词级库：只 mmap 一个数据文件，不加载 MNN，也不碰 MNN 的模型槽位。
                        val ready = BuiltinWordPredictEngine.isAvailable(context)
                        FileLogger.i(TAG, "Built-in word prediction ready: $ready")
                    } else {
                        try {
                            val initialized = AssociationManager.initialize(context)
                            if (initialized) {
                                FileLogger.i(TAG, "Smart prediction initialized")
                            } else {
                                FileLogger.w(TAG, "Smart prediction initialization failed")
                            }
                        } catch (e: Exception) {
                            FileLogger.e(TAG, "Failed to initialize smart prediction: ${e.message}")
                        }
                    }
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Failed to initialize association system: ${e.message}")
            }
        }
    }
    
    fun getPrediction(contextText: String) {
        // 单次联想：消费抑制标志——联想上屏引发的本轮推理不执行，回调空结果清空候选栏
        if (suppressNextPrediction) {
            suppressNextPrediction = false
            onPredictionResult(emptyList())
            return
        }

        if (!isValidPredictionContext(contextText)) {
            // 上下文为空，或以空白/标点/表情结尾（空按空格、刚上屏句号）：不推理，
            // 作废在途结果并立刻清空候选栏——否则旧的联想词会残留到下一次输入。
            invalidatePendingPredictions()
            onPredictionResult(emptyList())
            return
        }
        
        if (!SettingsPreferences.isSmartPredictionEnabled(context)) {
            onPredictionResult(emptyList())
            return
        }
        
        if (usesBuiltinSource()) {
            predictWithBuiltin(contextText)
            return
        }

        val epoch = requestEpoch
        serviceScope.launch {
            try {
                if (!AssociationManager.isInitialized()) {
                    val initSuccess = withContext(Dispatchers.IO) {
                        AssociationManager.initialize(context)
                    }
                    if (!initSuccess) {
                        Log.e(TAG, "Failed to initialize AssociationManager")
                        withContext(Dispatchers.Main) {
                            if (epoch == requestEpoch) {
                                onPredictionResult(emptyList())
                            }
                        }
                        return@launch
                    }
                }
                
                val candidates = AssociationManager.predict(contextText, MAX_ASSOCIATION_COUNT)

                withContext(Dispatchers.Main) {
                    // 代际过期说明上下文已被退格/清空修改，丢弃过期结果避免候选栏闪动
                    if (epoch == requestEpoch) {
                        onPredictionResult(candidates.map { it.text })
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Prediction failed", e)
                withContext(Dispatchers.Main) {
                    if (epoch == requestEpoch) {
                        onPredictionResult(emptyList())
                    }
                }
            }
        }
    }
    
    /**
     * 内置词级库的查询：纯本地 mmap + 精确匹配，耗时可忽略，但仍在后台线程执行，
     * 保持与 MNN 分支相同的「异步 + 代际校验 + 主线程回填」时序，避免候选栏闪烁。
     * 内置库不可用（资产缺失/占位文件损坏）时静默回退到模型联想。
     */
    private fun predictWithBuiltin(contextText: String) {
        val epoch = requestEpoch
        serviceScope.launch {
            val ready = withContext(Dispatchers.IO) { BuiltinWordPredictEngine.isAvailable(context) }
            if (!ready) {
                // 回退：保持用户选择不变，只是本次用模型结果（模型未装则为空）。
                fallbackToModel(contextText, epoch)
                return@launch
            }
            val candidates = withContext(Dispatchers.IO) {
                BuiltinWordPredictEngine.predict(contextText, MAX_ASSOCIATION_COUNT)
            }
            withContext(Dispatchers.Main) {
                if (epoch == requestEpoch) {
                    onPredictionResult(candidates.map { it.text })
                }
            }
        }
    }

    private suspend fun fallbackToModel(contextText: String, epoch: Long) {
        try {
            if (!AssociationManager.isInitialized()) {
                val ok = withContext(Dispatchers.IO) { AssociationManager.initialize(context) }
                if (!ok) {
                    withContext(Dispatchers.Main) {
                        if (epoch == requestEpoch) onPredictionResult(emptyList())
                    }
                    return
                }
            }
            val candidates = AssociationManager.predict(contextText, MAX_ASSOCIATION_COUNT)
            withContext(Dispatchers.Main) {
                if (epoch == requestEpoch) onPredictionResult(candidates.map { it.text })
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "Fallback prediction failed: ${e.message}")
            withContext(Dispatchers.Main) {
                if (epoch == requestEpoch) onPredictionResult(emptyList())
            }
        }
    }

    private fun usesBuiltinSource(): Boolean =
        PredictionSourcePreferences.isBuiltin(context)

    fun recordInput(text: String) {
        if (SettingsPreferences.isPrivacyInputEnabled(context)) return
        if (SettingsPreferences.isSmartPredictionEnabled(context) && AssociationManager.isInitialized()) {
            AssociationManager.recordInput(text)
        }
    }
    
    fun recordInputPair(lastChar: String, candidate: String) {
        if (SettingsPreferences.isPrivacyInputEnabled(context)) return
        if (SettingsPreferences.isSmartPredictionEnabled(context) && AssociationManager.isInitialized()) {
            AssociationManager.recordInput(lastChar + candidate)
        }
    }
    
    suspend fun getEnglishAssociations(text: String, limit: Int = MAX_ASSOCIATION_COUNT): List<String> {
        if (!SettingsPreferences.isSmartPredictionEnabled(context) || !SettingsPreferences.isEnglishSuggestionsEnabled(context)) return emptyList()
        if (!PredictionSourcePreferences.isEnglishBuiltin(context)) {
            return try {
                if (!ensureEnglishMnnReady()) return emptyList()
                val raw = AssociationManager.predict(text, limit * 2).map { it.text }
                EnglishAssociationPolicy.fromMnn(raw, limit, requiredPrefix = text).map {
                    matchEnglishPrefixCase(text, it)
                }
            } catch (e: Exception) {
                Log.e(TAG, "English MNN completion failed", e)
                emptyList()
            }
        }
        return try {
            AssociationService.getAssociations(context, text, true, limit).map {
                matchEnglishPrefixCase(text, it)
            }
        } catch (e: Exception) {
            Log.e(TAG, "English association failed", e)
            emptyList()
        }
    }

    internal fun matchEnglishPrefixCase(prefix: String, candidate: String): String =
        EnglishCompletionCase.matchPrefixCase(prefix, candidate)

    internal suspend fun getEnglishNextWords(text: String): List<String> = withContext(Dispatchers.IO) {
        if (!SettingsPreferences.isSmartPredictionEnabled(context) || !SettingsPreferences.isEnglishSuggestionsEnabled(context)) return@withContext emptyList()
        if (!PredictionSourcePreferences.isEnglishBuiltin(context)) {
            return@withContext runCatching {
                if (!ensureEnglishMnnReady()) return@runCatching emptyList()
                val raw = AssociationManager.predict(text, MAX_ASSOCIATION_COUNT * 2).map { it.text }
                EnglishAssociationPolicy.fromMnn(raw, MAX_ASSOCIATION_COUNT)
            }.getOrDefault(emptyList())
        }
        runCatching {
            val engine = englishNextWordEngine ?: context.assets.open(EnglishNextWordEngine.ASSET_NAME).bufferedReader().use { reader ->
                EnglishNextWordEngine.fromLines(reader.readLines()).also { englishNextWordEngine = it }
            }
            engine.predict(text)
        }.getOrDefault(emptyList())
    }

    /** 英文来源选 MNN 时按需加载共享模型槽；中文来源选内置不影响英文模型联想。 */
    private suspend fun ensureEnglishMnnReady(): Boolean =
        AssociationManager.isInitialized() || AssociationManager.initialize(context)
    
    suspend fun getChineseAssociations(text: String, limit: Int = MAX_ASSOCIATION_COUNT): List<String> {
        // 与自动推理同口径：空白/标点结尾不预测（供插件等外部调用方复用）
        if (!isValidPredictionContext(text)) return emptyList()
        if (usesBuiltinSource()) {
            val builtin = withContext(Dispatchers.IO) {
                if (BuiltinWordPredictEngine.isAvailable(context)) {
                    BuiltinWordPredictEngine.predict(text, limit).map { it.text }
                } else {
                    null
                }
            }
            if (builtin != null) return builtin
        }
        return try {
            if (!AssociationManager.isInitialized()) {
                AssociationManager.initialize(context)
            }
            
            val candidates = AssociationManager.predict(text, limit)
            candidates.map { it.text }
        } catch (e: Exception) {
            Log.e(TAG, "Chinese association failed", e)
            emptyList()
        }
    }
}
