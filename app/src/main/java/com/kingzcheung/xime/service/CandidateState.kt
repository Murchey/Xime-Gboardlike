package com.kingzcheung.xime.service

import com.kingzcheung.xime.rime.RimeCandidate

/** 纠错插件产出候选的注释标记；候选栏据此在不开启全局注释时仍显示“纠错”提示。 */
internal const val CORRECTION_CANDIDATE_COMMENT = "纠错"

data class CandidateState(
    val candidates: List<String> = emptyList(),
    val candidateComments: List<String> = emptyList(),
    val inputText: String = "",
    val preeditText: String = "",
    val isComposing: Boolean = false,
    val hasNextPage: Boolean = false,
    val hasPrevPage: Boolean = false,
    val associationCandidates: List<String> = emptyList(),
    /** 与 [associationCandidates] 平行的注释（五笔连打显示每个词的编码）。 */
    val associationComments: List<String> = emptyList(),
    val englishNextWords: List<String> = emptyList(),
    val pendingEnglishText: String = "",
    val isShowingRecentClipboard: Boolean = false,
    /** 当前宿主是否支持英文候选的"回删替换"（终端等受限宿主为 false，不展示英文候选）。 */
    val englishReplaceSupported: Boolean = true,
    /** 候选词变换映射（插件 candidate_transform 能力）：与 [candidates] 平行；
     *  空列表 = 纯引擎语义（显示 index 即引擎 index）。见 CandidateAction。 */
    val candidateActions: List<CandidateAction> = emptyList(),
    /** 跨页全量候选（仅候选展开态时由服务层填充，供本地分页与单字筛选）。
     *  空列表 = 未填充或引擎无候选。全局索引用于 selectCandidateByGlobalIndex。 */
    val expandedCandidates: List<RimeCandidate> = emptyList(),
    /** 与 [expandedCandidates] 平行的上屏动作（引擎引用 / 外部纠错候选）。空 = 纯引擎语义。 */
    val expandedActions: List<CandidateAction> = emptyList(),
    /** 编码显示串中的光标偏移（字符，-1 = 末尾/非编辑态）。
     *  全键盘组合态滑动编辑时由服务层从 editingCaretPos 映射（快照比对自愈），供气泡竖线与输入框光标。 */
    val preeditCaretPos: Int = -1,
    /** 滑动解码进行中（抬手结果确定前为 true）：候选栏底部显示滚动 loading 条。 */
    val isGlideDecoding: Boolean = false,
    /** 临时强制显示候选注释（五笔 Z 反查 / 五笔连打：不受全局“编码注释”开关影响）。 */
    val forceCandidateComments: Boolean = false,
)

/**
 * 撤掉联想候选（其余状态原样保留）。
 *
 * 上屏时算出的联想针对的是"刚上屏那个词之后"，光标一移动就不代表当前位置——继续
 * 挂着是错误信息。空列表时返回自身，避免无意义的状态写入触发重组。
 */
internal fun CandidateState.withoutAssociations(): CandidateState =
    if (associationCandidates.isEmpty() && englishNextWords.isEmpty()) this
    else copy(associationCandidates = emptyList(), englishNextWords = emptyList())

internal fun CandidateState.visibleAssociations(englishSuggestions: Boolean): List<String> = when {
    englishNextWords.isNotEmpty() -> if (englishSuggestions) englishNextWords else emptyList()
    pendingEnglishText.isEmpty() -> associationCandidates
    englishSuggestions && englishReplaceSupported -> listOf(pendingEnglishText) + associationCandidates
    else -> emptyList()
}
