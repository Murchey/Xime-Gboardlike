package com.kingzcheung.xime.rerank

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.personalngram.PersonalNgramPreferences
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.service.XimeInputMethodService
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 隔离包里的真实 IME 服务与 EditText：实体按键由系统交给当前输入法，
 * 验证普通全拼不需要测试手动传入前文。系统输入法选择由外部步骤管理，本类不修改。
 */
@RunWith(AndroidJUnit4::class)
class PinyinRankServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var context: Context
    private var originalRank = false
    private var originalPrivacy = false
    private var originalCandidateRerank = false
    private var originalPersonalRerank = false
    private lateinit var originalSchema: String

    @Before
    fun recordIsolatedEnvironment() {
        val target = instrumentation.targetContext
        assumeTrue("仅隔离包 *.rankqa 执行，实际=${target.packageName}", target.packageName.endsWith(".rankqa"))
        val selectedIme = Settings.Secure.getString(target.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        assumeTrue("先由测试步骤选定隔离包的曦码输入法，当前=$selectedIme", selectedIme == imeId(target))
        assumeTrue("调试全局开关应关闭，避免覆盖应用偏好",
            globalFlag(target, PinyinRankActivation.DEBUG_KEY) != 1)
        assumeTrue("调试全局候选重排应关闭，避免干扰前文排序",
            globalFlag(target, CandidateRerankConfig.DEBUG_OVERRIDE_KEY) != 1)
        context = target
        originalRank = PinyinRankActivation.isPreferenceEnabled(target)
        originalPrivacy = SettingsPreferences.isPrivacyInputEnabled(target)
        originalCandidateRerank = SettingsPreferences.isCandidateRerankEnabled(target)
        originalPersonalRerank = PersonalNgramPreferences.isRerankEnabled(target)
        originalSchema = SettingsPreferences.getCurrentSchema(target)
    }

    @After
    fun restoreIsolatedPreferences() {
        if (!::context.isInitialized) return
        try {
            PinyinRankActivation.setPreferenceEnabled(context, originalRank)
        } finally {
            try {
                SettingsPreferences.setPrivacyInputEnabled(context, originalPrivacy)
            } finally {
                try {
                    SettingsPreferences.setCandidateRerankEnabled(context, originalCandidateRerank)
                } finally {
                    try {
                        PersonalNgramPreferences.setRerankEnabled(context, originalPersonalRerank)
                    } finally {
                        SettingsPreferences.setCurrentSchema(context, originalSchema)
                        restoreEngineSchema()
                    }
                }
            }
        }
    }

    @Test
    fun rankOnUsesPrecedingTextThroughRealIme() {
        assertRankedFirst(rankEnabled = true, privacyEnabled = false, expectedFirst = "事件")
    }

    @Test
    fun rankOffKeepsDefaultOrderThroughRealIme() {
        assertRankedFirst(rankEnabled = false, privacyEnabled = false, expectedFirst = "时间")
    }

    @Test
    fun privacyBlocksPrecedingRankThroughRealIme() {
        assertRankedFirst(rankEnabled = true, privacyEnabled = true, expectedFirst = "时间")
    }

    private fun assertRankedFirst(rankEnabled: Boolean, privacyEnabled: Boolean, expectedFirst: String) {
        val engine = prepareRimeIce()
        PinyinRankActivation.setPreferenceEnabled(context, rankEnabled)
        SettingsPreferences.setPrivacyInputEnabled(context, privacyEnabled)
        SettingsPreferences.setCandidateRerankEnabled(context, false)
        PersonalNgramPreferences.setRerankEnabled(context, false)
        assertEquals("前文排序开关应生效", rankEnabled, PinyinRankActivation.isEnabled(context))
        assertEquals("隐私输入开关应符合场景", privacyEnabled, SettingsPreferences.isPrivacyInputEnabled(context))
        assertFalse("本用例须只观察原生前文排序，不启用个人候选重排", CandidateRerankActivation.isEnabled(context))
        val ime = imeId(context)
        val intent = Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<ComponentActivity>(intent).use { scenario ->
            lateinit var editor: EditText
            scenario.onActivity { activity ->
                editor = EditText(activity).apply {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    imeOptions = EditorInfo.IME_ACTION_NONE
                    setText(PRECEDING)
                    setSelection(PRECEDING.length)
                }
                activity.setContentView(editor)
                editor.requestFocus()
                activity.getSystemService(InputMethodManager::class.java)
                    .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
            }
            instrumentation.waitForIdleSync()
            await("真实编辑框与新输入会话应就绪") {
                editorText(editor) == PRECEDING && !engine.isAsciiMode() &&
                    engine.getCurrentSchema() == "rime_ice" && engine.getInput().isEmpty()
            }
            instrumentation.runOnMainSync {
                assertEquals(PRECEDING, editor.text.toString())
                assertEquals(PRECEDING.length, editor.selectionStart)
                assertEquals(PRECEDING.length, editor.selectionEnd)
            }
            assertEquals(ime, Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))
            // 与现有实体键盘设备测试一致，等系统绑定 IME 并送达到编辑框。
            SystemClock.sleep(1_500)
            for ((index, letter) in PINYIN_INPUT.withIndex()) {
                press(KeyEvent.KEYCODE_A + (letter - 'a'))
                await("实体按键 ${index + 1}/${PINYIN_INPUT.length} 应由输入法送入 Rime") {
                    engine.getInput().length == index + 1
                }
            }
            await("组合应有候选") {
                engine.getInput() == PINYIN_INPUT && engine.getCandidatesWithComments().isNotEmpty()
            }
            assertEquals(PINYIN_INPUT, engine.getInput())
            val candidates = engine.getCandidatesWithComments().toList()
            assertTrue("候选页应包含时间", candidates.any { it.text == "时间" })
            assertTrue("候选页应包含事件", candidates.any { it.text == "事件" })
            assertEquals(
                "真实输入法路径的首选应为 $expectedFirst，实际候选=${candidates.map { it.text }}",
                expectedFirst, candidates.first().text,
            )
        }
    }

    private fun prepareRimeIce(): RimeEngine {
        val engine = awaitReadyEngine()
        SettingsPreferences.setCurrentSchema(context, "rime_ice")
        val deadline = SystemClock.uptimeMillis() + 120_000L
        while (SystemClock.uptimeMillis() < deadline) {
            if (!engine.isMaintaining() && engine.switchSchema("rime_ice") &&
                engine.getCurrentSchema() == "rime_ice") {
                engine.setOption("ascii_mode", false)
                engine.clearComposition()
                return engine
            }
            SystemClock.sleep(200)
        }
        throw AssertionError("无法切换 rime_ice，当前=${engine.getCurrentSchema()}")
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
                if ((settled || now - start >= 30_000L) &&
                    engine.ensureSession((deadline - now).coerceAtLeast(1_000L))) {
                    return engine
                }
            }
            SystemClock.sleep(150)
        }
        throw AssertionError("等待 Application 后台初始化/部署稳定超时")
    }

    private fun restoreEngineSchema() {
        if (!RimeEngine.isInitialized()) return
        val engine = RimeEngine.getInstance()
        if (originalSchema !in engine.getAvailableSchemas()) return
        val deadline = SystemClock.uptimeMillis() + 120_000L
        while (SystemClock.uptimeMillis() < deadline) {
            if (!engine.isMaintaining() && engine.switchSchema(originalSchema) &&
                engine.getCurrentSchema() == originalSchema) {
                engine.clearComposition()
                return
            }
            SystemClock.sleep(200)
        }
        throw AssertionError("清理时无法恢复原方案 $originalSchema")
    }

    private fun editorText(editor: EditText): String {
        var text = ""
        instrumentation.runOnMainSync { text = editor.text.toString() }
        return text
    }

    private fun press(keyCode: Int) {
        sendKey(KeyEvent.ACTION_DOWN, keyCode)
        sendKey(KeyEvent.ACTION_UP, keyCode)
    }

    private fun sendKey(action: Int, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val event = KeyEvent(
            now, now, action, keyCode, 0, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
        )
        assertTrue("实体按键事件应成功注入", instrumentation.uiAutomation.injectInputEvent(event, true))
        instrumentation.waitForIdleSync()
        SystemClock.sleep(150)
    }

    private fun await(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 20_000L
        var stableSince = 0L
        while (SystemClock.uptimeMillis() < deadline) {
            val now = SystemClock.uptimeMillis()
            if (condition()) {
                if (stableSince == 0L) stableSince = now
                if (now - stableSince >= 300L) return
            } else {
                stableSince = 0L
            }
            SystemClock.sleep(100)
        }
        val engine = RimeEngine.getInstance()
        throw AssertionError("$message，schema=${engine.getCurrentSchema()} ascii=${engine.isAsciiMode()} input=${engine.getInput()}")
    }

    private fun globalFlag(target: Context, key: String): Int =
        Settings.Global.getInt(target.contentResolver, key, 0)

    private fun imeId(target: Context): String =
        "${target.packageName}/${XimeInputMethodService::class.java.name}"

    companion object {
        private const val PRECEDING = "警方正在调查这起"
        private const val PINYIN_INPUT = "shijian"
    }
}
