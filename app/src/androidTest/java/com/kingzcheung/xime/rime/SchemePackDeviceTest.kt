package com.kingzcheung.xime.rime

import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 隔离包 *.xgqa 的 wubi98 方案包设备验证：一级简码不学习、多键编码可学习；不修改系统 IME。 */
@RunWith(AndroidJUnit4::class)
class SchemePackDeviceTest {
    private val engine: RimeEngine get() = RimeEngine.getInstance()

    @Test
    fun pinnedWubi98KeepsFirstLevelAndLearnsLongerCodes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue("仅隔离包 *.xgqa 执行，实际=${context.packageName}", context.packageName.endsWith(".xgqa"))
        val schemeRevision = InstrumentationRegistry.getArguments().getString("schemeRevision")?.trim().orEmpty()
        assumeTrue("仅 -e schemeRevision 非空时运行", schemeRevision.isNotEmpty())

        val manifest = context.assets.open("xg-schemes-manifest.json").bufferedReader().use { it.readText() }
        val actualRevision = JSONObject(manifest).optString("revision")
        assertEquals("assets/xg-schemes-manifest.json revision 应等于 -e schemeRevision 参数", schemeRevision, actualRevision)

        awaitReadyEngine(context)
        val originalSchema = engine.getCurrentSchema()
        val originalPrefSchema = SettingsPreferences.getCurrentSchema(context)
        val originalEnabled = SchemaManager.getEnabledSchemas(context)
        val addedWubi98 = "wubi98" !in originalEnabled
        try {
            ensureWubi98GuardSchema(context)
            if (addedWubi98) SchemaManager.setEnabledSchemas(context, originalEnabled + "wubi98")
            assertTrue("启用 wubi98 后部署失败", engine.deploy())
            assertTrue("部署后 Rime 会话未就绪", engine.ensureSession(180_000L))
            assertTrue("无法切换到 wubi98，当前=${engine.getCurrentSchema()}", engine.switchSchema("wubi98"))
            assertEquals("当前方案应为 wubi98", "wubi98", engine.getCurrentSchema())
            engine.setOption("ascii_mode", false)
            assertFalse("wubi98 应关闭 ascii_mode 处于中文状态", engine.isAsciiMode())
            engine.setUserDictLearningEnabled(true)
            engine.clearComposition()

            assertFirst("s", "要", "一级简码初始")
            learnByChoosing("s", "木")
            assertFirst("s", "要", "8 次选择木后一级简码仍应保持")

            assertFirst("sh", "相", "多键编码初始")
            learnByChoosing("sh", "想")
            assertFirst("sh", "想", "8 次选择想后多键编码应学习为新首选")
        } finally {
            try {
                engine.setUserDictLearningEnabled(true)
                engine.clearComposition()
                if (originalSchema.isNotEmpty() && engine.getCurrentSchema() != originalSchema) {
                    val deadline = SystemClock.uptimeMillis() + 120_000L
                    while (SystemClock.uptimeMillis() < deadline) {
                        if (!engine.isMaintaining() && engine.switchSchema(originalSchema) &&
                            engine.getCurrentSchema() == originalSchema
                        ) break
                        SystemClock.sleep(200)
                    }
                }
                if (originalSchema.isNotEmpty()) {
                    assertEquals("清理时应恢复原方案 $originalSchema", originalSchema, engine.getCurrentSchema())
                }
            } finally {
                SettingsPreferences.setCurrentSchema(context, originalPrefSchema)
                if (addedWubi98) SchemaManager.setEnabledSchemas(context, originalEnabled)
            }
        }
    }

    private fun awaitReadyEngine(context: Context) {
        val start = SystemClock.uptimeMillis()
        val deadline = start + 240_000L
        while (!RimeEngine.isInitialized() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
        assertTrue("Application 应完成后台 RimeEngine 初始化", RimeEngine.isInitialized())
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
                if ((settled || now - start >= 30_000L) &&
                    engine.ensureSession((deadline - now).coerceAtLeast(1_000L))
                ) return
            }
            SystemClock.sleep(150)
        }
        throw AssertionError("等待 Application 后台初始化/部署稳定超时")
    }

    private fun ensureWubi98GuardSchema(context: Context) {
        val schemaFile = File(SchemaManager.getRimeDir(context), "wubi98.schema.yaml")
        fun hasGuard(): Boolean = schemaFile.isFile && schemaFile.readText().let {
            it.contains("disable_user_dict_for_patterns") && it.contains("^[a-z]$")
        }
        if (!hasGuard()) {
            RimeConfigHelper.initializeRimeData(context)
            engine.deploySchema("wubi98")
        }
        val text = if (schemaFile.isFile) schemaFile.readText() else ""
        assertTrue(
            "files/rime/wubi98.schema.yaml 应已部署且含 disable_user_dict_for_patterns，实际存在=${schemaFile.isFile}",
            text.contains("disable_user_dict_for_patterns")
        )
        assertTrue(
            "files/rime/wubi98.schema.yaml 应含一级简码保护模式 ^[a-z]$",
            text.contains("^[a-z]$")
        )
    }

    private fun typeKeys(input: String) {
        engine.clearComposition()
        for (ch in input) {
            val result = engine.processKeyAndGetResult(ch.code, 0)
            assertTrue("逐键 $ch 应被处理", result.processed)
            assertEquals("逐键 $ch 不应提前提交", "", result.committedText)
        }
        assertEquals("逐键后输入串应保持为 $input", input, engine.getInput())
    }

    private fun assertFirst(input: String, expected: String, phase: String) {
        typeKeys(input)
        val candidates = engine.getCandidates()
        assertTrue("$phase：$input 应有候选", candidates.isNotEmpty())
        assertEquals("$phase：$input 首选应为 $expected，实际=${candidates.contentToString()}", expected, candidates.first())
    }

    private fun learnByChoosing(input: String, target: String) {
        repeat(8) { round ->
            typeKeys(input)
            val candidates = engine.getCandidates()
            val index = candidates.indexOf(target)
            assertTrue("$input 第 ${round + 1}/8 次选择应含 $target，实际=${candidates.contentToString()}", index >= 0)
            assertTrue("$input 选择 $target 应成功", engine.selectCandidate(index))
            assertEquals("$input 选择 $target 应上屏", target, engine.commit())
            engine.clearComposition()
        }
    }
}
