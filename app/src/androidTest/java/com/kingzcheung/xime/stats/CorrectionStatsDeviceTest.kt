package com.kingzcheung.xime.stats

import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.correction.CorrectionNative
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.settings.PrivacyInput
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 隔离包 *.rankqa 的真机纠错统计回归：真实纠错码 → TypingStats → 导出恢复。 */
@RunWith(AndroidJUnit4::class)
class CorrectionStatsDeviceTest {
    private lateinit var context: Context
    private var originalStats: String? = null
    private var statsEnabled = true
    private var privacyEnabled = false
    private val engine: RimeEngine get() = RimeEngine.getInstance()

    @Before
    fun setUp() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("仅隔离包 *.rankqa 执行，实际=${target.packageName}", target.packageName.endsWith(".rankqa"))
        context = target
        awaitReadyEngine()
        statsEnabled = TypingStats.isEnabled(context)
        privacyEnabled = PrivacyInput.isEnabled(context)
        originalStats = TypingStats.exportText(context)
    }

    @After
    fun tearDown() {
        if (!::context.isInitialized || !context.packageName.endsWith(".rankqa")) return
        runCatching {
            val original = originalStats
            if (original == null || !TypingStats.replaceFromText(context, original)) TypingStats.clear(context)
        }
        runCatching { SettingsPreferences.setPrivacyInputEnabled(context, privacyEnabled) }
        runCatching { TypingStats.setEnabled(context, statsEnabled) }
        runCatching { CorrectionNative.clearTaps(); CorrectionNative.setEnabled(false) }
        runCatching { if (RimeEngine.isInitialized()) engine.clearComposition() }
    }

    @Test
    fun correctionPickCountsFixAndLetterPairAndRoundTrips() {
        try {
            TypingStats.setEnabled(context, true)
            SettingsPreferences.setPrivacyInputEnabled(context, false)
            assertTrue("非空合法 seed 应可写入", TypingStats.replaceFromText(context, SEED))

            val freq = CorrectionNative.ensureFreqTable(context)
            assertTrue("缺少纠错词频表", freq != null)
            CorrectionNative.setModelPaths("", freq!!)
            CorrectionNative.setEnabled(true)
            CorrectionNative.ensureSchemaPatch(SCHEMA, SchemaManager.getRimeDir(context).absolutePath)
            deploy()
            selectSchema(SCHEMA)
            CorrectionNative.setTaps(INPUT.toByteArray(), FloatArray(4) { Float.NaN }, FloatArray(4) { Float.NaN })
            assertTrue("setInput $INPUT 失败", engine.setInput(INPUT))
            val candidates = engine.getCandidatesWithComments().toList()
            val corrections = candidates.mapIndexedNotNull { index, candidate ->
                if (candidate.comment != CORRECTION) null else index to engine.getCandidateCorrectionCodes(index)
            }
            assertTrue(
                "wubi86 $INPUT 应产生纠错候选，实际=${candidates.map { it.text to it.comment }}",
                corrections.isNotEmpty(),
            )
            val codes = corrections.map { (index, pair) ->
                assertTrue("纠错候选缺少真实码: index=$index", pair != null)
                val (typed, corrected) = pair!!
                assertTrue("纠错码应非空且全为小写字母: $typed/$corrected", isLetters(typed) && isLetters(corrected))
                assertTrue("纠错候选的键入码与应得码应不同: $typed", typed != corrected)
                Triple(index, typed, corrected)
            }
            val chosen = codes.firstOrNull { TypingStatsData().wrongPairIndex(it.second, it.third) >= 0 }
            assertTrue("应有单字母差异的等长纠错条目: $codes", chosen != null)
            val (index, typed, intended) = chosen!!
            val pairIndex = TypingStatsData().wrongPairIndex(typed, intended)

            val before = TypingStats.snapshot(context)
            assertTrue("选中纠错候选失败", engine.selectCandidate(index))
            TypingStats.onCandidatePicked(index, CORRECTION, typed, intended)
            val corrected = TypingStats.snapshot(context)
            assertEquals(before.total[TypingStatsData.Day.PICKS] + 1, corrected.total[TypingStatsData.Day.PICKS])
            assertEquals(before.total[TypingStatsData.Day.CORRECTIONS] + 1, corrected.total[TypingStatsData.Day.CORRECTIONS])
            assertEquals(1L, corrected.fixes.sum() - before.fixes.sum())
            assertEquals(1L, corrected.wrongPairs[pairIndex] - before.wrongPairs[pairIndex])

            assertTrue("setInput $NORMAL_INPUT 失败", engine.setInput(NORMAL_INPUT))
            val normalCandidates = engine.getCandidatesWithComments().toList()
            val normalIndex = normalCandidates.indexOfFirst { it.comment != CORRECTION }
            assertTrue("应有普通候选: ${normalCandidates.map { it.text to it.comment }}", normalIndex >= 0)
            val normalComment = normalCandidates[normalIndex].comment.ifEmpty { NORMAL_INPUT }
            TypingStats.onCandidatePicked(normalIndex, normalComment, NORMAL_INPUT, "")
            val normalAfter = TypingStats.snapshot(context)
            assertEquals(corrected.total[TypingStatsData.Day.PICKS] + 1, normalAfter.total[TypingStatsData.Day.PICKS])
            assertEquals(corrected.total[TypingStatsData.Day.CORRECTIONS], normalAfter.total[TypingStatsData.Day.CORRECTIONS])
            assertTrue("普通注释不应计入纠错类型", corrected.fixes.contentEquals(normalAfter.fixes))
            assertTrue("普通注释不应计入字母对", corrected.wrongPairs.contentEquals(normalAfter.wrongPairs))

            SettingsPreferences.setPrivacyInputEnabled(context, true)
            val privacyBefore = TypingStats.snapshot(context)
            TypingStats.onCandidatePicked(index, CORRECTION, typed, intended)
            val privacyAfter = TypingStats.snapshot(context)
            assertTrue("隐私输入不应计入候选选择", privacyBefore.total.contentEquals(privacyAfter.total))
            assertTrue("隐私输入不应计入纠错类型", privacyBefore.fixes.contentEquals(privacyAfter.fixes))
            assertTrue("隐私输入不应计入字母对", privacyBefore.wrongPairs.contentEquals(privacyAfter.wrongPairs))
            SettingsPreferences.setPrivacyInputEnabled(context, false)

            val exported = TypingStats.exportText(context)
            val decoded = TypingStatsData.decode(exported)
            assertTrue("导出应保留纠错类型", privacyAfter.fixes.contentEquals(decoded.fixes))
            assertTrue("导出应保留字母对", privacyAfter.wrongPairs.contentEquals(decoded.wrongPairs))
            assertTrue("导出应保留累计计数", privacyAfter.total.contentEquals(decoded.total))
            assertTrue("导出应包含纠错类型增长", decoded.fixes.sum() > before.fixes.sum())
            assertTrue("导出应包含字母对增长", decoded.wrongPairs[pairIndex] > before.wrongPairs[pairIndex])
            assertTrue("导出文本应可恢复", TypingStats.replaceFromText(context, exported))
            val round = TypingStats.snapshot(context)
            assertTrue("恢复后的纠错类型应一致", round.fixes.contentEquals(decoded.fixes))
            assertTrue("恢复后的字母对应一致", round.wrongPairs.contentEquals(decoded.wrongPairs))
            assertTrue("恢复后的累计计数应一致", round.total.contentEquals(decoded.total))
            println("CorrectionStatsDeviceTest picked=${candidates[index].text} codes=$typed/$intended pair=$pairIndex")
        } finally {
            runCatching { SettingsPreferences.setPrivacyInputEnabled(context, false) }
        }
    }

    private fun isLetters(value: String): Boolean = value.isNotEmpty() && value.all { it in 'a'..'z' }

    private fun deploy() {
        val deadline = SystemClock.uptimeMillis() + 120_000L
        while (SystemClock.uptimeMillis() < deadline) {
            if (!engine.isMaintaining() && engine.deploy()) return
            SystemClock.sleep(250)
        }
        throw AssertionError("部署 $SCHEMA 纠错补丁失败")
    }

    private fun selectSchema(schemaId: String) {
        val deadline = SystemClock.uptimeMillis() + 120_000L
        while (SystemClock.uptimeMillis() < deadline) {
            if (!engine.isMaintaining() && engine.ensureSession(remaining(deadline)) &&
                engine.switchSchema(schemaId) && engine.getCurrentSchema() == schemaId
            ) {
                engine.setOption("ascii_mode", false)
                engine.clearComposition()
                return
            }
            SystemClock.sleep(200)
        }
        throw AssertionError("无法切换方案 $schemaId，当前=${engine.getCurrentSchema()}")
    }

    private fun awaitReadyEngine() {
        val deadline = SystemClock.uptimeMillis() + 240_000L
        while (!RimeEngine.isInitialized() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
        assertTrue("Application 应完成后台 RimeEngine 初始化", RimeEngine.isInitialized())
        val start = SystemClock.uptimeMillis()
        var quietSince = 0L
        while (SystemClock.uptimeMillis() < deadline) {
            val now = SystemClock.uptimeMillis()
            if (engine.isMaintaining()) { quietSince = 0L; SystemClock.sleep(200); continue }
            if (quietSince == 0L) quietSince = now
            if (now - quietSince >= 1_500L) {
                val settled = SettingsPreferences.isDeploymentDone(context) ||
                    SettingsPreferences.getDeploymentHash(context).isNotEmpty()
                if ((settled || now - start >= 30_000L) && engine.ensureSession(remaining(deadline))) return
            }
            SystemClock.sleep(150)
        }
        throw AssertionError("等待 Application 后台初始化/部署稳定超时")
    }

    private fun remaining(deadline: Long): Long = (deadline - SystemClock.uptimeMillis()).coerceAtLeast(1_500L)

    companion object {
        private const val SCHEMA = "wubi86"
        private const val INPUT = "upwh"
        private const val NORMAL_INPUT = "ypwh"
        private const val CORRECTION = "纠错"
        private const val SEED = "v=1\ntotal=1\n"
    }
}
