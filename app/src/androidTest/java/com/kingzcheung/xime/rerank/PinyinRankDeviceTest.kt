package com.kingzcheung.xime.rerank

import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.rime.RimeCandidate
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.rime.RimeProcessResult
import com.kingzcheung.xime.settings.GramActivation
import com.kingzcheung.xime.settings.GridSchemaGenerator
import com.kingzcheung.xime.settings.GridSchemaInstaller
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 隔离包 *.rankqa 的 JNI 拼音前文排序设备验证；不写入用户库/学习数据，不覆盖 UI 交互。 */
@RunWith(AndroidJUnit4::class)
class PinyinRankDeviceTest {
    private lateinit var context: Context
    private val engine: RimeEngine get() = RimeEngine.getInstance()

    @Before
    fun setUp() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("仅隔离包 *.rankqa 执行，实际=${target.packageName}", target.packageName.endsWith(".rankqa"))
        context = target
        awaitReadyEngine()
    }

    @After
    fun tearDown() {
        if (!::context.isInitialized) return
        if (!context.packageName.endsWith(".rankqa")) return
        PinyinRankActivation.setPreferenceEnabled(context, false)
        if (RimeEngine.isInitialized()) {
            if (engine.getCurrentSchema() == "t9_pinyin") engine.t9ClearComposition(1)
            engine.clearComposition()
        }
    }

    private fun awaitReadyEngine(): RimeEngine {
        val start = SystemClock.uptimeMillis()
        val deadline = start + 240_000L
        while (!RimeEngine.isInitialized() && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(100)
        }
        assertTrue("Application 应完成后台 RimeEngine 初始化", RimeEngine.isInitialized())
        val engine = RimeEngine.getInstance()
        var quietSince = 0L
        while (SystemClock.uptimeMillis() < deadline) {
            val now = SystemClock.uptimeMillis()
            if (engine.isMaintaining()) {
                quietSince = 0L
                SystemClock.sleep(200)
                continue
            }
            if (quietSince == 0L) quietSince = now
            if (now - quietSince >= 1_500L) {
                val settled = SettingsPreferences.isDeploymentDone(context) ||
                    SettingsPreferences.getDeploymentHash(context).isNotEmpty()
                if (settled || now - start >= 30_000L) {
                    if (engine.ensureSession(remaining(deadline))) return engine
                }
            }
            SystemClock.sleep(150)
        }
        throw AssertionError("等待 Application 后台初始化/部署稳定超时")
    }

    private fun remaining(deadline: Long): Long =
        (deadline - SystemClock.uptimeMillis()).coerceAtLeast(1_000L)

    private fun selectSchema(schemaId: String) {
        val deadline = SystemClock.uptimeMillis() + 120_000L
        while (SystemClock.uptimeMillis() < deadline) {
            if (!engine.isMaintaining() &&
                engine.ensureSession(remaining(deadline)) &&
                engine.switchSchema(schemaId) &&
                engine.getCurrentSchema() == schemaId
            ) {
                engine.setOption("ascii_mode", false)
                engine.clearComposition()
                if (schemaId == "t9_pinyin") engine.t9ClearComposition(1)
                return
            }
            SystemClock.sleep(200)
        }
        throw AssertionError("无法切换方案 $schemaId，当前=${engine.getCurrentSchema()}")
    }

    private fun setPreference(enabled: Boolean) {
        PinyinRankActivation.setPreferenceEnabled(context, enabled)
        assertEquals(enabled, SettingsPreferences.isPinyinRankEnabled(context))
    }

    private fun candidateSet(candidates: List<RimeCandidate>): List<Pair<String, String>> =
        candidates.map { it.text to it.comment }.sortedWith(compareBy({ it.first }, { it.second }))

    private fun candidates(): List<RimeCandidate> = engine.getCandidatesWithComments().toList()

    private fun gridCode(schemaId: String, input: String): String =
        input.map { GridSchemaGenerator.groupCodeFor(schemaId, it) }.joinToString("")

    private fun typePinyin(input: String, preceding: String?): RimeProcessResult {
        engine.clearComposition()
        var last: RimeProcessResult? = null
        for (ch in input) {
            val result = engine.processKeyAndGetResult(ch.code, 0, preceding = preceding)
            assertTrue("逐键 $ch 应被处理", result.processed)
            assertEquals("逐键不应提交", "", result.committedText)
            last = result
        }
        assertEquals(input, engine.getInput())
        return last!!
    }

    private fun typeT9(digits: String, preceding: String?) {
        engine.clearComposition()
        engine.t9ClearComposition(1)
        for (ch in digits) {
            assertTrue("九键 $ch 应被处理", engine.processKey(ch.code, 0))
            engine.t9FlushRimeInput(preceding)
        }
    }

    @Test
    fun preferenceDefaultsOffAndPersists() {
        val prefs = context.getSharedPreferences("kime_settings", Context.MODE_PRIVATE)
        val debugOverride = BuildConfig.DEBUG && runCatching {
            android.provider.Settings.Global.getInt(
                context.contentResolver, PinyinRankActivation.DEBUG_KEY, 0,
            ) == 1
        }.getOrDefault(false)
        try {
            prefs.edit().remove("pinyin_rank_enabled").commit()
            assertFalse("偏好缺省应关闭", SettingsPreferences.isPinyinRankEnabled(context))
            assertFalse(PinyinRankActivation.isPreferenceEnabled(context))
            assertEquals("缺省仅 debug 全局开关可启用", debugOverride, PinyinRankActivation.isEnabled(context))

            PinyinRankActivation.setPreferenceEnabled(context, true)
            assertTrue(SettingsPreferences.isPinyinRankEnabled(context))
            assertTrue(prefs.getBoolean("pinyin_rank_enabled", false))
            assertTrue(PinyinRankActivation.isEnabled(context))

            PinyinRankActivation.setPreferenceEnabled(context, false)
            assertFalse(SettingsPreferences.isPinyinRankEnabled(context))
            assertFalse(prefs.getBoolean("pinyin_rank_enabled", true))
            assertEquals(debugOverride, PinyinRankActivation.isEnabled(context))
        } finally {
            PinyinRankActivation.setPreferenceEnabled(context, false)
        }
    }

    @Test
    fun gateAndSessionRejectInvalidContext() {
        assertTrue(PinyinRankGate.allows("rime_ice", false, false, true, false))
        assertTrue(PinyinRankGate.allows("rime_ice_14jian", false, false, true, false))
        assertTrue(PinyinRankGate.allows("t9_pinyin", false, false, true, false))
        for (schema in listOf("wubi86", "wubi86_pinyin", "handwriting", "stroke", "english", "luna_pinyin", "")) {
            assertFalse("非白名单方案应拒绝: $schema", PinyinRankGate.allows(schema, false, false, true, false))
        }
        assertFalse(PinyinRankGate.allows("rime_ice", sensitive = true, privacy = false, host = true, ascii = false))
        assertFalse(PinyinRankGate.allows("rime_ice", sensitive = false, privacy = true, host = true, ascii = false))
        assertFalse(PinyinRankGate.allows("rime_ice", sensitive = false, privacy = false, host = false, ascii = false))
        assertFalse(PinyinRankGate.allows("rime_ice", sensitive = false, privacy = false, host = true, ascii = true))

        val session = PinyinRankSession()
        session.begin(7L, "rime_ice", "abcdefgh😀")
        assertEquals("截尾 8 code point 不拆代理对", "bcdefgh😀", session.get(7L, "rime_ice"))
        val reader = session.reader(7L, "rime_ice")
        assertNotNull(reader)
        assertEquals("bcdefgh😀", reader!!.invoke())
        assertNull(session.get(8L, "rime_ice"))
        assertNull("session 失效后旧 reader 不得再供前文", reader.invoke())
        assertNull(session.get(7L, "rime_ice"))

        session.begin(9L, "t9_pinyin", PRECEDING)
        assertNull(session.reader(9L, "rime_ice"))
        assertNull(session.get(9L, "rime_ice"))
        assertNull(session.get(9L, "t9_pinyin"))
        session.begin(9L, "t9_pinyin", "abcdefgh😀")
        assertEquals("bcdefgh😀", session.get(9L, "t9_pinyin"))
        session.clear()
        assertNull(session.get(9L, "t9_pinyin"))
    }

    @Test
    fun fullPinyinSetInputRanksWithPrecedingAndPreservesCandidateSet() {
        selectSchema("rime_ice")
        try {
            setPreference(false)
            engine.clearComposition()
            assertTrue(engine.setInput(PINYIN_INPUT))
            val baseline = candidates()
            assertTrue(baseline.size > 1)
            assertEquals(EXPECTED_DEFAULT_FIRST, baseline.first().text)
            assertTrue(baseline.any { it.text == EXPECTED_RANKED_FIRST })
            val baselineSet = candidateSet(baseline)

            setPreference(true)
            engine.clearComposition()
            assertTrue(engine.setInput(PINYIN_INPUT, PRECEDING))
            val ranked = candidates()
            assertEquals(EXPECTED_RANKED_FIRST, ranked.first().text)
            assertEquals("前文排序只能改变候选顺序", baselineSet, candidateSet(ranked))
            assertTrue(ranked.any { it.text == EXPECTED_DEFAULT_FIRST })

            setPreference(false)
            engine.clearComposition()
            assertTrue(engine.setInput(PINYIN_INPUT))
            assertEquals("关闭开关后应恢复原序", baseline.map { it.text }, candidates().map { it.text })

            setPreference(true)
            engine.clearComposition()
            assertTrue(engine.setInput(PINYIN_INPUT, "😀你好"))
            val utf8 = candidates()
            assertTrue("标准 UTF-8 补充平面前文不应导致空候选", utf8.isNotEmpty())
            assertEquals(baselineSet, candidateSet(utf8))
        } finally {
            setPreference(false)
            engine.clearComposition()
        }
    }

    @Test
    fun fullPinyinPerKeyRanksWithPrecedingAndPreservesCandidateSet() {
        selectSchema("rime_ice")
        try {
            setPreference(false)
            typePinyin(PINYIN_INPUT, null)
            val baseline = candidates()
            assertEquals(EXPECTED_DEFAULT_FIRST, baseline.first().text)
            val baselineSet = candidateSet(baseline)

            setPreference(true)
            val last = typePinyin(PINYIN_INPUT, PRECEDING)
            assertEquals(EXPECTED_RANKED_FIRST, last.candidates.first().text)
            val ranked = candidates()
            assertEquals(EXPECTED_RANKED_FIRST, ranked.first().text)
            assertEquals("逐键排序只能改变候选顺序", baselineSet, candidateSet(ranked))
        } finally {
            setPreference(false)
            engine.clearComposition()
        }
    }

    @Test
    fun t9FlushRanksWithPrecedingAndRealSelectConsumesAllDigits() {
        selectSchema("t9_pinyin")
        try {
            setPreference(false)
            typeT9(T9_INPUT, null)
            val baseline = candidates()
            assertTrue(baseline.size > 1)
            assertEquals(EXPECTED_DEFAULT_FIRST, baseline.first().text)
            val baselineSet = candidateSet(baseline)
            assertNotNull("基线候选应包含事件", baseline.firstOrNull { it.text == EXPECTED_RANKED_FIRST })

            setPreference(true)
            typeT9(T9_INPUT, PRECEDING)
            val ranked = candidates()
            assertEquals(EXPECTED_RANKED_FIRST, ranked.first().text)
            assertEquals("九键前文排序只能改变候选顺序", baselineSet, candidateSet(ranked))

            val event = ranked.first { it.text == EXPECTED_RANKED_FIRST }
            assertTrue("事件候选应带拼音注释", event.comment.isNotBlank())
            val full = engine.t9SelectCandidate(event.comment, event.text, event.text.length)
            assertTrue("真实右选事件应完整消费", full)
            engine.t9FlushRimeInput()
            assertEquals("完整消费后剩余数字应为空", "", engine.t9GetRemainingDigits())
        } finally {
            setPreference(false)
            engine.t9ClearComposition(1)
            engine.clearComposition()
        }
    }

    @Test
    fun doublePinyinAndGridSchemasSmoke() {
        val enabled = SchemaManager.getEnabledSchemas(context)
        if ("double_pinyin" !in enabled) {
            SchemaManager.setEnabledSchemas(context, enabled + "double_pinyin")
        }
        val grids = listOf("14", "17", "18").map { layout ->
            val id = GridSchemaInstaller.installAndEnable(context, "rime_ice", layout, "qwerty")
            assertNotNull("生成格键方案失败: $layout", id)
            id!!
        }
        assertEquals(listOf("rime_ice_14jian", "rime_ice_17jian", "rime_ice_18jian"), grids)
        assertEquals("写入 grammar patch 失败数", 0, GramActivation.applyGlobal(context))
        assertTrue("部署双拼/格键方案失败", engine.deploy())
        assertTrue("部署后会话未就绪", engine.ensureSession(120_000))

        val schemes = mutableListOf("rime_ice" to PINYIN_INPUT, "double_pinyin" to "uijm")
        grids.forEach { schemes += it to gridCode(it, PINYIN_INPUT) }
        try {
            for ((schema, input) in schemes) {
                selectSchema(schema)
                setPreference(false)
                typePinyin(input, null)
                val off = candidates()
                assertTrue("$schema($input) 关闭开关应有候选", off.isNotEmpty())
                assertTrue("$schema($input) 关闭开关应含事件", off.any { it.text == EXPECTED_RANKED_FIRST })
                val offSet = candidateSet(off)

                setPreference(true)
                typePinyin(input, PRECEDING)
                val on = candidates()
                assertTrue("$schema($input) 开启开关应有候选", on.isNotEmpty())
                assertTrue("$schema($input) 开启开关应含事件", on.any { it.text == EXPECTED_RANKED_FIRST })
                assertEquals("$schema($input) 前文排序不应改变候选集合", offSet, candidateSet(on))
                println("PinyinRank smoke schema=$schema input=$input offFirst=${off.first().text} onFirst=${on.first().text}")
                setPreference(false)
            }
        } finally {
            setPreference(false)
            engine.clearComposition()
        }
    }

    companion object {
        private const val PRECEDING = "警方正在调查这起"
        private const val PINYIN_INPUT = "shijian"
        private const val T9_INPUT = "7445426"
        private const val EXPECTED_DEFAULT_FIRST = "时间"
        private const val EXPECTED_RANKED_FIRST = "事件"
    }
}
