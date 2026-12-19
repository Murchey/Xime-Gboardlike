package com.kingzcheung.xime.service

import android.view.inputmethod.EditorInfo

/**
 * 「聊天会话时将回车替代为发送」的识别与判定规则（纯函数，可单测）。
 *
 * 识别按应用包名白名单：聊天软件（QQ、微信、TIM、企业微信、钉钉、飞书、Telegram…）
 * 与常见 AI 对话应用（DeepSeek、豆包、Kimi、通义、文心一言、元宝、ChatGPT、Claude…）。
 * 只有编辑器自己没有声明回车动作（或声明了 NO_ENTER_ACTION）时才接管——搜索框等
 * 声明 IME_ACTION_SEARCH 的输入框保持原行为；密码 / TYPE_NULL 输入框不接管。
 */
object EnterToSendRules {
    val CHAT_APPS: Set<String> = setOf(
        "com.tencent.mm",             // 微信
        "com.tencent.mobileqq",       // QQ
        "com.tencent.tim",            // TIM
        "com.tencent.wework",         // 企业微信
        "com.alibaba.android.rimet",  // 钉钉
        "com.ss.android.lark",        // 飞书
        "org.telegram.messenger",     // Telegram
        "com.whatsapp",               // WhatsApp
        "com.facebook.orca",          // Messenger
    )

    val AI_CHAT_APPS: Set<String> = setOf(
        "com.deepseek.chat",             // DeepSeek
        "com.larus.nova",                // 豆包
        "com.moonshot.kimichat",         // Kimi
        "com.aliyun.tongyi",             // 通义
        "com.baidu.newapp",              // 文小言（文心一言）
        "com.tencent.hunyuan.app.chat",  // 腾讯元宝
        "com.zhipu.android",             // 智谱清言
        "com.iflytek.spark",             // 讯飞星火
        "com.openai.chatgpt",            // ChatGPT
        "com.anthropic.claude",          // Claude
        "com.google.android.apps.bard",  // Gemini
        "com.microsoft.copilot",         // Copilot
        "ai.perplexity.app.android",     // Perplexity
    )

    fun isChatApp(packageName: String?): Boolean =
        packageName != null && (packageName in CHAT_APPS || packageName in AI_CHAT_APPS)

    /** 编辑器是否没有自己的回车动作：未指定 / NONE，或显式 IME_FLAG_NO_ENTER_ACTION。 */
    internal fun hasNoEnterAction(imeOptions: Int): Boolean {
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        return noEnterAction || action == EditorInfo.IME_ACTION_UNSPECIFIED || action == EditorInfo.IME_ACTION_NONE
    }

    /** 纯参数版：设置开启 + 聊天/AI 应用 + 非秘密输入框 + 编辑器没有自己的回车动作。 */
    internal fun shouldSendOnEnter(
        enabled: Boolean,
        packageName: String?,
        imeOptions: Int,
        secretEditor: Boolean,
    ): Boolean = enabled && !secretEditor && isChatApp(packageName) && hasNoEnterAction(imeOptions)

    /** 运行期判定入口。 */
    fun shouldSendOnEnter(enabled: Boolean, editorInfo: EditorInfo?): Boolean {
        if (editorInfo == null) return false
        return shouldSendOnEnter(
            enabled = enabled,
            packageName = editorInfo.packageName,
            imeOptions = editorInfo.imeOptions,
            secretEditor = EditorInfoClassifier.isSecretEditor(editorInfo),
        )
    }
}
