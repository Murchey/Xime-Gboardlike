package com.kingzcheung.xime.service

/**
 * 空格/无候选兜底提交文本：优先 Rime 的 commitComposition（已选中文 + 未识别尾串）。
 * 仅引擎未返回时退回原始编码；T9 的部分提交由应用层维护，仍提交原始输入。
 */
internal fun preferredCompositionCommitText(
    engineCommittedText: String,
    rawInput: String,
    isT9: Boolean,
): String = if (isT9) rawInput else engineCommittedText.ifEmpty { rawInput }

/**
 * 回车/换行/切英文只提交原始编码（英文），不用 commitComposition 的混合文本；
 * 避免把拼音编码与已选中文拼成半中半英上屏。
 */
internal fun preferredRawCommitText(engineInput: String, fallbackInput: String): String =
    engineInput.ifEmpty { fallbackInput }
