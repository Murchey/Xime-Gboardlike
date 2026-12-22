package com.kingzcheung.xime.rerank

import android.content.Context
import android.provider.Settings
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.association.MnnPredictionEngine
import com.kingzcheung.xime.model.ModelStorage
import com.kingzcheung.xime.personalngram.PersonalNgramPreferences
import com.kingzcheung.xime.personalngram.PersonalNgramRepository
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import java.io.File

object CandidateRerankConfig {
    const val MODEL_ID = "candidate-rerank"
    const val MODEL_FILE = "model.mnn"
    const val VOCAB_FILE = "vocab.json"
    const val MAX_SENTENCES = 4
    /** Rime Poet 的相邻候选相对权重截断阈值；默认 0.1 时常见输入只产出一句。 */
    const val SENTENCE_CUTOFF_THRESHOLD = 0.5
    const val MAX_PRECEDING_CHARS = 24
    const val PAUSE_DELAY_MS = 380L
    /** adb 调试开关（仅 debug 构建读取）：settings put global xime_candidate_rerank_experiment 1 */
    const val DEBUG_OVERRIDE_KEY = "xime_candidate_rerank_experiment"
}

/** 真机灰度/开发期入口：偏好默认关闭；debug 下可用 Settings.Global 强制打开实验重排。 */
object CandidateRerankActivation {
    fun isEnabled(context: Context): Boolean {
        if (SettingsPreferences.isCandidateRerankEnabled(context)) return true
        if (PersonalNgramPreferences.isRerankEnabled(context) && PersonalNgramRepository.hasModel(context)) return true
        if (!BuildConfig.DEBUG) return false
        return runCatching {
            Settings.Global.getInt(context.contentResolver, CandidateRerankConfig.DEBUG_OVERRIDE_KEY, 0) == 1
        }.getOrDefault(false)
    }
}

interface CandidateRerankModel {
    /** key = 当前候选页 index，value = 模型分数（越大越靠前）；无有效分数返回 null。 */
    fun score(request: CandidateRerankModelRequest): Map<Int, Double>?
}

data class CandidateRerankModelRequest(
    val page: RerankPage,
    val context: RerankRequestContext,
)

/**
 * 未来自训 MNN 候选重排器的固定槽位，不随 APK 内置任何模型文件。
 * 运行时文件：files/models/candidate-rerank/model.mnn + vocab.json。
 * [warmUpAsync] 在后台加载；未就绪或加载失败时 [open] 返回 null，重排回退 Rime 原序。
 */
object CandidateRerankModelSlot {
    private const val TAG = "CandidateRerankModelSlot"

    @Volatile
    private var loadedModel: CandidateRerankModel? = null

    @Volatile
    private var loading = false

    fun modelDir(context: Context): File = ModelStorage.getModelDir(context, CandidateRerankConfig.MODEL_ID)
    fun modelFile(context: Context): File = File(modelDir(context), CandidateRerankConfig.MODEL_FILE)
    fun vocabFile(context: Context): File = File(modelDir(context), CandidateRerankConfig.VOCAB_FILE)

    fun isModelFilePresent(context: Context): Boolean {
        val model = modelFile(context)
        val vocab = vocabFile(context)
        return model.isFile && model.length() > 0L && vocab.isFile && vocab.length() > 0L
    }

    fun open(context: Context): CandidateRerankModel? = loadedModel

    /** 仅在实验启用时后台预热；不阻塞按键线程，也不下载/复制任何模型。 */
    fun warmUpAsync(context: Context) {
        if (!CandidateRerankActivation.isEnabled(context)) return
        if (loadedModel != null || loading) return
        synchronized(this) {
            if (loadedModel != null || loading) return
            loading = true
        }
        val appContext = context.applicationContext
        Thread({
            var model: CandidateRerankModel? = null
            try {
                model = load(appContext)
            } catch (t: Throwable) {
                FileLogger.w(TAG, "candidate rerank model load failed: ${t.message}")
            } finally {
                loadedModel = model
                loading = false
            }
            if (model != null) {
                FileLogger.i(TAG, "candidate rerank MNN model ready")
            } else {
                FileLogger.w(TAG, "candidate rerank model unavailable; keep Rime order")
            }
        }, "candidate-rerank-load").apply { isDaemon = true }.start()
    }

    private fun load(context: Context): CandidateRerankModel? {
        val modelFile = modelFile(context)
        val vocabFile = vocabFile(context)
        if (!isModelFilePresent(context)) {
            FileLogger.w(TAG, "slot files missing: ${modelFile.absolutePath} / ${vocabFile.absolutePath}")
            return null
        }
        if (!MnnPredictionEngine.loadNativeLibrary(context)) {
            FileLogger.w(TAG, "libmnn_jni unavailable")
            return null
        }
        val vocabulary = RerankVocabulary.fromJson(vocabFile.readText(Charsets.UTF_8)) ?: run {
            FileLogger.w(TAG, "vocab.json invalid")
            return null
        }
        if (!RerankMnnNative.load(modelFile.absolutePath)) {
            FileLogger.w(TAG, "MNN model rejected: ${modelFile.absolutePath}")
            return null
        }
        val vocabSize = vocabulary.words.size + vocabulary.chars.size
        if (vocabulary.continuousStream) {
            FileLogger.i(TAG, "predictive-lm ready vocab=$vocabSize")
            return RerankPredictiveLmModel(vocabulary)
        }
        FileLogger.i(TAG, "word-lm ready vocab=$vocabSize maxWordChars=${vocabulary.maxWordChars}")
        return RerankWordLmModel(vocabulary)
    }
}
