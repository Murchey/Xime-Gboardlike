package com.kingzcheung.xime.service

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 隔离包真实 IME 服务 + EditText：验证按字素进度删除、回填、撤销和外部改写保护。
 * 输入法选择由外部测试步骤管理；本类只操作自己的编辑框，不切换系统输入法或方案。
 */
@RunWith(AndroidJUnit4::class)
class DeleteSlideServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var context: Context

    private data class HostState(val text: String, val start: Int, val end: Int)

    @Before
    fun requireTargetImeSelected() {
        context = instrumentation.targetContext
        val selected = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD
        )
        assumeTrue(
            "先由测试步骤选定被测输入法，当前=$selected",
            selected == "${context.packageName}/${XimeInputMethodService::class.java.name}",
        )
    }

    @Test
    fun progressiveDeleteRestoresStyledGraphemesAndCancelLeavesNoUndo() {
        val source = "a😀e\u0301bcTAIL"
        withEditor(source, selectionStart = 7, selectionEnd = 7) { service, editor ->
            // 原快照带样式：e\u0301bc 加粗、光标后的 TAIL 斜体，进度删除/回填后都应保留
            instrumentation.runOnMainSync {
                editor.text?.setSpan(StyleSpan(Typeface.BOLD), 3, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                editor.text?.setSpan(StyleSpan(Typeface.ITALIC), 7, 11, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            instrumentation.waitForIdleSync()
            assertEquals("e\u0301、😀、左右字母按字素计数", 5, startSlide(service))
            updateSlide(service, 2)
            assertEquals(HostState("a😀e\u0301TAIL", 5, 5), editorState(editor))
            assertTrue("删掉 bc 后剩余 e\u0301 保留加粗", hasStyle(editor, 3, 5, Typeface.BOLD))
            assertTrue("光标后缀 TAIL 保留斜体", hasStyle(editor, 5, 9, Typeface.ITALIC))
            updateSlide(service, 4)
            assertEquals(HostState("aTAIL", 1, 1), editorState(editor))
            assertFalse("被删的加粗片段随文本消失", hasStyle(editor, 1, 5, Typeface.BOLD))
            assertTrue("继续删除后 TAIL 斜体仍在", hasStyle(editor, 1, 5, Typeface.ITALIC))
            updateSlide(service, 3)
            assertEquals("回推只回填刚删的 😀，前缀与 TAIL 后缀不动", HostState("a😀TAIL", 3, 3), editorState(editor))
            updateSlide(service, 0)
            assertEquals("归零恢复原文与光标", HostState(source, 7, 7), editorState(editor))
            assertTrue("回填的 e\u0301bc 恢复原加粗样式", hasStyle(editor, 3, 7, Typeface.BOLD))
            assertTrue("归零后 TAIL 斜体仍在", hasStyle(editor, 7, 11, Typeface.ITALIC))
            // 归零后会话仍处于滑动中，先松手取消才能开始下一次滑动
            finishSlide(service, commit = false)
            assertEquals(HostState(source, 7, 7), editorState(editor))

            // 再滑一次并直接松手取消：同样完整恢复，且不产生撤销事务
            assertEquals(5, startSlide(service))
            updateSlide(service, 3)
            assertEquals(HostState("a😀TAIL", 3, 3), editorState(editor))
            finishSlide(service, commit = false)
            assertEquals(HostState(source, 7, 7), editorState(editor))
            assertFalse("取消不记撤销", undoSlide(service))
        }
    }

    @Test
    fun releaseCommitsWholeGestureAsOneUndo() {
        val source = "a😀e\u0301bcTAIL"
        withEditor(source, selectionStart = 7, selectionEnd = 7) { service, editor ->
            assertEquals(5, startSlide(service))
            updateSlide(service, 2)
            assertEquals(HostState("a😀e\u0301TAIL", 5, 5), editorState(editor))
            updateSlide(service, 3)
            assertEquals(HostState("a😀TAIL", 3, 3), editorState(editor))
            // 回推到剩 1 个字素：补回 e\u0301b，最终只删最后一个 c
            updateSlide(service, 1)
            assertEquals(HostState("a😀e\u0301bTAIL", 6, 6), editorState(editor))
            finishSlide(service, commit = true)
            assertEquals(HostState("a😀e\u0301bTAIL", 6, 6), editorState(editor))
            assertTrue("整次手势只记一次撤销", undoSlide(service))
            assertEquals(HostState(source, 7, 7), editorState(editor))
            // apply 在 redo != undone 时返回 true 但不写入：重复 undo 不应改变文本
            assertTrue("已撤销态再次 undo 是幂等空操作", undoSlide(service))
            assertEquals(HostState(source, 7, 7), editorState(editor))
            assertTrue("redo 应恢复结算后的删除结果", undoSlide(service, redo = true))
            assertEquals(HostState("a😀e\u0301bTAIL", 6, 6), editorState(editor))
        }
    }

    @Test
    fun externalEditDuringSlideIsNeverOverwrittenOrRecorded() {
        val source = "a😀e\u0301bcTAIL"
        withEditor(source, selectionStart = 7, selectionEnd = 7) { service, editor ->
            assertEquals(5, startSlide(service))
            updateSlide(service, 2)
            assertEquals(HostState("a😀e\u0301TAIL", 5, 5), editorState(editor))
            // 模拟宿主/外部在光标处插入字符：下一步进度与松手都不能覆盖它
            instrumentation.runOnMainSync {
                editor.text?.insert(editor.selectionStart, "Z")
            }
            instrumentation.waitForIdleSync()
            updateSlide(service, 3)
            finishSlide(service, commit = true)
            assertEquals(HostState("a😀e\u0301ZTAIL", 6, 6), editorState(editor))
            assertEquals(HostState("a😀e\u0301ZTAIL", 6, 6), hostSnapshot(service))
            assertFalse("外部改写后放弃本次撤销事务", undoSlide(service))
        }
    }

    @Test
    fun externalSelectionDuringSlideKeepsHostTextUndoableWithoutOverwrite() {
        val source = "a😀e\u0301bcTAIL"
        withEditor(source, selectionStart = 7, selectionEnd = 7) { service, editor ->
            assertEquals(5, startSlide(service))
            updateSlide(service, 2)
            assertEquals(HostState("a😀e\u0301TAIL", 5, 5), editorState(editor))
            // 外部把光标移走：不能覆盖外部选区，也不应留下无撤销的半删内容
            instrumentation.runOnMainSync { editor.setSelection(0, 0) }
            instrumentation.waitForIdleSync()
            assertEquals(HostState("a😀e\u0301TAIL", 0, 0), editorState(editor))
            assertTrue("外部选区中断应保留一次可撤销事务", undoSlide(service))
            assertEquals(HostState(source, 7, 7), editorState(editor))
        }
    }

    @Test
    fun pendingKeyJobBlocksStartUntilFifoDrains() {
        val source = "hello"
        withEditor(source) { service, editor ->
            val completed = java.util.concurrent.atomic.AtomicBoolean(false)
            instrumentation.runOnMainSync {
                service.keyRouter.postRimeJob {
                    kotlinx.coroutines.delay(2000)
                    completed.set(true)
                }
            }
            await("按键任务应处于在途状态") { !service.keyRouter.isIdleForDeleteSlide() }
            assertEquals("按键 FIFO 未排空时不启动滑动", 0, startSlide(service))
            await("在途按键任务应完成且不被取消", 10_000L) {
                service.keyRouter.isIdleForDeleteSlide() && completed.get()
            }
            assertEquals("等待期间不得丢失或改动输入", HostState(source, 5, 5), editorState(editor))
            assertEquals("空闲后滑动应可启动", 5, startSlide(service))
            finishSlide(service, commit = false)
            assertEquals(HostState(source, 5, 5), editorState(editor))
        }
    }

    @Test
    fun startFallsBackWhenTextExceedsSlideLimit() {
        val longText = "a".repeat(XimeInputMethodService.DELETE_SLIDE_TEXT_LIMIT + 1)
        withEditor(longText) { service, editor ->
            assertEquals("超过 4096 字上限不启动滑轨", 0, startSlide(service))
            assertEquals(HostState(longText, longText.length, longText.length), editorState(editor))
        }
    }

    @Test
    fun startFallsBackForNonCollapsedSelectionCompositionAndPassword() {
        val source = "hello"
        withEditor(source) { service, editor ->
            instrumentation.runOnMainSync { editor.setSelection(1, 4) }
            await("宿主持有非折叠选区") {
                hostSnapshot(service)?.let { it.start == 1 && it.end == 4 } == true
            }
            assertEquals("有选区时不接管，调用方回退普通退格", 0, startSlide(service))

            instrumentation.runOnMainSync { editor.setSelection(5, 5) }
            await("宿主持有折叠光标") {
                hostSnapshot(service)?.let { it.start == 5 && it.end == 5 } == true
            }
            assertEquals(5, startSlide(service))
            updateSlide(service, 1)
            finishSlide(service, commit = false)
            assertEquals(HostState(source, 5, 5), editorState(editor))

            instrumentation.runOnMainSync {
                val saved = service.candidateState.value
                service.candidateState.value = saved.copy(
                    isComposing = true, inputText = "ni", preeditText = "ni",
                )
                try {
                    assertEquals("有预编辑时不接管", 0, service.startDeleteSlide())
                } finally {
                    service.candidateState.value = saved
                }
            }
        }
        withEditor("secret", editorInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) { service, _ ->
            assertEquals("密码框不接管", 0, startSlide(service))
        }
    }

    private fun withEditor(
        initialText: String,
        selectionStart: Int = initialText.length,
        selectionEnd: Int = initialText.length,
        editorInputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
        block: (XimeInputMethodService, EditText) -> Unit,
    ) {
        val intent = Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<ComponentActivity>(intent).use { scenario ->
            lateinit var editor: EditText
            scenario.onActivity { activity ->
                editor = EditText(activity).apply {
                    this.inputType = editorInputType
                    imeOptions = EditorInfo.IME_ACTION_NONE
                    setText(initialText)
                    setSelection(selectionStart, selectionEnd)
                }
                activity.setContentView(editor)
                editor.requestFocus()
                activity.getSystemService(InputMethodManager::class.java)
                    .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
            }
            instrumentation.waitForIdleSync()
            val service = awaitService()
            try {
                await("真实编辑框应绑定到输入法并进入可编辑态", 240_000L) {
                    val engineReady = runCatching {
                        RimeEngine.isInitialized() &&
                            !RimeEngine.getInstance().isMaintaining() &&
                            (RimeEngine.getInstance().getCurrentSchema().isNotEmpty() ||
                                RimeEngine.getInstance().isAsciiMode()) &&
                            RimeEngine.getInstance().getInput().isEmpty()
                    }.getOrDefault(false)
                    val cs = service.candidateState.value
                    val host = hostSnapshot(service)
                    engineReady && service.keyRouter.isIdleForDeleteSlide() &&
                        !cs.isComposing && cs.inputText.isEmpty() && cs.preeditText.isEmpty() &&
                        host != null && host.text == initialText &&
                        host.start == selectionStart && host.end == selectionEnd
                }
                block(service, editor)
            } finally {
                instrumentation.runOnMainSync { service.finishDeleteSlide(false) }
            }
        }
    }

    private fun awaitService(): XimeInputMethodService {
        val deadline = SystemClock.uptimeMillis() + 30_000L
        while (SystemClock.uptimeMillis() < deadline) {
            XimeInputMethodService.activeInstanceForTest?.let { return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("输入法服务尚未创建")
    }

    private fun hostSnapshot(service: XimeInputMethodService): HostState? {
        var result: HostState? = null
        instrumentation.runOnMainSync {
            val extracted = runCatching {
                service.currentInputConnection?.getExtractedText(ExtractedTextRequest(), 0)
            }.getOrNull()
            val text = extracted?.text?.toString()
            if (extracted != null && text != null) {
                result = HostState(text, extracted.selectionStart, extracted.selectionEnd)
            }
        }
        return result
    }

    private fun editorState(editor: EditText): HostState {
        var result = HostState("", -1, -1)
        instrumentation.runOnMainSync {
            result = HostState(editor.text.toString(), editor.selectionStart, editor.selectionEnd)
        }
        return result
    }

    private fun hasStyle(editor: EditText, start: Int, end: Int, style: Int): Boolean {
        var found = false
        instrumentation.runOnMainSync {
            val spanned = editor.text as? Spanned
            if (spanned != null) {
                found = spanned.getSpans(start, end, StyleSpan::class.java).any {
                    it.style == style && spanned.getSpanStart(it) < spanned.getSpanEnd(it)
                }
            }
        }
        return found
    }

    private fun startSlide(service: XimeInputMethodService): Int {
        var result = -1
        instrumentation.runOnMainSync { result = service.startDeleteSlide() }
        return result
    }

    private fun updateSlide(service: XimeInputMethodService, count: Int) {
        instrumentation.runOnMainSync { service.updateDeleteSlide(count) }
    }

    private fun finishSlide(service: XimeInputMethodService, commit: Boolean) {
        instrumentation.runOnMainSync { service.finishDeleteSlide(commit) }
    }

    private fun undoSlide(service: XimeInputMethodService, redo: Boolean = false): Boolean {
        var handled = false
        instrumentation.runOnMainSync { handled = service.performEditorUndo(redo = redo) }
        return handled
    }

    private fun await(message: String, timeoutMs: Long = 20_000L, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        throw AssertionError(message)
    }
}
