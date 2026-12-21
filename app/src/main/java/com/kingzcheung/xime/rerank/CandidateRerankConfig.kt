package com.kingzcheung.xime.rerank

import android.content.Context
import android.provider.Settings
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.model.ModelStorage
import com.kingzcheung.xime.settings.SettingsPreferences
import java.io.File

object CandidateRerankConfig {
    const val MODEL_ID = "candidate-rerank"
    const val MODEL_FILE = "model.mnn"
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
 * 训练完成后放到 files/models/candidate-rerank/model.mnn，由后续会话补齐 reader/适配器；
 * 当前 [open] 返回 null，重排流程保持 Rime 原序。
 */
object CandidateRerankModelSlot {
    fun modelDir(context: Context): File = ModelStorage.getModelDir(context, CandidateRerankConfig.MODEL_ID)
    fun modelFile(context: Context): File = File(modelDir(context), CandidateRerankConfig.MODEL_FILE)
    fun isModelFilePresent(context: Context): Boolean = modelFile(context).let { it.isFile && it.length() > 0L }
    fun open(context: Context): CandidateRerankModel? = null
}
