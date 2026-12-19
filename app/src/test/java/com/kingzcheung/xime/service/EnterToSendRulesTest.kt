package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「聊天会话时将回车替代为发送」识别与判定规则。 */
class EnterToSendRulesTest {

    private fun editorInfo(
        packageName: String,
        imeOptions: Int = 0,
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
    ) = EditorInfo().apply {
        this.packageName = packageName
        this.imeOptions = imeOptions
        this.inputType = inputType
    }

    @Test
    fun `识别聊天软件与常见 AI 对话应用`() {
        assertTrue(EnterToSendRules.isChatApp("com.tencent.mm"))
        assertTrue(EnterToSendRules.isChatApp("com.tencent.mobileqq"))
        assertTrue(EnterToSendRules.isChatApp("com.deepseek.chat"))
        assertTrue(EnterToSendRules.isChatApp("com.aliyun.tongyi"))
        assertTrue(EnterToSendRules.isChatApp("com.openai.chatgpt"))
        assertFalse(EnterToSendRules.isChatApp("com.android.chrome"))
        assertFalse(EnterToSendRules.isChatApp(null))
    }

    @Test
    fun `开关关闭时不接管回车`() {
        val info = editorInfo("com.tencent.mm", EditorInfo.IME_FLAG_NO_ENTER_ACTION)
        assertFalse(EnterToSendRules.shouldSendOnEnter(false, info))
    }

    @Test
    fun `聊天应用且编辑器没有回车动作时接管`() {
        // 通义这类输入框：多行文本 + NO_ENTER_ACTION（默认行为是换行）
        val tongyi = editorInfo(
            "com.aliyun.tongyi",
            imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION or EditorInfo.IME_FLAG_NO_FULLSCREEN,
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        )
        assertTrue(EnterToSendRules.shouldSendOnEnter(true, tongyi))
    }

    @Test
    fun `应用声明搜索等动作时保持原行为`() {
        val search = editorInfo("com.tencent.mm", EditorInfo.IME_ACTION_SEARCH)
        assertFalse(EnterToSendRules.shouldSendOnEnter(true, search))
        val send = editorInfo("com.tencent.mm", EditorInfo.IME_ACTION_SEND)
        assertFalse(EnterToSendRules.shouldSendOnEnter(true, send)) // 原有分支已经会发送
        val done = editorInfo("com.tencent.mm", EditorInfo.IME_ACTION_DONE)
        assertFalse(EnterToSendRules.shouldSendOnEnter(true, done))
    }

    @Test
    fun `没有要发送时的密码输入框不接管`() {
        val password = editorInfo(
            "com.tencent.mm",
            imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION,
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
        )
        assertFalse(EnterToSendRules.shouldSendOnEnter(true, password))
    }

    @Test
    fun `非聊天应用不接管`() {
        val browser = editorInfo("com.android.chrome", EditorInfo.IME_FLAG_NO_ENTER_ACTION)
        assertFalse(EnterToSendRules.shouldSendOnEnter(true, browser))
    }
}
