package com.kingzcheung.xime.service

/**
 * 当前组合提交文本的兜底选择。
 *
 * Rime 的 commitComposition 已包含已选候选与未识别尾串；仅引擎未返回时退回原始编码。
 * T9 的部分提交由应用层维护，仍提交原始输入。
 */
internal fun preferredCompositionCommitText(
    engineCommittedText: String,
    rawInput: String,
    isT9: Boolean,
): String = if (isT9) rawInput else engineCommittedText.ifEmpty { rawInput }
