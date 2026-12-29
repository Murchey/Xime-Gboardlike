package com.kingzcheung.xime.service

import android.os.Handler
import android.os.Looper
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.personalngram.PersonalNgramRerank
import com.kingzcheung.xime.rerank.CandidateRerankActivation
import com.kingzcheung.xime.rerank.CandidateRerankConfig
import com.kingzcheung.xime.rerank.CandidateRerankEngine
import com.kingzcheung.xime.rerank.CandidateRerankModel
import com.kingzcheung.xime.rerank.CandidateRerankModelRequest
import com.kingzcheung.xime.rerank.CandidateRerankModelSlot
import com.kingzcheung.xime.rerank.CandidateRerankPresentation
import com.kingzcheung.xime.rerank.RerankContextFactory
import com.kingzcheung.xime.rerank.RerankFusionWeights
import com.kingzcheung.xime.rerank.RerankPage
import com.kingzcheung.xime.rerank.RerankPageParser
import com.kingzcheung.xime.rerank.RerankRequestContext
import com.kingzcheung.xime.rime.RimeCandidate
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.isHandwritingSchema
import com.kingzcheung.xime.ui.keyboard.isStrokeSchema
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.util.FileLogger
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 整句 n-best 重排入口（不做 I/O 持久化）。
 * - 输入：Rime 原页候选顺序，与原生 [com.kingzcheung.xime.rime.RimeEngine.getRerankPageJson] 同页同序；
 * - 输出：给展示层的候选 + 平行 CandidateAction（每项映射回 Rime 原页索引）；
 * - 任何不满足条件或异常都返回 null，由调用方保持 Rime 原候选与原动作。
 * - 仅在非 T9、非手写/笔画、非密码输入、隐私输入关闭、功能启用时运行。
 * - 停顿后（约 380ms 无新候选）低门槛再评一次；只有展示态仍与上次一致才替换候选。
 */
internal class CandidateRerankCoordinator(private val service: XimeInputMethodService) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pauseToken = AtomicLong(0)

    fun rerank(engineCandidates: List<RimeCandidate>, input: String, isPaused: Boolean = false): CandidateTransformResult? =
        rerankInternal(engineCandidates, input, isPaused, allowPause = !isPaused)

    fun cancelPauseRefresh() {
        pauseToken.incrementAndGet()
    }

    private fun rerankInternal(
        engineCandidates: List<RimeCandidate>,
        input: String,
        isPaused: Boolean,
        allowPause: Boolean,
    ): CandidateTransformResult? {
        if (!isEnabled()) return null
        if (input.isEmpty() || engineCandidates.isEmpty()) return null
        val schema = service.uiState.value.currentSchemaId
        if (isT9Schema(schema) || isHandwritingSchema(schema) || isStrokeSchema(schema)) return null
        if (service.isSecretEditor()) return null
        if (SettingsPreferences.isPrivacyInputEnabled(service)) return null
        return try {
            val json = service.rimeEngine.getRerankPageJson()
            if (json.isBlank()) {
                FileLogger.d(TAG, "native snapshot empty inputLen=${input.length} engine=${engineCandidates.size} paused=$isPaused")
                return null
            }
            val page = RerankPageParser.parse(json)
            if (page == null) {
                FileLogger.w(TAG, "snapshot parse failed jsonLen=${json.length} inputLen=${input.length} paused=$isPaused")
                return null
            }
            if (!matches(engineCandidates, page)) {
                FileLogger.d(TAG, "snapshot mismatch: page=${page.candidates.size} engine=${engineCandidates.size}")
                return null
            }
            val preceding = runCatching { service.glidePrecedingText() }.getOrDefault("")
            val context = RerankContextFactory.build(preceding, input, schema, isPaused)
            val model = CandidateRerankModelSlot.open(service)
            val sentenceCount = page.sentenceIndices.size
            val personalScores = if (sentenceCount >= 2) {
                PersonalNgramRerank.scores(
                    service,
                    page.candidates.filter { it.isSentence && it.words.isNotEmpty() }.map { it.index to it.text },
                )
            } else null
            val modelStartNs = System.nanoTime()
            // MNN 词级 GRU 在热按键路径单次约 35–70ms：只在停顿重评时调用模型；
            // 热路径仍保留纯规则基线，避免拖慢按键。
            val useModel = model != null && sentenceCount >= 2 && isPaused
            val modelScores = if (useModel) loadModelScores(model, page, context) else null
            val modelElapsedMs = (System.nanoTime() - modelStartNs) / 1_000_000.0
            val modelFailed = useModel && modelScores == null
            val order = if (modelFailed) null else CandidateRerankEngine.order(page, context, modelScores, RerankFusionWeights(), personalScores)
            if (BuildConfig.DEBUG) {
                val scoreText = modelScores?.let { scores ->
                    page.sentenceIndices.joinToString(",") { idx ->
                        "$idx:" + String.format(Locale.US, "%.4f", scores[idx])
                    }
                } ?: "none"
                val orderText = order?.let { indices ->
                    val head = indices.take(8).joinToString(",")
                    if (indices.size > 8) "$head,..." else head
                } ?: "none"
                val personalText = personalScores?.let { scores ->
                    page.sentenceIndices.joinToString(",") { idx ->
                        "$idx:" + String.format(Locale.US, "%.4f", scores[idx] ?: Double.NaN)
                    }
                } ?: "none"
                FileLogger.d(
                    TAG,
                    "snapshot candidates=${page.candidates.size} sentences=${page.sentenceIndices.size} " +
                        "words=${page.candidates.sumOf { it.words.size }} start=${context.isSentenceStart} " +
                        "paused=$isPaused model=${model != null} modelUsed=$useModel modelFailed=$modelFailed changed=${order != null} " +
                        "modelMs=${String.format(Locale.US, "%.1f", modelElapsedMs)} " +
                        "scores=[$scoreText] personal=[$personalText] order=[$orderText]"
                )
            }
            val display = order?.let { CandidateRerankPresentation.apply(engineCandidates, it) }
            val result = display?.let {
                CandidateTransformResult(it.candidates, it.engineIndices.map { index -> CandidateAction.engine(index) })
            }
            if (allowPause && sentenceCount >= 2) {
                schedulePauseRefresh(
                    input = input,
                    schema = schema,
                    rawEngineCandidates = engineCandidates,
                    expectedCandidates = result?.candidates ?: engineCandidates,
                    expectedActions = result?.actions ?: emptyList(),
                )
            }
            result
        } catch (e: Throwable) {
            FileLogger.w(TAG, "candidate rerank skipped: ${e.message}")
            null
        }
    }

    private fun schedulePauseRefresh(
        input: String,
        schema: String,
        rawEngineCandidates: List<RimeCandidate>,
        expectedCandidates: List<RimeCandidate>,
        expectedActions: List<CandidateAction>,
    ) {
        val token = pauseToken.incrementAndGet()
        val expectedTexts = expectedCandidates.map { it.text }
        val expectedComments = expectedCandidates.map { it.comment }
        val expectedRaw = rawEngineCandidates.toList()
        mainHandler.postDelayed({
            if (token != pauseToken.get() || !isEnabled()) return@postDelayed
            if (service.uiState.value.currentSchemaId != schema || service.uiState.value.isAsciiMode) return@postDelayed
            if (!stateMatches(service.candidateState.value, input, expectedTexts, expectedComments, expectedActions)) return@postDelayed
            service.keyRouter.postRimeJob {
                try {
                    if (!isEnabled()) return@postRimeJob
                    if (!stateMatches(service.candidateState.value, input, expectedTexts, expectedComments, expectedActions)) {
                        return@postRimeJob
                    }
                    if (service.rimeEngine.getInput() != input) return@postRimeJob
                    val raw = service.rimeEngine.getCandidatesWithComments().toList()
                    if (raw != expectedRaw) return@postRimeJob
                    val reranked = rerankInternal(raw, input, isPaused = true, allowPause = false) ?: return@postRimeJob
                    withContext(Dispatchers.Main) {
                        val current = service.candidateState.value
                        if (!stateMatches(current, input, expectedTexts, expectedComments, expectedActions)) return@withContext
                        service.candidateState.value = current.copy(
                            candidates = reranked.candidates.map { it.text },
                            candidateComments = reranked.candidates.map { it.comment },
                            candidateActions = reranked.actions,
                        )
                    }
                } catch (e: Throwable) {
                    FileLogger.w(TAG, "paused rerank skipped: ${e.message}")
                }
            }
        }, CandidateRerankConfig.PAUSE_DELAY_MS)
    }

    private fun stateMatches(
        state: CandidateState,
        input: String,
        expectedTexts: List<String>,
        expectedComments: List<String>,
        expectedActions: List<CandidateAction>,
    ): Boolean = state.isComposing && state.inputText == input &&
        state.candidates == expectedTexts && state.candidateComments == expectedComments &&
        state.candidateActions == expectedActions

    private fun isEnabled(): Boolean = runCatching { CandidateRerankActivation.isEnabled(service) }.getOrDefault(false)

    private fun matches(engineCandidates: List<RimeCandidate>, page: RerankPage): Boolean {
        if (page.candidates.size != engineCandidates.size) return false
        return page.candidates.indices.all { i ->
            val c = page.candidates[i]
            c.index == i && c.text == engineCandidates[i].text && c.comment == engineCandidates[i].comment
        }
    }

    private fun loadModelScores(
        model: CandidateRerankModel?,
        page: RerankPage,
        context: RerankRequestContext,
    ): Map<Int, Double>? {
        if (model == null) return null
        return try {
            val scores = model.score(CandidateRerankModelRequest(page, context))
            if (scores == null) {
                FileLogger.w(TAG, "rerank model returned null; fallback")
                return null
            }
            val valid = page.sentenceIndices.all { scores[it]?.isFinite() == true }
            if (valid) scores else {
                FileLogger.w(TAG, "rerank model returned incomplete scores; fallback")
                null
            }
        } catch (e: Throwable) {
            FileLogger.w(TAG, "rerank model failed; fallback: ${e.message}")
            null
        }
    }

    private companion object {
        const val TAG = "CandidateRerank"
    }
}