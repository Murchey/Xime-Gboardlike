package com.kingzcheung.xime.service

import android.content.Intent
import android.os.SystemClock
import android.text.InputType
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.settings.LanguageSwitchTable
import com.kingzcheung.xime.settings.SettingsPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HardwareKeyboardDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var editor: EditText

    @Test
    fun mergedLettersContinueCompositionAndCommitChinese() {
        val context = instrumentation.targetContext
        assumeTrue(SettingsPreferences.getCurrentSchema(context) == "rime_ice_18jian")
        withEditor {
            val engine = RimeEngine.getInstance()
            await { engine.getCurrentSchema() == "rime_ice_18jian" && !engine.isAsciiMode() }
            for ((letter, code) in "etodgkcn".zip("wrisfjxb")) {
                engine.clearComposition()
                clearEditor()
                press(KeyEvent.KEYCODE_A + (letter - 'a'))
                await { engine.getInput() == code.toString() }
                assertTrue("$letter 应能开始组合", engine.getCandidates().isNotEmpty())
                engine.clearComposition()
                clearEditor()
                press(KeyEvent.KEYCODE_A)
                press(KeyEvent.KEYCODE_A + (letter - 'a'))
                await { engine.getInput() == "a$code" }
                assertTrue("$letter 应保留组合候选", engine.getCandidates().isNotEmpty())
            }
            engine.clearComposition()
            clearEditor()
            for (letter in "nihao") press(KeyEvent.KEYCODE_A + (letter - 'a'))
            await { engine.getInput() == "bihai" }
            press(KeyEvent.KEYCODE_SPACE)
            await { engine.getInput().isEmpty() }
            instrumentation.runOnMainSync {
                assertTrue("应上屏中文，实际 ${editor.text}", editor.text.any { it in '\u4e00'..'\u9fff' })
            }
        }
    }

    @Test
    fun spaceSelectsCandidatesAndEnterCommitsRawInputBeforeNewline() {
        val context = instrumentation.targetContext
        val schema = "rime_ice_18jian"
        assumeTrue(SettingsPreferences.getCurrentSchema(context) == schema)
        withEditor {
            val engine = RimeEngine.getInstance()
            await { engine.getCurrentSchema() == schema && !engine.isAsciiMode() }
            engine.clearComposition()

            fun compose() {
                clearEditor()
                for (letter in "nihao") press(KeyEvent.KEYCODE_A + (letter - 'a'))
                await { engine.getInput() == "bihai" && engine.getCandidates().size >= 2 }
            }

            compose()
            press(KeyEvent.KEYCODE_ENTER)
            await { editorText() == "bihai" && engine.getInput().isEmpty() }
            press(KeyEvent.KEYCODE_ENTER)
            await { editorText() == "bihai\n" }

            compose()
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            press(KeyEvent.KEYCODE_NUMPAD_ENTER)
            await { editorText() == "bihai" && engine.getInput().isEmpty() }

            compose()
            val first = engine.getCandidates()[0]
            press(KeyEvent.KEYCODE_SPACE)
            await { editorText() == first && engine.getInput().isEmpty() }

            compose()
            val second = engine.getCandidates()[1]
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            press(KeyEvent.KEYCODE_SPACE)
            await { editorText() == second && engine.getInput().isEmpty() }
        }
    }

    @Test
    fun shiftReleaseAllowsPlainArrowsAndPreservesShiftSelection() {
        val context = instrumentation.targetContext
        val schema = SettingsPreferences.getCurrentSchema(context)
        assumeTrue(schema in LanguageSwitchTable.availableSchemas(context).map { it.schemaId })
        val languageOrder = LanguageSwitchTable.get(context)
        LanguageSwitchTable.set(context, listOf(schema, LanguageSwitchTable.ENGLISH_ID))
        try {
            withEditor {
                val engine = RimeEngine.getInstance()
                await { engine.getCurrentSchema() == schema && !engine.isAsciiMode() }
                engine.clearComposition()
                instrumentation.runOnMainSync {
                    editor.setText("abcdef\nghijkl\nmnopqr")
                    editor.setSelection(4)
                }
                press(KeyEvent.KEYCODE_SHIFT_LEFT)
                await { engine.isAsciiMode() }
                assertCaretMove(KeyEvent.KEYCODE_DPAD_LEFT, 4, 3)
                assertCaretMove(KeyEvent.KEYCODE_DPAD_RIGHT, 3, 4)
                press(KeyEvent.KEYCODE_DPAD_DOWN)
                instrumentation.runOnMainSync {
                    assertEquals(editor.selectionStart, editor.selectionEnd)
                    assertTrue(editor.selectionEnd in 7..13)
                }
                press(KeyEvent.KEYCODE_DPAD_UP)
                instrumentation.runOnMainSync {
                    assertEquals(editor.selectionStart, editor.selectionEnd)
                    assertTrue(editor.selectionEnd in 0..6)
                    editor.setSelection(4)
                }

                val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
                send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, shift)
                press(KeyEvent.KEYCODE_DPAD_LEFT, shift)
                instrumentation.runOnMainSync { assertNotEquals(editor.selectionStart, editor.selectionEnd) }
                send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
                press(KeyEvent.KEYCODE_DPAD_RIGHT)
                instrumentation.runOnMainSync {
                    assertEquals(editor.selectionStart, editor.selectionEnd)
                    editor.setText("")
                }

                press(KeyEvent.KEYCODE_E)
                await { editorText() == "e" }
                send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, shift)
                press(KeyEvent.KEYCODE_T, shift)
                send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
                await { editorText() == "eT" }
                assertCaretMove(KeyEvent.KEYCODE_DPAD_LEFT, 2, 1)
                press(KeyEvent.KEYCODE_SHIFT_RIGHT)
                await { !engine.isAsciiMode() }
                assertCaretMove(KeyEvent.KEYCODE_DPAD_RIGHT, 1, 2)
            }
        } finally {
            LanguageSwitchTable.set(context, languageOrder)
        }
    }

    private fun editorText(): String {
        var text = ""
        instrumentation.runOnMainSync { text = editor.text.toString() }
        return text
    }

    private fun assertCaretMove(key: Int, before: Int, after: Int) {
        instrumentation.runOnMainSync { assertEquals(before, editor.selectionEnd) }
        press(key)
        instrumentation.runOnMainSync {
            assertEquals(after, editor.selectionStart)
            assertEquals(after, editor.selectionEnd)
        }
    }

    private fun withEditor(block: () -> Unit) {
        val context = instrumentation.targetContext
        val ime = "${context.packageName}/${XimeInputMethodService::class.java.name}"
        assumeTrue(android.provider.Settings.Secure.getString(
            context.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD,
        ) == ime)
        val intent = Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<ComponentActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                editor = EditText(activity).apply {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    setText("")
                }
                activity.setContentView(editor)
                editor.requestFocus()
                activity.getSystemService(InputMethodManager::class.java)
                    .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
            }
            instrumentation.waitForIdleSync()
            SystemClock.sleep(1500)
            block()
        }
    }

    private fun clearEditor() {
        instrumentation.runOnMainSync { editor.setText("") }
        instrumentation.waitForIdleSync()
    }

    private fun press(key: Int, meta: Int = 0) {
        send(KeyEvent.ACTION_DOWN, key, meta)
        send(KeyEvent.ACTION_UP, key, meta)
    }

    private fun send(action: Int, key: Int, meta: Int = 0) {
        val now = SystemClock.uptimeMillis()
        assertTrue(instrumentation.uiAutomation.injectInputEvent(KeyEvent(now, now, action, key,
            0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD), true))
        instrumentation.waitForIdleSync()
        SystemClock.sleep(150)
    }

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 20000
        while (!condition() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
        assertTrue("等待输入状态超时", condition())
    }
}
