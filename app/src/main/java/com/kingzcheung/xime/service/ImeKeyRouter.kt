package com.kingzcheung.xime.service

import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.service.CandidateAction
import com.kingzcheung.xime.correction.CorrectionPriors
import com.kingzcheung.xime.correction.KeyTapLogger
import com.kingzcheung.xime.keyboard.OverlayRoute
import com.kingzcheung.xime.rime.RimeCandidate
import com.kingzcheung.xime.rime.T9CommitText
import com.kingzcheung.xime.rime.resolveRimeCandidateIndex
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState
import com.kingzcheung.xime.ui.keyboard.isT9Schema
import com.kingzcheung.xime.ui.keyboard.usesEnglishKeyboard
import com.kingzcheung.xime.settings.WubiPinyinReverse
import com.kingzcheung.xime.settings.WubiSchemas
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * 按键输入路由。
 *
 * 承载按键派发（handleKeyPress）、长按退格合并、候选选择/翻页、计算器候选等逻辑。
 * 所有共享状态通过 service 引用访问（同模块 internal 成员）。
 */
/**
 * 把带「纠错」标注的候选整体插到首个正常候选之后；其余正常候选顺延。
 * 动作列表逐位映射回引擎原始索引（actions 为空 = 引擎语义即位置索引）。
 * 仅当正常候选与纠错候选同时存在时才重排；空码救回（只有纠错候选）保持原样。
 */
internal fun promoteCorrectionCandidates(
    candidates: List<RimeCandidate>,
    actions: List<CandidateAction>,
): Pair<Array<RimeCandidate>, List<CandidateAction>>? {
    val correctionIdx = candidates.indices.filter { candidates[it].comment == CORRECTION_CANDIDATE_COMMENT }
    if (correctionIdx.isEmpty()) return null
    val normalIdx = candidates.indices.filter { candidates[it].comment != CORRECTION_CANDIDATE_COMMENT }
    if (normalIdx.isEmpty()) return null
    val order = listOf(normalIdx.first()) + correctionIdx + normalIdx.drop(1)
    val newCandidates = order.map { candidates[it] }.toTypedArray()
    val newActions = order.map { if (actions.isEmpty()) CandidateAction.engine(it) else actions[it] }
    return newCandidates to newActions
}

/** T9 full commit 直写用户库绕过 Memory 门控；隐私输入与密码框都禁止写入。 */
internal fun canMemorizeT9Selection(privacyInputEnabled: Boolean, secretEditor: Boolean): Boolean =
    !privacyInputEnabled && !secretEditor

internal class ImeKeyRouter(private val service: XimeInputMethodService) {
    private companion object {
        /** 引擎未就绪时缓存按键的上限，防止异常堆积。 */
        const val MAX_PENDING_KEYS = 64
    }

    private data class PendingKey(
        val key: String,
        val shifted: Boolean,
        val searchGeneration: Int?,
        val sentenceAutoShift: Boolean,
    )

    // 引擎冷启动/切方案竞态期：按键先入队，引擎就绪后按序补发，避免"切换输入法后短时间无法打字"。
    private val pendingKeys = ArrayDeque<PendingKey>()
    private var flushScheduled = false
    private val pendingJobs = AtomicInteger()

    /** 只能在旧按键落盘后建立滑轨快照，不通过废弃旧任务来抢先删除。 */
    internal fun isIdleForDeleteSlide(): Boolean = synchronized(pendingKeys) {
        pendingKeys.isEmpty() && pendingJobs.get() == 0
    }

    private fun enqueueKeyJob(job: Job) {
        pendingJobs.incrementAndGet()
        job.invokeOnCompletion {
            pendingJobs.decrementAndGet()
            service.mainHandler.postDelayed({ service.refreshSentenceAutoShift() }, 40)
        }
        if (service.keyJobs.trySend(job).isFailure) job.cancel()
    }

    @Volatile
    internal var searchCommitGeneration: Int? = null
        private set
    /** 五笔 z 键拼音反查：当前反查编码（空串 = 不在反查模式）。 */
    @Volatile private var wubiReverseLookupInput = ""

    /** 离开输入会话/切换编辑框/切方案时清掉 Z 反查状态，避免下次输入拼进旧串。 */
    internal fun resetWubiReverseLookup() {
        wubiReverseLookupInput = ""
    }

    private fun isWubiReverseLookupActive(): Boolean = wubiReverseLookupInput.isNotEmpty()

    internal fun expandedWubiReverseCandidates(state: CandidateState): List<RimeCandidate>? {
        val input = wubiReverseLookupInput
        if (input.isEmpty()) return null
        if (input != state.inputText) return emptyList()
        return state.candidates.mapIndexed { index, text ->
            RimeCandidate(text, state.candidateComments.getOrNull(index).orEmpty())
        }
    }

    private fun updateWubiReverseLookup(input: String) {
        val query = input.drop(1)
        val results = if (query.isEmpty()) emptyArray() else wubiReverseCandidates(query)
        wubiReverseLookupInput = input
        service.candidateState.value = service.candidateState.value.copy(
            inputText = input,
            preeditText = if (input.isEmpty()) "" else "$input〔拼音〕",
            isComposing = input.isNotEmpty(),
            candidates = results.map { it.text },
            candidateComments = results.map { it.comment },
            candidateActions = emptyList(),
            expandedCandidates = if (service.keyboardViewModel.candidatePageExpanded.value) {
                results.toList()
            } else emptyList(),
            expandedActions = emptyList(),
            hasNextPage = false,
            hasPrevPage = false,
            associationCandidates = emptyList(),
            associationComments = emptyList(),
            forceCandidateComments = input.isNotEmpty() && SettingsPreferences.isWubiReverseLookupShowCode(service),
        )
    }

    /** 五笔方案自己的词典只有字根码；拼音反查改查随包 pinyin_simp 词表。 */
    private fun wubiReverseCandidates(pinyinQuery: String): Array<RimeCandidate> {
        val words = WubiPinyinReverse.lookup(service, pinyinQuery, 50)
        if (words.isEmpty()) return emptyArray()
        val showCode = SettingsPreferences.isWubiReverseLookupShowCode(service)
        return words.map { word ->
            RimeCandidate(
                word,
                if (showCode) WubiPinyinReverse.primaryCode(service.rimeEngine.lookupText(word)) else "",
            )
        }.toTypedArray()
    }

    /** 引擎是否已能接收按键（已初始化且会话就绪）。 */
    private fun engineReady(): Boolean {
        if (!com.kingzcheung.xime.rime.RimeEngine.isInitialized()) return false
        // getCurrentSchema 无会话返回空串，作为"会话就绪"的轻量代理
        return service.rimeEngine.getCurrentSchema().isNotEmpty() ||
            service.rimeEngine.isAsciiMode()
    }

    /** 把缓存的按键按原顺序补发到正常处理链路。 */
    private fun flushPendingKeys() {
        val batch = synchronized(pendingKeys) {
            flushScheduled = false
            if (pendingKeys.isEmpty()) return
            if (!engineReady()) {
                scheduleFlush()
                return
            }
            val b = pendingKeys.toList()
            pendingJobs.incrementAndGet() // 缓存出队到重新入队之间也视为忙碌
            pendingKeys.clear()
            b
        }
        try {
            batch.forEach { p ->
                if (p.searchGeneration == null || com.kingzcheung.xime.ui.emoji.EmojiSearchInput.isCurrentSearch(p.searchGeneration)) {
                    handleKeyPress(p.key, p.shifted, sentenceAutoShift = p.sentenceAutoShift)
                }
            }
        } finally {
            pendingJobs.decrementAndGet()
        }
    }

    private fun scheduleFlush() {
        synchronized(pendingKeys) {
            if (flushScheduled) return
            flushScheduled = true
        }
        service.serviceScope.launch(service.keyProcessingDispatcher) {
            // 轮询等待引擎就绪（冷启动/切方案窗口通常 <1s），就绪后补发缓存按键
            repeat(40) {
                if (engineReady()) {
                    flushPendingKeys()
                    return@launch
                }
                kotlinx.coroutines.delay(25)
            }
            // 超时仍未就绪：丢弃过期按键，避免无限堆积
            synchronized(pendingKeys) {
                pendingKeys.clear()
                flushScheduled = false
            }
        }
    }


    /**
     * 候选词变换（hotPath 插件能力）+ 发送 UI 更新。
     * 必须在 key-processing 线程调用：同步等插件至多 15ms；
     * 超时/失败/插件不干预（null）均回退原始候选（actions 为空 = 纯引擎语义）。
     */
    private fun sendTransformedResult(
        result: com.kingzcheung.xime.rime.RimeProcessResult,
        editorSession: Long = service.editorUndoSession,
        afterUpdate: (suspend () -> Unit)? = null,
    ) {
        var transformed = service.candidateTransform.transformFor(result)
        // 插件不干预时，整句 n-best 重排只替换候选顺序并带原页动作映射；禁用/模型缺失自动原序。
        if (transformed == null && !result.isAsciiMode && result.inputText.isNotEmpty()) {
            transformed = service.candidateRerank.rerank(result.candidates.toList(), result.inputText)
        }
        // 调试用组合快照不记录候选、预编辑和上屏原文。
        if (KeyTapLogger.enabled) {
            KeyTapLogger.recordComposition(
                result.committedText.length, result.isAsciiMode,
                result.candidates.map { it.comment == CORRECTION_CANDIDATE_COMMENT }
            )
        }

        // 邻键误触纠错：把按键几何先验与当前组合编码对齐后送入 librime 插件
        // （候选生成/打分/出词/排序都在插件内完成，用同一份词典与用户词典）。
        // 编码为空/不一致时清空先验，插件拿不到对齐先验会直接返回空 → 结构性不误纠。
        CorrectionPriors.syncWithComposition(result.inputText)

        // 纠错候选升位：渲染层把纠错候选提到首选之后（二选起）。语义：首选必须留给
        // 正常候选（无法确认用户真的按错了），但纠错埋到几十名开外就失去了意义。
        val baseCandidates = transformed?.candidates ?: result.candidates.toList()
        val baseActions = transformed?.actions ?: emptyList()
        val promoted = promoteCorrectionCandidates(baseCandidates, baseActions)

        service.uiEventChannel.trySend {
            if (editorSession != service.editorUndoSession) return@trySend
            service.sessionController.updateUIWithResult(
                result.copy(candidates = (promoted?.first?.toList() ?: baseCandidates).toTypedArray()),
                promoted?.second ?: baseActions
            )
            if (afterUpdate != null) afterUpdate()
        }
    }

    internal fun handleKeyPress(key: String, isShifted: Boolean, sentenceAutoShift: Boolean = false) {
        // 空键无任何按键语义，且下游 Rime 路由按 key[0] 取码（key.lowercase()[0]），
        // 空串会越界崩溃（2026-09-14 真机实证：滑动手势 commit 值为空时触发）。
        if (key.isEmpty()) return
        val sentenceAutoCap = sentenceAutoShift
        if (key == "undo" || key == "redo" || key == "undo_clear") {
            if (com.kingzcheung.xime.ui.emoji.EmojiSearchInput.searchMode) return
            finishDeleteBatch()
            val session = service.editorUndoSession
            postRimeJob {
                withContext(Dispatchers.Main) {
                    if (session != service.editorUndoSession) return@withContext
                    val hasInput = hasInputState(service.candidateState.value)
                    if (key == "undo_clear" && hasInput) return@withContext
                    val redo = key == "redo"
                    if (!hasInput && service.performEditorUndo(redo)) return@withContext
                    if (hasInput) service.invalidateEditorUndo()
                    val text = service.lastClearedText
                    if (!redo && text.isNotEmpty() && service.isUndoAnchorValid()) {
                        service.currentInputConnection?.let { ic ->
                            service.noteSelfWriteCaretDelta(text.length)
                            if (ic.commitText(text, 1)) {
                                service.lastClearedText = ""
                                service.lastUndoAnchorText = null
                            }
                        }
                    } else if (key != "undo_clear") {
                        service.sendNativeEditorUndo(redo)
                    }
                }
            }
            return
        }
        if (key != "delete") finishDeleteBatch(invalidateUndo = key != "clear_all")
        // 敲键即视为"用户要正常输入"：结束还在跑的滑动解码，避免 loading 残影挡住操作
        service.abortGlideDecoding()
        // 引擎冷启动/切方案竞态：引擎未就绪时缓存按键，就绪后按序补发，避免"无法打字"
        if (!engineReady()) {
            synchronized(pendingKeys) {
                if (pendingKeys.size < MAX_PENDING_KEYS) {
                    val search = com.kingzcheung.xime.ui.emoji.EmojiSearchInput
                    pendingKeys.addLast(
                        PendingKey(
                            key = key,
                            shifted = isShifted,
                            searchGeneration = search.generation.takeIf { search.searchMode },
                            sentenceAutoShift = sentenceAutoCap,
                        )
                    )
                }
            }
            scheduleFlush()
            return
        }
        // 只有空格参与“连按两次”窗口；任何其他按键都中断计数。
        if (key != "space") service.lastSpaceCommitAt = 0L
        // 搜索按键与候选共用 FIFO，执行时再判断组合，避免快打后的空格读到旧状态。
        val emojiSearch = com.kingzcheung.xime.ui.emoji.EmojiSearchInput
        if (service.uiState.value.showEmojiPanel && emojiSearch.searchMode &&
            (key.length == 1 || key in listOf("delete", "space", "enter", "newline", "word_separator", "clear_all", "clear_composition", "ime_switch", "ime_switch_panel"))
        ) {
            val generation = emojiSearch.generation
            postRimeJob {
                if (!emojiSearch.isCurrentSearch(generation)) return@postRimeJob
                handleEmojiSearchKey(key, isShifted, generation)
            }
            return
        }
        if (service.uiState.value.toolPanelInputFocused) {
            val candState = service.candidateState.value
            val hasComposing = candState.isComposing || candState.inputText.isNotEmpty()
            when (key) {
                "enter" -> {
                    if (hasComposing) {
                        // 组合态：先把拼音提交进面板输入框，再触发生成
                        val input = candState.inputText
                        service.mainHandler.post {
                            ToolPanelEditTextHolder.editText?.let { et ->
                                val start = et.selectionStart.coerceAtLeast(0)
                                et.text?.replace(start, et.selectionEnd.coerceAtLeast(start), input)
                                try { et.setSelection(start + input.length) } catch (_: Exception) {}
                            }
                            service.rimeEngine.clearComposition()
                            service.candidateState.value = service.candidateState.value.copy(
                                inputText = "",
                                preeditText = "",
                                pendingEnglishText = "",
                                candidates = emptyList(),
                                candidateComments = emptyList(),
                                associationCandidates = emptyList(),
                                isComposing = false,
                                candidateActions = emptyList()
                            )
                        }
                    }
                    service.triggerToolPanelGenerate()
                    return
                }
                "delete" -> {
                    if (hasComposing) {
                        // 组合态：退格走 Rime，更新候选栏
                        service.rimeEngine.processKey(0xff08, 0)
                        val result = service.rimeEngine.getProcessResult(true)
                        if (result.inputText.isEmpty()) {
                            service.rimeEngine.clearComposition()
                        }
                        sendTransformedResult(result)
                    } else {
                        ToolPanelEditTextHolder.editText?.let { et ->
                            val start = et.selectionStart.coerceAtLeast(0)
                            val end = et.selectionEnd.coerceAtLeast(start)
                            if (start == end && start > 0) {
                                et.text?.delete(start - 1, start)
                                try { et.setSelection(start - 1) } catch (_: Exception) {}
                            } else if (end > start) {
                                et.text?.delete(start, end)
                                try { et.setSelection(start) } catch (_: Exception) {}
                            }
                        }
                    }
                    return
                }
                "space" -> {
                    if (hasComposing && candState.candidates.isNotEmpty()) {
                        // 组合态：空格选第一个候选（key-processing 队列保序）
                        postRimeJob { selectCandidateAsync(0) }
                    } else {
                        ToolPanelEditTextHolder.editText?.let { et ->
                            val start = et.selectionStart.coerceAtLeast(0)
                            et.text?.insert(start, " ")
                            try { et.setSelection(start + 1) } catch (_: Exception) {}
                        }
                    }
                    return
                }
                else -> {
                    if (key.length == 1) {
                        val isLetter = key[0] in 'a'..'z' || key[0] in 'A'..'Z'
                        val isChineseMode = !service.uiState.value.isAsciiMode
                        if (isLetter && isChineseMode) {
                            // 中文模式：字母进 Rime 拼音组合，候选栏选词后经 commitText 重定向进面板输入框
                            val keyCode = key[0].lowercaseChar().code
                            val result = service.rimeEngine.processKeyAndGetResult(keyCode, 0, sentenceStartAutoCap = false)
                            if (result.processed) {
                                sendTransformedResult(result)
                            }
                            return
                        }
                        val char = if (isShifted) key.uppercase() else key
                        ToolPanelEditTextHolder.editText?.let { et ->
                            val start = et.selectionStart.coerceAtLeast(0)
                            et.text?.insert(start, char)
                            try { et.setSelection(start + char.length) } catch (_: Exception) {}
                        }
                        return
                    }
                }
            }
        }
        // 表单显示期间（无论 EditText 是否持有焦点）都拦截：
        // 焦点可能因点击表单外区域丢失，此时回车仍应提交并关闭表单、
        // 退格仍应作用于表单输入框，否则按键落入普通输入语义造成"关闭无效"。
        if (service.uiState.value.showQuickSendForm) {
            when (key) {
                "enter" -> {
                    val editText = QuickSendFormEditTextHolder.editText
                    val codeEditText = QuickSendFormCodeEditTextHolder.editText
                    val text = editText?.text?.toString() ?: ""
                    val code = codeEditText?.text?.toString()?.trim() ?: ""
                    val s = service.uiState.value
                    val editingId = s.quickSendEditingItemId
                    val clipboardId = s.quickSendEditClipboardItemId
                    if (text.isNotBlank()) {
                        when {
                            clipboardId != null ->
                                service.keyboardViewModel.updateClipboardItemText(clipboardId, text)
                            editingId != null ->
                                service.keyboardViewModel.updateQuickSendItem(editingId, text, code)
                            else -> service.keyboardViewModel.addQuickSendText(text, code)
                        }
                    }
                    service.uiState.value = s.copy(
                        showQuickSendForm = false,
                        quickSendFormFocused = false,
                        quickSendCodeFocused = false,
                        quickSendEditingItemId = null,
                        quickSendEditingItemText = "",
                        quickSendEditingItemCode = "",
                        quickSendEditClipboardItemId = null
                    )
                    QuickSendFormEditTextHolder.editText = null
                    QuickSendFormCodeEditTextHolder.editText = null
                    service.keyboardViewModel.showOverlay(OverlayRoute.Clipboard(if (clipboardId != null) 0 else 1))
                    return
                }
                "delete" -> {
                    val candState = service.candidateState.value
                    val isComposing = candState.isComposing || candState.inputText.isNotEmpty()
                    if (isComposing) {
                        // Rime 有组合态 → 转发退格到 Rime 清空候选字母/联想词
                        service.rimeEngine.processKey(0xff08, 0)
                        val result = service.rimeEngine.getProcessResult(true)
                        if (result.inputText.isEmpty()) {
                            service.rimeEngine.clearComposition()
                        }
                        sendTransformedResult(result)
                    } else {
                        // 无组合态 → 按焦点路由删除表单内（文本框/触发编码框）已上屏文字
                        service.deleteInQuickSendForm()
                    }
                    return
                }
            }
        }
        // 常驻语音模式下开始打字：先结束语音会话（提交已识别文本），再处理按键
        val current = service.uiState.value
        if (current.isVoiceMode && current.voiceSticky) {
            // 回车/换行会立即触发宿主动作（聊天应用里回车即"发送"）：必须先封口，
            // 否则收尾等待中的最终结果在发送之后才落进输入框，内容重复/错位。
            if (key == "enter" || key == "newline") {
                service.sealVoiceSessionForSend()
            } else {
                service.endVoiceSession()
            }
        }
        // 长按退格以固定频率重复派发，走合并路径，避免任务堆积导致候选栏抖动
        if (key == "delete") {
            handleDeleteKey()
            return
        }
        val session = service.editorUndoSession
        val job = service.serviceScope.launch(service.keyProcessingDispatcher, start = CoroutineStart.LAZY) {
            if (session != service.editorUndoSession) return@launch
            val state = service.uiState.value
            val candState = service.candidateState.value
            val englishDirectPrimary = SettingsPreferences.isEnglishDirectPrimaryEnabled(service) &&
                usesEnglishKeyboard(state.isAsciiMode, state.currentSchemaId)
            var needsUIUpdate = false
            var pendingResult: com.kingzcheung.xime.rime.RimeProcessResult? = null
            var committedText: String? = null
            
            when (key) {
                "clear_composition" -> {
                    // 只清输入态（预编辑/候选/联想/partial 累积/计算器/左栏），不动已上屏文本。
                    // 清理逻辑见 clearInputStateForKeys()（与 clear_all 输入态分支共用）。
                    clearInputStateForKeys()
                    needsUIUpdate = true
                }
                // command: show_ime_picker 的值同样走按键路由；弹选择器要在主线程
                "show_ime_picker" -> withContext(Dispatchers.Main) {
                    service.executeCommand("show_ime_picker")
                }
                "clear_all" -> {
                    if (hasInputState(candState)) {
                        val pendingEnglish = candState.pendingEnglishText
                        if (pendingEnglish.isNotEmpty()) {
                            val removed = withContext(Dispatchers.Main) {
                                service.replaceBeforeCursor(pendingEnglish, "")
                            }
                            if (removed) service.lastClearedText = pendingEnglish
                        } else {
                            service.lastClearedText = candState.inputText
                        }
                        clearInputStateForKeys()
                        withContext(Dispatchers.Main) {
                            service.lastUndoAnchorText = service.currentInputConnection
                                ?.getTextBeforeCursor(XimeInputMethodService.UNDO_TEXT_WINDOW, 0)?.toString()
                        }
                    } else {
                        service.calculatorEngine.clear()
                        updateCalculatorCandidates()
                        withContext(Dispatchers.Main) {
                            service.clearEditorText()
                            service.predictionManager.invalidatePendingPredictions()
                            service.dismissEnglishSuggestions()
                        }
                    }
                    needsUIUpdate = true
                }
                "enter" -> {
                    // 动态回车：组合态提交编码；空闲态按编辑器 imeOptions 执行动作（发送/搜索/下一项…）或换行。
                    service.calculatorEngine.clear()
                    updateCalculatorCandidates()
                    if (candState.isComposing && !englishDirectPrimary) {
                        commitComposingInput(candState, state.currentSchemaId)
                        needsUIUpdate = true
                    } else {
                        service.rimeEngine.clearComposition()
                        withContext(Dispatchers.Main) {
                            val editorInfo = service.currentInputEditorInfo
                            val imeOptions = editorInfo?.imeOptions ?: 0
                            val action = imeOptions and EditorInfo.IME_MASK_ACTION
                            val noEnterAction = imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
                            // 聊天会话时将回车替代为发送：仅在已知聊天/AI 应用且编辑器没声明回车动作时接管
                            val sendOnEnter = EnterToSendRules.shouldSendOnEnter(
                                SettingsPreferences.isEnterToSendInChatEnabled(service),
                                editorInfo,
                            )
                            when {
                                sendOnEnter ->
                                    service.currentInputConnection?.performEditorAction(EditorInfo.IME_ACTION_SEND)
                                noEnterAction -> service.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                                action == EditorInfo.IME_ACTION_GO ||
                                action == EditorInfo.IME_ACTION_SEARCH ||
                                action == EditorInfo.IME_ACTION_SEND ||
                                action == EditorInfo.IME_ACTION_NEXT ||
                                action == EditorInfo.IME_ACTION_DONE ->
                                    service.currentInputConnection?.performEditorAction(action)
                                else -> service.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                            }
                        }
                    }
                    resetEnterLikeCandidates(state.currentSchemaId)
                }
                "newline" -> {
                    // 纯换行：无视编辑器 imeOptions，恒定发送换行；组合态先提交编码再换行。
                    service.calculatorEngine.clear()
                    updateCalculatorCandidates()
                    if (candState.isComposing && !englishDirectPrimary) {
                        commitComposingInput(candState, state.currentSchemaId)
                        needsUIUpdate = true
                    } else {
                        service.rimeEngine.clearComposition()
                    }
                    withContext(Dispatchers.Main) { service.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
                    resetEnterLikeCandidates(state.currentSchemaId)
                }
                "space" -> {
                    val pendingEnglish = candState.pendingEnglishText
                    val now = SystemClock.uptimeMillis()
                    val lastSpaceAt = service.lastSpaceCommitAt
                    val doubleSpaceEnabled = SettingsPreferences.isDoubleSpacePunctuationEnabled(service)
                    val doubleSpacePunctuation = SettingsPreferences.getDoubleSpacePunctuation(service)
                    val withinDoubleSpaceWindow = doubleSpaceEnabled &&
                        pendingEnglish.isEmpty() && !candState.isComposing &&
                        lastSpaceAt > 0L && now >= lastSpaceAt &&
                        now - lastSpaceAt <= DoubleSpacePunctuation.TIMEOUT_MS
                    // 只有确实可能触发时才读输入框，普通空格路径零额外 IPC。
                    // 取光标前 2 个字符：末尾必须是空格，且空格前还得有可见字符，
                    // 否则「行首连按两次空格」也会满足条件而凭空插入标点。
                    val previousText = if (withinDoubleSpaceWindow) {
                        withContext(Dispatchers.Main) {
                            runCatching {
                                // 前缀要能容纳自定义标点字符串（长度 + 1 的空格）
                                service.currentInputConnection?.getTextBeforeCursor(
                                    maxOf(2, doubleSpacePunctuation.length + 1), 0
                                )?.toString()
                            }.getOrNull()
                        }
                    } else null

                    if (DoubleSpacePunctuation.shouldReplace(
                            doubleSpaceEnabled, previousText, lastSpaceAt, now, doubleSpacePunctuation
                        )
                    ) {
                        val punctuation = doubleSpacePunctuation
                        withContext(Dispatchers.Main) {
                            val ic = service.currentInputConnection
                            // 删掉第一次空格再上屏标点，避免出现「 。」；删除失败则退回普通空格。
                            if (ic != null && ic.deleteSurroundingText(1, 0)) {
                                // 第一次空格可能已经触发联想；替换为标点前清掉旧联想，避免候选栏残留。
                                service.candidateState.value = service.candidateState.value.copy(
                                    associationCandidates = emptyList()
                                )
                                service.commitText(punctuation)
                            } else {
                                service.commitText(" ")
                            }
                            service.lastSpaceCommitAt = 0L
                        }
                        needsUIUpdate = true
                    } else if (pendingEnglish.isNotEmpty()) {
                        // 直接上屏模式：词已逐字落盘，此处只提交空格并结束本轮英文输入。
                        withContext(Dispatchers.Main) {
                            service.commitText(" ")
                            service.lastSpaceCommitAt = now
                            service.candidateState.value = service.candidateState.value.copy(
                                pendingEnglishText = "",
                                associationCandidates = emptyList()
                            )
                            if (state.isAsciiMode) service.refreshEnglishNextWords()
                        }
                    } else if (candState.isComposing) {
                        service.lastSpaceCommitAt = 0L
                        if (candState.candidates.isNotEmpty()) {
                            selectCandidateAsync(0)
                        } else {
                            // 长串部分确认后可能只剩无法识别的原始尾串、候选为空。
                            // 由 Rime 提交当前组合（已选中文候选 + 未识别尾串），不再用原始全串覆盖。
                            val t9Schema = isT9Schema(state.currentSchemaId)
                            val rawInput = candState.inputText
                            val commitText = preferredCompositionCommitText(
                                engineCommittedText = if (t9Schema) "" else service.rimeEngine.commitComposition(),
                                rawInput = rawInput,
                                isT9 = t9Schema,
                            )
                            if (commitText.isNotEmpty()) {
                                withContext(Dispatchers.Main) {
                                    service.commitText(commitText)
                                    service.candidateState.value = service.candidateState.value.copy(
                                        inputText = "",
                                        preeditText = "",
                                        isComposing = false,
                                        pendingEnglishText = "",
                                        candidates = emptyList(),
                                        candidateComments = emptyList(),
                                        associationCandidates = emptyList(),
                                        candidateActions = emptyList()
                                    )
                                }
                                service.rimeEngine.clearComposition()
                                // T9模式：清空partialCommit累积文本，避免下一轮输入
                                // preedit中残留上一轮的提交内容（如"看"→下一轮"看jihua"）
                                if (t9Schema) {
                                    withContext(Dispatchers.Main) {
                                        service.t9PartialSegments.clear()
                                        service.uiState.value = service.uiState.value.copy(
                                            t9ResetSignal = service.uiState.value.t9ResetSignal + 1,
                                            t9RightCandidateSelectedCount = 0,
                                            t9SelectedCandidatePinyin = ""
                                        )
                                    }
                                }
                                needsUIUpdate = true
                            }
                        }
                    } else if (state.isAsciiMode &&
                        candState.englishNextWords.isNotEmpty() &&
                        SettingsPreferences.isEnglishSpaceCommitAssociationEnabled(service) &&
                        !englishDirectPrimary
                    ) {
                        // 英文联想也支持空格直接上屏首个续词；单次/连续由 selectEnglishNextWord 统一处理。
                        service.lastSpaceCommitAt = 0L
                        val association = candState.englishNextWords.first()
                        withContext(Dispatchers.Main) {
                            service.selectEnglishNextWord(association)
                        }
                    } else if (!state.isAsciiMode &&
                         !englishDirectPrimary &&
                         candState.englishNextWords.isEmpty() &&
                         SettingsPreferences.isSpaceCommitAssociationEnabled(service) &&
                        candState.associationCandidates.isNotEmpty()
                    ) {
                        // 空格上屏联想候选（中文模式 + 开关开启 + 联想候选存在）：上屏第一个联想词。
                        // 仅中文联想——英文模式此分支不生效，空格保持上屏空格字符；
                        // 连续联想模式：commitText 会自动触发下一轮推理（一直上屏一直推理）；
                        // 单次联想模式：先置抑制标志，上屏引发的那轮推理被跳过并清空联想候选。
                        service.lastSpaceCommitAt = 0L
                        val association = candState.associationCandidates.first()
                        withContext(Dispatchers.Main) {
                            if (SettingsPreferences.isSingleAssociationMode(service)) {
                                service.predictionManager.suppressNextPredictionOnce()
                            }
                            service.commitText(association)
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            service.commitText(" ")
                            service.lastSpaceCommitAt = now
                            if (state.isAsciiMode) service.refreshEnglishNextWords()
                        }
                    }
                }
                "word_separator" -> {
                    if (candState.isComposing || candState.inputText.isNotEmpty()) {
                        val rankPreceding = service.pinyinRankPreceding(session)
                        if (session != service.editorUndoSession) return@launch
                        val raw = service.rimeEngine.getInput()
                        val caretAt = service.editingCaretPos
                        if (caretAt in 0 until raw.length) {
                            // 编码编辑光标在中间：分隔符插到光标处（与字母插入同路径），
                            // 不做自动音节切分，由用户手动切分（xi' + an）
                            val newInput = raw.substring(0, caretAt) + "'" + raw.substring(caretAt)
                            service.editingCaretPos = caretAt + 1
                            service.editingCaretInput = newInput
                            service.rimeEngine.setInput(newInput, rankPreceding)
                            sendTransformedResult(service.rimeEngine.getProcessResult(true)) {
                                if (service.calculatorEngine.isActive()) updateCalculatorCandidates()
                            }
                        } else {
                            // 输入末尾插入分隔符（0x27 = '）
                            val result = service.rimeEngine.processKeyAndGetResult(0x27, 0, preceding = rankPreceding)
                            if (result.processed) {
                                sendTransformedResult(result)
                            } else {
                                needsUIUpdate = true
                            }
                        }
                    } else {
                        needsUIUpdate = true
                    }
                }
                "shift" -> {
                }
                "mode_change" -> {
                }
                "ime_switch" -> service.schemaController.cycleLanguageKey()
                "ime_switch_panel" -> {
                    // 面板来源走 PANEL_SYNC：不持久化，见 dispatchAsciiSwitch
                    dispatchAsciiSwitch(persist = false)
                }
                "abc" -> {
                    service.calculatorEngine.clear()
                    updateCalculatorCandidates()
                }
                "number", "common_symbol" -> {
                    // Number/CommonSymbol 内部切换由 KeyboardView 的 key handler 处理
                }
                "emoji" -> {
                    withContext(Dispatchers.Main) {
                        service.openEmojiPanel()
                    }
                }
                else -> {
                    val isNumberKeyboard = service.keyboardViewModel.keyboardState.value is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.Number
                    val isCommonSymbolKeyboard = service.keyboardViewModel.keyboardState.value is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.CommonSymbol

                    val routeResult = com.kingzcheung.xime.calculator.routeCalculatorKey(
                        key = key,
                        isNumberKeyboard = isNumberKeyboard,
                        isCommonSymbolKeyboard = isCommonSymbolKeyboard,
                        calculatorEngine = service.calculatorEngine,
                    )
                    if (routeResult is com.kingzcheung.xime.calculator.CalculatorRouteResult.Handled) {
                        withContext(Dispatchers.Main) { service.commitText(routeResult.commitText) }
                        if (isNumberKeyboard) updateCalculatorCandidates()
                        needsUIUpdate = true
                        return@launch
                    }

                    val pendingEnglish = candState.pendingEnglishText
                    val isEnglish = usesEnglishKeyboard(state.isAsciiMode, state.currentSchemaId)
                    val isDigitKey = key.length == 1 && key[0] in '0'..'9'
                    val isCalcOpKey = key.length == 1 && key[0] in "+-*/."
                    val isLetterKey = key.length == 1 &&
                        (key[0] in 'a'..'z' || key[0] in 'A'..'Z')
                    
                    // 非计算器键清除计算器状态
                    if (!isDigitKey && !isCalcOpKey) {
                        if (service.calculatorEngine.isActive() || service.calculatorEngine.getCandidate() != null) {
                            service.calculatorEngine.clear()
                            updateCalculatorCandidates()
                        }
                    }
                    
                    // 计算器模式：追踪数字、运算符和小数点
                    if (isDigitKey || isCalcOpKey) {
                        if (isDigitKey || key == ".") {
                            service.calculatorEngine.handleDigit(key)
                        } else {
                            service.calculatorEngine.handleOperator(key)
                        }
                        updateCalculatorCandidates()
                    }
                    
                    // 数字选词拦截（插件候选变换存在时）：数字键不进入引擎——rime 会自行选
                    // 引擎候选并返回 committedText，绕过插件候选；映射为对应位置显示候选的
                    // 点击（selectCandidateAsync 按 candidateActions 分流上屏）。
                    // actions 为空（无变换）时保持原生数字选词行为不变。
                    if (!isEnglish && candState.isComposing &&
                        key.length == 1 && key[0] in '1'..'9'
                    ) {
                        val actions = service.candidateState.value.candidateActions
                        val digitIndex = key[0] - '1'
                        if (actions.isNotEmpty() && digitIndex < service.candidateState.value.candidates.size) {
                            selectCandidateAsync(digitIndex)
                            return@launch
                        }
                    }

                    // 所有按键统一经过 Rime 引擎
                    // 字母键不进入此分支（即使 pendingEnglish 非空），需要继续积累编码
                    // 英文键盘下非字母键（QWERTY 上滑的数字/符号、数字/符号面板、实体键盘符号）
                    // 直接上屏 ASCII，不进入 Rime 标点转换与 pendingEnglish 累积。
                    if ((isEnglish || pendingEnglish.isNotEmpty()) && !isLetterKey) {
                        // 英文方案候选模式下已有未上屏的英文组合：先收尾当前英文，再提交符号。
                        if (isEnglish && !state.isAsciiMode &&
                            (candState.isComposing || service.rimeEngine.getInput().isNotEmpty())
                        ) {
                            val current = service.candidateState.value
                            if (current.candidates.isNotEmpty()) {
                                selectCandidateAsync(0)
                            } else {
                                val raw = preferredRawCommitText(
                                    service.rimeEngine.getInput(),
                                    current.inputText.ifEmpty { candState.inputText },
                                )
                                if (raw.isNotEmpty()) {
                                    withContext(Dispatchers.Main) {
                                        if (session == service.editorUndoSession) service.commitText(raw)
                                    }
                                }
                                service.rimeEngine.clearComposition()
                                withContext(Dispatchers.Main) {
                                    service.candidateState.value = service.candidateState.value.copy(
                                        inputText = "",
                                        preeditText = "",
                                        isComposing = false,
                                        candidates = emptyList(),
                                        candidateComments = emptyList(),
                                        candidateActions = emptyList(),
                                    )
                                }
                            }
                        }
                        val finalKey = key
                        withContext(Dispatchers.Main) {
                            // 直接上屏模式：pendingEnglish 对应字符已逐字落盘，只提交增量键值。
                            if (session != service.editorUndoSession) return@withContext
                            service.commitEnglishPunctuationKey(finalKey)
                            service.candidateState.value = service.candidateState.value.copy(
                                pendingEnglishText = "",
                                associationCandidates = emptyList()
                            )
                        }
                    } else {
                        val isChinese = !usesEnglishKeyboard(state.isAsciiMode, state.currentSchemaId)
                        val char = key
                        val isLetter = isLetterKey
                        val isEnglishCandidateLetter = !state.isAsciiMode && !isChinese && isLetter
                        val keyCode = if (isEnglishCandidateLetter && isShifted) {
                            key[0].uppercaseChar().code
                        } else {
                            key[0].lowercaseChar().code
                        }
                        val mask = if (isShifted && !isEnglishCandidateLetter) KeyEvent.META_SHIFT_ON else 0
                        val isShiftedChinese = isShifted && isChinese && isLetter

                        // ── 五笔 z 键拼音反查（app 层兜底）──────────────────────────────
                        // 策略：先让引擎处理 z，若引擎自己产出候选（方案内置反查），直接用引擎结果；
                        // 引擎无候选时才激活 app 层 bypassLookup 兜底，实现对所有五笔方案通用。
                        val currentSchemaForZ = state.currentSchemaId
                        val zReverseLookupEnabled = isChinese && !isShifted &&
                            WubiSchemas.isWubi(currentSchemaForZ) &&
                            SettingsPreferences.isWubiZReverseLookupEnabled(service)
                        if (zReverseLookupEnabled) {
                            val rlInput = wubiReverseLookupInput
                            if (rlInput.isNotEmpty() && isLetter) {
                                // 已在 app 层反查模式：追加字母，继续走 bypassLookup
                                updateWubiReverseLookup(rlInput + key.lowercase())
                                return@launch
                            }
                            // z 键首次按下：先交给引擎处理
                            if (key == "z" && rlInput.isEmpty() && !candState.isComposing &&
                                candState.inputText.isEmpty()
                            ) {
                                val engineResult = service.rimeEngine.processKeyAndGetResult(keyCode, mask)
                                val engineHasCandidates = engineResult.candidates.isNotEmpty()
                                if (engineHasCandidates) {
                                    // 引擎自己有反查候选（如 wubi86_pinyin），直接用引擎结果
                                    sendTransformedResult(engineResult)
                                } else {
                                    // 引擎无候选，启动 app 层兜底反查
                                    updateWubiReverseLookup("z")
                                }
                                return@launch
                            }
                        }
                        // ── end 反查 ──────────────────────────────────────────────────────

                        // 非 ASCII 可打印字符（全角符号/中文标点）：直接上屏，不进入 Rime 引擎。
                        // Rime processKey 只接受标准键码，全角键码（如 U+FF0F）无法识别会被静默
                        // 丢弃，导致中文模式下符号面板点击全角字符无输出（与 rime 生态既有行为一致）。
                        if (char.isNotEmpty() && char.any { it.code > 0x7E }) {
                            committedText = char
                            needsUIUpdate = true
                        } else if (isShifted && !isLetter) {
                            if (char.length == 1) {
                                val charCode = char[0].code
                                val processed = service.rimeEngine.processKey(charCode, 0)
                                if (processed) {
                                    val result = service.rimeEngine.getProcessResult(processed)
                                    // commitText 不走 CONFLATED channel：channel 会覆盖丢弃未消费事件，
                                    // 快速打字时中间的 commitText 会被吞（吃键）。
                                    if (result.committedText.isNotEmpty()) {
                                        withContext(Dispatchers.Main) { service.commitText(result.committedText) }
                                    }
                                    sendTransformedResult(result) { if (service.calculatorEngine.isActive()) updateCalculatorCandidates() }
                                } else {
                                    committedText = char
                                    needsUIUpdate = true
                                }
                            } else {
                                committedText = char
                                needsUIUpdate = true
                            }
                        } else {
                            // 注：T9 数字键不经过此处（T9KeyboardLayout 直接调
                            // controller.onDigitPressed → applyComposition）。
                            // 编码编辑态：宿主把字母插入光标处并 setInput 整串重建——
                            // librime caret 恒在编码末尾，候选始终针对整个编码转换。
                            val editingCaret = service.editingCaretPos
                            val editingInput = if (editingCaret >= 0) service.rimeEngine.getInput() else ""
                            if (!state.isAsciiMode && candState.isComposing && (!isShifted || isEnglishCandidateLetter) &&
                                editingCaret in 0..editingInput.length && editingInput.isNotEmpty()
                            ) {
                                val rankPreceding = service.pinyinRankPreceding(session)
                                if (session != service.editorUndoSession) return@launch
                                val ch = keyCode.toChar()
                                val newInput = editingInput.substring(0, editingCaret) + ch +
                                    editingInput.substring(editingCaret)
                                service.editingCaretPos = editingCaret + 1
                                service.editingCaretInput = newInput
                                service.rimeEngine.setInput(newInput, rankPreceding)
                                sendTransformedResult(service.rimeEngine.getProcessResult(true)) {
                                    if (service.calculatorEngine.isActive()) updateCalculatorCandidates()
                                }
                                return@launch
                            } else {
                                var spacePrefix = ""
                                if (state.isAsciiMode && isLetter && service.hasPendingEnglishPunctuationSpace()) {
                                    withContext(Dispatchers.Main) {
                                        if (session != service.editorUndoSession) return@withContext
                                        spacePrefix = service.consumeEnglishPunctuationSpace()
                                    }
                                }
                                if (session != service.editorUndoSession) return@launch
                                val rankPreceding = service.pinyinRankPreceding(session, startIfEmpty = true)
                                if (session != service.editorUndoSession) return@launch
                                // 原生数字直选只在引擎确实提交对应候选时计数。
                                val nativePickIndex = if (mask == 0 && !state.isAsciiMode &&
                                    !isT9Schema(state.currentSchemaId) && candState.isComposing &&
                                    key.length == 1 && key[0] in '1'..'9'
                                ) key[0] - '1' else -1
                                val nativePick = candState.candidates.getOrNull(nativePickIndex)
                                val nativeCodes = nativePick?.let { candidateCorrectionCodes(nativePickIndex) }
                                val result = service.rimeEngine.processKeyAndGetResult(
                                    keyCode, mask, sentenceStartAutoCap = sentenceAutoCap,
                                    preceding = rankPreceding,
                                )
                            if (result.processed) {
                                if (isShiftedChinese && result.committedText != char) {
                                    service.rimeEngine.clearComposition()
                                    committedText = char
                                    needsUIUpdate = true
                                } else {
                                    val committed = result.committedText
                                    if (session == service.editorUndoSession && committed.isNotEmpty() && nativePick == committed) {
                                        recordCandidatePick(nativePickIndex, RimeCandidate(nativePick,
                                            candState.candidateComments.getOrNull(nativePickIndex).orEmpty()), nativeCodes)
                                    }
                                    if (state.isAsciiMode && committed.isNotEmpty() && result.inputText.isEmpty() && result.candidates.isEmpty()) {
                                        val current = candState.pendingEnglishText
                                        val directText = if (isShifted && committed.length == 1 && committed[0] in 'a'..'z') {
                                            ('A' + (committed[0] - 'a')).toString()
                                        } else committed
                                        val newPending = current + directText
                                        service.candidateState.value = service.candidateState.value.copy(pendingEnglishText = newPending)
                                        // 直接上屏模式：只提交 Rime 返回的增量字符（如智能引号转换结果），
                                        // 整段 pending 对应的文本已逐字上屏，不可重复提交。
                                        withContext(Dispatchers.Main) {
                                            if (session == service.editorUndoSession) service.commitText(spacePrefix + directText)
                                        }
                                        sendTransformedResult(result) { if (service.calculatorEngine.isActive()) updateCalculatorCandidates() }
                                    } else {
                                        if (committed.isNotEmpty()) {
                                            withContext(Dispatchers.Main) {
                                                if (session == service.editorUndoSession) service.commitText(committed)
                                            }
                                        }
                                        sendTransformedResult(result) { if (service.calculatorEngine.isActive()) updateCalculatorCandidates() }
                                    }
                                }
                            } else {
                                val isAscii = state.isAsciiMode
                                if (!candState.isComposing || isShiftedChinese) {
                                                    if (isAscii) {
                                                        val charToCommit = if (isShifted) {
                                                            char.map { ch -> if (ch in 'a'..'z') ('A' + (ch - 'a')) else ch }.joinToString("")
                                                        } else char.lowercase()
                                                        val currentPending = candState.pendingEnglishText
                                                        val newPending = currentPending + charToCommit
                                                        // 英文直接上屏模式：字符不经 composing region，即输即落盘；
                                                        // pendingEnglishText 仅作编码记录（供联想与选中候选后回删替换校验）。
                                                        withContext(Dispatchers.Main) {
                                                            if (session == service.editorUndoSession) service.commitText(spacePrefix + charToCommit)
                                                        }
                                                        service.candidateState.value = service.candidateState.value.copy(
                                                            pendingEnglishText = newPending,
                                                            associationCandidates = emptyList(),
                                                            englishReplaceSupported = service.supportsEnglishCandidateReplace()
                                                        )
                                                        needsUIUpdate = true
                                    } else {
                                        committedText = char
                                        needsUIUpdate = true
                                    }
                                } else {
                                    val first = service.rimeEngine.getCandidatesWithComments().firstOrNull()
                                    val codes = first?.let { candidateCorrectionCodes(0) }
                                    val candidateText = if (service.rimeEngine.selectCandidate(0)) {
                                        service.rimeEngine.commit()
                                    } else {
                                        ""
                                    }
                                    if (candidateText.isNotEmpty() && first != null && session == service.editorUndoSession) {
                                        recordCandidatePick(0, first, codes)
                                    }
                                    committedText = candidateText + char
                                    needsUIUpdate = true
                                }
                            }
                            }
                        }
                    }
                }
            }
            
            if (needsUIUpdate) {
                val result = pendingResult
                val textToCommit = committedText
                if (result != null) {
                    if (textToCommit != null) {
                        withContext(Dispatchers.Main) { service.commitText(textToCommit) }
                    }
                    sendTransformedResult(result) {
                        if (service.calculatorEngine.isActive()) {
                            updateCalculatorCandidates()
                        }
                    }
                } else {
                    val capturedInputText = service.rimeEngine.getInput()
                    val capturedCandidates = service.rimeEngine.getCandidatesWithComments()
                    val capturedIsAscii = service.rimeEngine.isAsciiMode()
                    val capturedHasNext = service.rimeEngine.hasNextPage()
                    val capturedHasPrev = service.rimeEngine.hasPrevPage()
                    // 候选词变换（hotPath 插件能力）：内联刷新路径（无 RimeProcessResult），
                    // key-processing 线程同步调用；ascii 场景不变换（调用点语义与 transformFor 一致）
                    var transformed = if (capturedInputText.isNotEmpty() && !capturedIsAscii) {
                        service.candidateTransform.transform(
                            capturedInputText, "", capturedCandidates.toList(), capturedIsAscii
                        )
                    } else {
                        null
                    }
                    if (transformed == null && capturedInputText.isNotEmpty() && !capturedIsAscii) {
                        transformed = service.candidateRerank.rerank(capturedCandidates.toList(), capturedInputText)
                    }
                    val displayCandidates: List<com.kingzcheung.xime.rime.RimeCandidate> =
                        transformed?.candidates ?: capturedCandidates.toList()
                    if (textToCommit != null) {
                        withContext(Dispatchers.Main) { service.commitText(textToCommit) }
                    }
                    service.uiEventChannel.trySend {
                        val pendingEnglish = service.candidateState.value.pendingEnglishText
                        val (filteredTexts, filteredComments) = if (capturedIsAscii) {
                            val filtered = capturedCandidates.filterNot { candidate ->
                                candidate.text.any { it.code in 0x4E00..0x9FFF }
                            }
                            filtered.map { it.text } to filtered.map { it.comment }
                        } else {
                            displayCandidates.map { it.text } to displayCandidates.map { it.comment }
                        }
                        // 秘密输入框（密码/终端）禁英文联想：联想会泄漏输入前缀，
                        // 回删替换也会破坏受限宿主的输入。NO_SUGGESTIONS 只是宿主
                        // 不要内联补全，候选栏联想仍提供（与退格/applyComposition 路径同口径）。
                        val secret = service.isSecretEditor()
                        service.candidateState.value = service.candidateState.value.copy(
                            inputText = capturedInputText,
                            candidates = filteredTexts,
                            candidateComments = filteredComments,
                            isComposing = capturedInputText.isNotEmpty(),
                            associationCandidates = if (secret || ((capturedIsAscii || !service.isChineseMode) && pendingEnglish.isEmpty())) emptyList() else service.candidateState.value.associationCandidates,
                            isShowingRecentClipboard = false,
                            hasNextPage = capturedHasNext,
                            hasPrevPage = capturedHasPrev,
                            candidateActions = transformed?.actions ?: emptyList()
                        )
                        if (capturedIsAscii != service.uiState.value.isAsciiMode) {
                            FileLogger.i(XimeInputMethodService.TAG, "keyRouter UI refresh: ascii ${service.uiState.value.isAsciiMode}->$capturedIsAscii")
                        }
                        service.uiState.value = service.uiState.value.copy(isAsciiMode = capturedIsAscii)
                        service.refreshEnglishSuggestions(pendingEnglish)
                        if (service.calculatorEngine.isActive()) {
                            updateCalculatorCandidates()
                        }
                    }
                }
            }
        }
        enqueueKeyJob(job)
    }

    private suspend fun handleEmojiSearchKey(key: String, isShifted: Boolean, generation: Int) {
        val input = com.kingzcheung.xime.ui.emoji.EmojiSearchInput
        if (!input.isCurrentSearch(generation) || !service.uiState.value.showEmojiPanel) return
        val hasComposition = service.rimeEngine.getInput().isNotEmpty() || service.candidateState.value.isComposing
        when (key) {
            "delete" -> if (hasComposition) {
                service.rimeEngine.processKey(0xff08, 0)
                val result = service.rimeEngine.getProcessResult(true)
                input.composingText = result.preeditText.ifEmpty { result.inputText }
                applyEmojiSearchResult(result, generation)
            } else if (input.query.isNotEmpty()) input.query = input.query.dropLast(1)
            "space", "enter", "newline" -> {
                if (hasComposition && service.candidateState.value.candidates.isNotEmpty()) {
                    selectCandidateAsync(0)
                } else if (hasComposition) {
                    input.query += service.rimeEngine.getInput()
                    service.rimeEngine.clearComposition()
                    input.composingText = ""
                    clearEmojiSearchCompositionUi()
                } else if (key == "space") input.query += " "
            }
            "ime_switch" -> {
                service.rimeEngine.clearComposition()
                input.composingText = ""
                clearEmojiSearchCompositionUi()
                service.schemaController.cycleLanguageKey()
            }
            "ime_switch_panel" -> {
                service.rimeEngine.clearComposition()
                input.composingText = ""
                clearEmojiSearchCompositionUi()
                dispatchAsciiSwitch(persist = false)
            }
            "clear_composition", "clear_all" -> {
                service.rimeEngine.clearComposition()
                service.t9PartialSegments.clear()
                input.composingText = ""
                if (key == "clear_all") input.query = ""
                clearEmojiSearchCompositionUi()
            }
            "word_separator" -> if (hasComposition) {
                val result = service.rimeEngine.processKeyAndGetResult(0x27, 0)
                if (result.processed) {
                    input.composingText = result.preeditText.ifEmpty { result.inputText }
                    applyEmojiSearchResult(result, generation)
                }
            }
            else -> if (key.length == 1) {
                if (!service.uiState.value.isAsciiMode) {
                    val code = key.lowercase()[0].code
                    val mask = if (isShifted) KeyEvent.META_SHIFT_ON else 0
                    val result = service.rimeEngine.processKeyAndGetResult(code, mask)
                    if (result.processed) {
                        if (result.committedText.isNotEmpty()) input.commitText(result.committedText, generation)
                        applyEmojiSearchResult(result, generation)
                    } else input.query += if (isShifted) key.uppercase() else key
                } else input.query += if (isShifted) key.uppercase() else key
            }
        }
    }

    private suspend fun applyEmojiSearchResult(result: com.kingzcheung.xime.rime.RimeProcessResult, generation: Int) {
        val transformed = service.candidateTransform.transformFor(result)
        withContext(Dispatchers.Main) {
            if (!com.kingzcheung.xime.ui.emoji.EmojiSearchInput.isCurrentSearch(generation)) return@withContext
            service.sessionController.updateUIWithResult(
                result.copy(candidates = (transformed?.candidates ?: result.candidates.toList()).toTypedArray()),
                transformed?.actions ?: emptyList()
            )
        }
    }

    internal fun discardEmojiSearchComposition() {
        postRimeJob {
            service.rimeEngine.clearComposition()
            service.t9PartialSegments.clear()
            withContext(Dispatchers.Main) {
                service.uiState.value = service.uiState.value.copy(
                    t9ResetSignal = service.uiState.value.t9ResetSignal + 1,
                    t9RightCandidateSelectedCount = 0,
                    t9SelectedCandidatePinyin = ""
                )
                clearEmojiSearchCompositionUi()
            }
        }
    }

    private fun clearEmojiSearchCompositionUi() {
        service.candidateState.value = service.candidateState.value.copy(
            inputText = "", preeditText = "", pendingEnglishText = "",
            candidates = emptyList(), candidateComments = emptyList(), expandedCandidates = emptyList(),
            associationCandidates = emptyList(), isComposing = false, candidateActions = emptyList(),
            hasNextPage = false, hasPrevPage = false
        )
        service.keyboardViewModel.setCandidatePageExpanded(false)
    }

    /**
     * 提交当前组合态编码（enter / newline / 语言方案切换共用）。
     *
     * T9 模式提交完整预编辑（含 partial commit 累积），非 T9 模式用 RIME input；
     * 提交后清除组合态并结束输入框 composing。
     */
    private suspend fun commitComposingInput(candState: CandidateState, schemaId: String) {
        val isT9 = isT9Schema(schemaId)
        val input = if (isT9) {
            // preedit 是展示形态：可能带声调、方案 prompt，或已被 t9_filter 改写成拼音。
            // 回车上屏的是「半提交片段 + 当前编码」的纯编码：片段直接拼（不去重），
            // 当前编码由 T9CommitText 统一去调、去空格与分词符。
            // 引擎回退成原始数字串时（合成切不出词）不提交编码，避免把数字打上屏；
            // 此时半提交片段仍然照常提交。
            val currentCode = candState.preeditText.takeUnless { it.any { c -> c.isDigit() } }.orEmpty()
            T9CommitText.commitText(service.t9PartialSegments.map { it.text }, currentCode)
        } else {
            // 回车/换行只提交原始编码（英文）；半中半英混合序列仅由空格提交。
            val rawInput = service.rimeEngine.getInput()
            preferredRawCommitText(rawInput, candState.inputText)
        }
        if (input.isNotEmpty()) {
            withContext(Dispatchers.Main) { service.commitText(input) }
        }
        if (isT9) {
            // 同步清空，避免异步 postRimeJob 延迟导致后续 backspace 拿到旧状态。
            service.t9PartialSegments.clear()
            service.rimeEngine.setInput("")
            service.rimeEngine.clearComposition()
        } else {
            service.rimeEngine.clearComposition()
        }
        withContext(Dispatchers.Main) { service.endComposingInputBox() }
    }

    /**
     * 切换语言/方案前提交当前未上屏内容。
     *
     * 英文直输态字符已逐字落盘，只清理 pending 状态；Rime 组合态按回车口径提交原始编码，
     * 保证切换后编码直接上屏而不是被引擎或候选态清理掉。
     */
    internal suspend fun commitPendingCompositionBeforeSwitch(schemaId: String) {
        val candState = service.candidateState.value
        val pendingEnglish = candState.pendingEnglishText
        val hasRimeComposition = pendingEnglish.isEmpty() &&
            (candState.isComposing || candState.inputText.isNotEmpty() ||
                service.rimeEngine.getInput().isNotEmpty())
        when {
            pendingEnglish.isNotEmpty() -> Unit
            hasRimeComposition -> commitComposingInput(candState, schemaId)
            else -> return
        }
        withContext(Dispatchers.Main) {
            service.clearEnglishPunctuationSpace()
            service.candidateState.value = service.candidateState.value.copy(
                inputText = "",
                preeditText = "",
                candidates = emptyList(),
                candidateComments = emptyList(),
                isComposing = false,
                hasNextPage = false,
                hasPrevPage = false,
                associationCandidates = emptyList(),
                associationComments = emptyList(),
                englishNextWords = emptyList(),
                pendingEnglishText = "",
                candidateActions = emptyList(),
                expandedCandidates = emptyList(),
                expandedActions = emptyList(),
                forceCandidateComments = false,
                isShowingRecentClipboard = false,
            )
            if (isT9Schema(schemaId)) {
                service.uiState.value = service.uiState.value.copy(
                    t9ResetSignal = service.uiState.value.t9ResetSignal + 1,
                    t9RightCandidateSelectedCount = 0,
                    t9SelectedCandidatePinyin = "",
                )
            }
        }
    }

    /** 回车类按键收尾：清空候选态（enter / newline 共用），T9 方案额外复位分段选择状态。 */
    private suspend fun resetEnterLikeCandidates(schemaId: String) {
        withContext(Dispatchers.Main) {
            service.predictionManager.invalidatePendingPredictions()
            service.dismissEnglishSuggestions()
            service.candidateState.value = service.candidateState.value.copy(
                inputText = "",
                preeditText = "",
                pendingEnglishText = "",
                candidates = emptyList(),
                candidateComments = emptyList(),
                associationCandidates = emptyList(),
                isComposing = false
            )
            if (isT9Schema(schemaId)) {
                service.uiState.value = service.uiState.value.copy(
                    t9ResetSignal = service.uiState.value.t9ResetSignal + 1,
                    t9RightCandidateSelectedCount = 0,
                    t9SelectedCandidatePinyin = ""
                )
            }
        }
    }

    /**
     * ascii 切换统一分发（key-processing 协程内执行）。
     *
     * 乐观更新：立即按目标模式切换 UI（主键盘布局/面板字符），不等引擎异步切换，
     * 消除"进入面板/切键盘后才闪变"的可见延迟（引擎切换完成后权威同步，一致则无感）。
     * [persist] 仅决定日志溯源原因（USER_TOGGLE / PANEL_SYNC）；ascii 为会话级
     * 状态，两种来源均不写 user.yaml，收起键盘后回到默认中文。
     */
    private suspend fun dispatchAsciiSwitch(persist: Boolean) {
        val original = service.uiState.value.isAsciiMode
        val optimisticTarget = !original
        val schemaId = service.rimeEngine.getCurrentSchema()
        withContext(Dispatchers.Main) {
            service.uiState.value = service.uiState.value.copy(isAsciiMode = optimisticTarget)
            service.keyboardViewModel.dispatch(
                com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(optimisticTarget, schemaId)
            )
        }
        // 在 key-processing 线程上执行切换：toggleAsciiMode 阻塞等待 rimeLock
        // （部署/维护持锁时排队，完成后自动切换），不在主线程阻塞避免 ANR。
        val t0 = System.nanoTime()
        FileLogger.i(XimeInputMethodService.TAG, "dispatchAsciiSwitch(persist=$persist): ui ascii=${service.uiState.value.isAsciiMode}, thread=${Thread.currentThread().name}")
        val reason = if (persist) AsciiModeController.Reason.USER_TOGGLE else AsciiModeController.Reason.PANEL_SYNC
        if (!service.asciiModeController.switchAscii(reason)) {
            // 引擎不可用：回滚乐观状态到切换前的原值
            withContext(Dispatchers.Main) {
                service.uiState.value = service.uiState.value.copy(isAsciiMode = original)
                service.keyboardViewModel.dispatch(
                    com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(original, schemaId)
                )
                service.refreshSentenceAutoShift(force = true)
            }
        }
        FileLogger.i(XimeInputMethodService.TAG, "dispatchAsciiSwitch handled, total ${(System.nanoTime() - t0) / 1_000_000}ms (queue+rimeLock+main)")
    }

    /**
     * 退格键合并入口（主线程调用）。
     *
     * 同一批次只保持一个排队任务，重复请求由 [deleteBatch] 合并。
     * 抬手或其他按键固定批次边界，补发请求在边界前排空。
     */
    internal fun handleDeleteKey() {
        service.clearEnglishPunctuationSpace()
        val longPress = service.consumeDeleteLongPress()
        val session = service.editorUndoSession
        deleteBatch.request { ticket -> launchDeleteJob(ticket, session, longPress) }
    }

    private val deleteBatch = DeleteKeyBatch()

    private fun launchDeleteJob(ticket: Long, session: Long, longPress: Boolean = false) {
        val job = service.serviceScope.launch(service.keyProcessingDispatcher, start = CoroutineStart.LAZY) {
            try {
                if (session == service.editorUndoSession) processDeleteKey(session, longPress)
            } catch (t: Throwable) {
                FileLogger.e(XimeInputMethodService.TAG, "processDeleteKey failed", t)
            } finally {
                deleteBatch.complete(ticket) { nextTicket -> launchDeleteJob(nextTicket, session) }
            }
        }
        enqueueKeyJob(job)
    }

    internal fun cancelDeleteBatch() {
        deleteBatch.cancel()
    }

    internal fun finishDeleteBatch(invalidateUndo: Boolean = false) {
        val session = service.editorUndoSession
        deleteBatch.boundary { pending ->
            postRimeJob {
                if (session != service.editorUndoSession) return@postRimeJob
                repeat(pending) { processDeleteKey(session) }
                withContext(Dispatchers.Main) {
                    if (session != service.editorUndoSession) return@withContext
                    service.finishDeleteSession()
                    if (invalidateUndo) service.invalidateEditorUndo()
                }
            }
        }
    }

    /** 单次退格处理（service.keyProcessingDispatcher 上执行）。 */
    internal suspend fun processDeleteKey(session: Long, longPress: Boolean = false) {
        if (session != service.editorUndoSession) return
        withContext(Dispatchers.Main) {
            if (session != service.editorUndoSession) return@withContext
            service.dismissEnglishSuggestions()
            service.beginDeleteSession(longPress)
        }
        if (session != service.editorUndoSession) return
        // 快捷发送表单显示：退格按焦点路由到表单内 EditText（与单击退格同一路径），不进入 Rime
        if (service.uiState.value.showQuickSendForm) {
            withContext(Dispatchers.Main) {
                if (session != service.editorUndoSession) return@withContext
                service.deleteInQuickSendForm()
            }
            return
        }
        val candState = service.candidateState.value
        // 会话日志：退格前输入串（用于识别"回删重打"纠错对）
        KeyTapLogger.recordDelete(candState.inputText.length, candState.pendingEnglishText.length)
        // 退格改变输入上下文：使在途的联想预测结果失效，防止过期结果迟到回填
        // associationCandidates，导致长按退格删除时候选栏在"联想词↔空"之间闪动。
        service.predictionManager.invalidatePendingPredictions()
        // 计算器模式：追踪退格
        service.calculatorEngine.handleDelete()
        if (!isWubiReverseLookupActive()) updateCalculatorCandidates()

        // 数字/符号键盘：直接发送系统退格，不经过 Rime
        // 防止 T9 残留状态被 Rime 退格修改导致 UI 不一致
        val layoutState = service.keyboardViewModel.keyboardState.value
        if (layoutState is KeyboardLayoutState.Number || layoutState is KeyboardLayoutState.Symbol) {
            withContext(Dispatchers.Main) {
                if (session != service.editorUndoSession) return@withContext
                service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
        } else when {
            // 0. 五笔 z 键反查模式退格
            wubiReverseLookupInput.isNotEmpty() -> {
                updateWubiReverseLookup(wubiReverseLookupInput.dropLast(1))
            }
            // 1. 英文待处理文本：逐个删除字符，重新加载联想
            candState.pendingEnglishText.isNotEmpty() -> {
                val newPending = candState.pendingEnglishText.dropLast(1)
                if (newPending.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        if (session != service.editorUndoSession) return@withContext
                        service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                        service.candidateState.value = service.candidateState.value.copy(
                            pendingEnglishText = newPending,
                            candidates = emptyList(),
                            candidateComments = emptyList(),
                            associationCandidates = emptyList(),
                            candidateActions = emptyList()
                        )
                    }
                    withContext(Dispatchers.Main) {
                        if (session == service.editorUndoSession) service.refreshEnglishSuggestions(newPending)
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        if (session != service.editorUndoSession) return@withContext
                        service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                        service.candidateState.value = service.candidateState.value.copy(
                            pendingEnglishText = "",
                            candidates = emptyList(),
                            candidateComments = emptyList(),
                            associationCandidates = emptyList(),
                            isShowingRecentClipboard = false,
                            candidateActions = emptyList()
                        )
                    }
                    if (session != service.editorUndoSession) return
                    // 选词结束（无候选/联想）时收起展开页。
                    service.maybeCollapseCandidatePage()
                }
            }

            // 2. Rime 编码中：让 Rime 处理退格，更新候选
            candState.isComposing || candState.inputText.isNotEmpty() -> {
                val rankPreceding = service.pinyinRankPreceding(session)
                if (session != service.editorUndoSession) return
                val editingCaret = service.editingCaretPos
                val editingInput = if (editingCaret > 0) service.rimeEngine.getInput() else ""
                if (editingCaret > 0 && editingInput.length >= editingCaret) {
                    // 编码编辑态：宿主删除光标前字符并 setInput 整串重建——librime caret
                    // 恒在编码末尾，候选始终针对整个编码转换（光标只是编辑位置）
                    val newInput = editingInput.removeRange(editingCaret - 1, editingCaret)
                    service.editingCaretPos = if (newInput.isEmpty()) -1 else editingCaret - 1
                    service.editingCaretInput = newInput
                    service.rimeEngine.setInput(newInput, rankPreceding)
                    val result = service.rimeEngine.getProcessResult(true)
                    if (result.inputText.isEmpty()) {
                        service.rimeEngine.clearComposition()
                        service.editingCaretPos = -1
                    }
                    if (session != service.editorUndoSession) return
                    sendTransformedResult(result, editorSession = session) { if (service.calculatorEngine.isActive()) updateCalculatorCandidates() }
                } else {
                    val result = if (rankPreceding == null) {
                        service.rimeEngine.processKey(0xff08, 0)
                        service.rimeEngine.getProcessResult(true)
                    } else {
                        service.rimeEngine.processKeyAndGetResult(0xff08, 0, preceding = rankPreceding)
                    }
                    if (result.inputText.isEmpty()) {
                        service.rimeEngine.clearComposition()
                        // T9 部分提交：剩余编码删完后，已上屏/ composing 的部分候选词无法用
                        // RIME 退格删除，会一直卡在候选栏。这里撤销最近一次部分提交：
                        // 清空 composing 区域（或删除上屏文本）并从累积列表移除。
                        if (service.t9PartialSegments.isNotEmpty()) {
                            val len = service.t9PartialSegments.last().text.length
                            withContext(Dispatchers.Main) {
                                if (session != service.editorUndoSession) return@withContext
                                if (SettingsPreferences.getInputTextLocation(service)
                                    == SettingsPreferences.INPUT_TEXT_INPUT_BOX) {
                                    service.endComposingInputBox()
                                } else {
                                    service.deleteBeforeCursor(len)
                                }
                            }
                            if (session != service.editorUndoSession) return
                            // partial 段未学习，撤销只清除对应捕获。
                            val undone = service.t9PartialSegments.removeLastOrNull()
                            if (undone != null) {
                                service.rimeEngine.t9Forget(undone.text, undone.pinyin)
                            }
                        }
                    }
                    if (session != service.editorUndoSession) return
                    sendTransformedResult(result, editorSession = session) { if (service.calculatorEngine.isActive()) updateCalculatorCandidates() }
                }
            }

            // 3. 联想词或剪贴板：仅清空候选栏，不回删已上屏字符
            candState.associationCandidates.isNotEmpty() || candState.isShowingRecentClipboard -> {
                if (session != service.editorUndoSession) return
                service.candidateState.value = service.candidateState.value.copy(
                    candidates = emptyList(),
                    candidateComments = emptyList(),
                    associationCandidates = emptyList(),
                    isShowingRecentClipboard = false
                )
                // 选词结束（无候选/联想）时收起展开页。
                service.maybeCollapseCandidatePage()
            }

            // 4. 无候选也无编码：直接回删已上屏文本
            else -> {
                service.predictionManager.deleteLastChar()

                withContext(Dispatchers.Main) {
                    if (session != service.editorUndoSession) return@withContext
                    service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                }

                service.candidateState.value = service.candidateState.value.copy(
                    candidates = emptyList(),
                    candidateComments = emptyList(),
                    associationCandidates = emptyList(),
                    isShowingRecentClipboard = false
                )
                // 选词结束（无候选/联想）时收起展开页。
                service.maybeCollapseCandidatePage()
            }
        }
    }

    /**
     * Posts a rime operation to the key-processing queue for sequential execution.
     * Ensures no interleaving with key processing.
     */
    internal fun postRimeJob(block: suspend CoroutineScope.() -> Unit) {
        val search = com.kingzcheung.xime.ui.emoji.EmojiSearchInput
        val searchGeneration = search.generation.takeIf { search.searchMode }
        val job = service.serviceScope.launch(service.keyProcessingDispatcher, start = CoroutineStart.LAZY) {
            if (searchGeneration != null && !search.isCurrentSearch(searchGeneration)) return@launch
            searchCommitGeneration = searchGeneration
            try {
                block()
            } finally {
                searchCommitGeneration = null
            }
        }
        enqueueKeyJob(job)
    }

    suspend fun selectCandidateAsync(index: Int, expandedCandidate: RimeCandidate? = null) {
        if (service.glidePreviewActive) return // 抬手后的正式候选才能确认上屏。
        val session = service.editorUndoSession
        val selectionState = service.candidateState.value
        val picked = expandedCandidate ?: selectionState.candidates.getOrNull(index)?.let {
            RimeCandidate(it, selectionState.candidateComments.getOrNull(index).orEmpty())
        } ?: return
        // 展开页点选（expandedCandidate 非空）：取词/注释以展开页显示的同一份
        // 全量列表为准（所见即所得）。index 是全量索引，不得用于索引引擎当前页的
        // candidates/candidateComments——部分选拼音（SELECTION 态）或候选超页时
        // 两列表错位，全局索引套在当前页上会取错词（如点长词只上屏另一短词）。
        // 插件候选 actions 按页内索引记录，展开页索引同样不适用，直接跳过检测。
        val pendingAction = if (expandedCandidate == null) {
            selectionState.candidateActions.getOrNull(index)
        } else {
            null
        }
        if (pendingAction != null && pendingAction.isPluginCandidate) {
            // 防御：中英/方案切换后引擎组合已清空但 candidateState 残留旧候选+actions，
            // 此时点选必须回落原生路径（引擎侧 selectCandidate 失败自动防呆，与旧行为一致），
            // 否则残留插件候选会绕过引擎校验直接上屏。
            val engineHasComposition = service.rimeEngine.getInput().isNotEmpty() ||
                service.rimeEngine.getCandidates().isNotEmpty()
            if (engineHasComposition) {
                commitPluginCandidate(pendingAction.commitText, index, picked)
                return
            }
        }

        val selectedCandidate = picked.text

        val isT9 = isT9Schema(service.uiState.value.currentSchemaId)
        val candidatePinyin = if (isT9) {
            expandedCandidate?.comment?.takeIf { it.isNotEmpty() }
                ?: if (index < service.candidateState.value.candidateComments.size) {
                    service.candidateState.value.candidateComments[index]
                } else {
                    null
                }
        } else {
            null
        }

        // 在 RIME 真正 select/commit 之前，先同步通知 T9 控制器消费数字。
        // 控制器返回 true 表示输入序列已被该候选词完整消费，服务层应视为 full commit。
        // 传入候选文本用于 C++ (comment, text) 双条件精确定位（注释歧义防错码）。
        val candidateTextLength = selectedCandidate.length
        val t9Before = if (isT9 && candidatePinyin != null) service.rimeEngine.t9GetRemainingDigits() else ""
        val fullyConsumed = if (isT9) {
            service.keyboardCallbacks?.onT9RightCandidateWillBeSelected?.invoke(candidatePinyin, selectedCandidate, candidateTextLength) ?: false
        } else {
            false
        }

        // T9：跳过 service.rimeEngine.selectCandidate，消费已由 T9 处理器（t9_processor）
        // 独立完成。selectCandidate 会遗留 [confirmed, phony] 残留 composition 状态，
        // 导致后续 forceSendToRime 的 setInput 无法正常重建候选项（对齐 main 分支）。
        // 非 T9 才调用 selectCandidate，并用 resolveRimeCandidateIndex 修正候选 index，
        // 避免 UI 候选被过滤/重排后上屏错词。
        var correctionCodes: Pair<String, String>? = null
        val selectRimeOk = if (isT9) {
            true
        } else {
            val rimeIndex = if (pendingAction != null && pendingAction.engineIndex >= 0) {
                // 变换映射记录的引擎候选索引（比按显示文本回查更准）
                pendingAction.engineIndex
            } else {
                resolveRimeCandidateIndex(index, selectedCandidate, service.rimeEngine.getCandidates().toList())
            }
            correctionCodes = candidateCorrectionCodes(rimeIndex)
            service.rimeEngine.selectCandidate(rimeIndex)
        }
        if (!selectRimeOk) {
            // 引擎拒绝该索引（通常是界面候选与引擎当前页不一致）：刷新候选让两者重新对齐，
            // 而不是静默无反应（用户会表现为"点候选没反应"）
            FileLogger.w(
                XimeInputMethodService.TAG,
                "selectCandidateAsync: engine rejected index=$index text=$selectedCandidate, refresh UI",
            )
            service.updateUI()
            return
        }
        // 即使编辑器已切换，也要取走引擎缓冲的提交，避免混入下一次输入。
        val committedText = if (isT9) "" else service.rimeEngine.commit()
        if (session != service.editorUndoSession) return
        // 九键回调的 false 同时表示部分选词或未消费；只有实际消费了数字才算部分选词。
        if (!isT9 || fullyConsumed ||
            (t9Before.isNotEmpty() && service.rimeEngine.t9GetRemainingDigits() != t9Before)
        ) {
            recordCandidatePick(index, picked, correctionCodes)
        }

        // T9：用用户点选的 selectedCandidate 作为权威上屏文本。
        // T9 模式下 fullyConsumed 是判断 full/partial commit 的唯一权威：
        // 当控制器明确 partial commit 时，即使 RIME commit() 返回非空文本
        // （RIME 内部做了 partial commit），也不应走 full commit 路径。
        val isFullCommit = if (isT9) {
            fullyConsumed
        } else {
            committedText.isNotEmpty()
        }
        if (isFullCommit) {
            if (SettingsPreferences.isSmartPredictionEnabled(service) && AssociationManager.isInitialized()) {
                if (service.predictionManager.lastCommittedText.isNotEmpty()) {
                    val lastChar = service.predictionManager.lastCommittedText.last().toString()
                    service.predictionManager.recordInputPair(lastChar, selectedCandidate)
                }
            }
            // T9 full commit：以用户点选的候选词文本为权威上屏文本；
            // 非 T9 仍用 RIME committedText（可能含简繁转换等处理）。
            val textToMerge = if (isT9) {
                selectedCandidate
            } else if (committedText.isNotEmpty()) {
                committedText
            } else {
                selectedCandidate
            }
            // T9 full commit：partial commit 累积文本（未单独上屏，只存在于
            // service.t9PartialSegments 的 composing 区）与本次上屏文本是独立词，必须拼接，
            // 不能去重（mergePartialCommitText 仅用于显示，会吞掉重复的词）。
            // 但若点击的是 partial 词本身（RIME 无菜单、候选栏显示的就是 partial 词，
            // 无拼音注释 candidatePinyin==null），则只提交累积的 partial 文本，避免重复。
            val partialTexts = service.t9PartialSegments.map { it.text }
            val fullCommitText = if (isT9 && partialTexts.isNotEmpty()) {
                if (candidatePinyin == null) {
                    partialTexts.joinToString("")
                } else {
                    partialTexts.joinToString("") + textToMerge
                }
            } else {
                textToMerge
            }
            // 调频拼音与上屏文本同源：partial 累积拼音 + 当前候选拼音（如 "ji hu a"）。
            val fullCommitPinyin = buildString {
                service.t9PartialSegments.forEachIndexed { i, seg ->
                    if (i > 0) append(' ')
                    append(seg.pinyin)
                }
                if (candidatePinyin != null) {
                    if (isNotEmpty()) append(' ')
                    append(candidatePinyin)
                }
            }
            withContext(Dispatchers.Main) {
                // 采集：滑动候选确认上屏 → 给对应轨迹记一条「确认文本」标注（可被手动标记覆盖）
                com.kingzcheung.xime.glide.GlideTraceRecorder.labelConfirmed(
                    service.glideLastTraceId(), fullCommitText, service.candidateState.value.inputText)
                service.commitText(if (isT9) fullCommitText else service.spaceEnglishRimeSelection(fullCommitText, service.uiState.value.currentSchemaId))
                service.t9PartialSegments.clear()
                // 编码已随候选整串上屏：退出编码编辑态（光标复位到末尾语义）
                service.editingCaretPos = -1
                service.editingCaretInput = ""
                service.candidateState.value = service.candidateState.value.copy(
                    inputText = "",
                    preeditText = "",
                    candidates = emptyList(),
                    candidateComments = emptyList(),
                    isComposing = false,
                    hasNextPage = false,
                    hasPrevPage = false,
                    isShowingRecentClipboard = false
                )
                service.clearGlideSession()
                service.uiState.value = service.uiState.value.copy(
                    t9ResetSignal = service.uiState.value.t9ResetSignal + if (isT9) 0 else 1,
                    t9RightCandidateSelectedCount = 0,
                    t9SelectedCandidatePinyin = ""
                )
            }
            // 用户词典调频：记忆实际上屏文本（后台线程，rimeLock 保护）；
            // T9 直写绕过 Memory 门控，隐私输入或密码框不得写入用户库。
            if (isT9 && fullCommitText.isNotEmpty() && fullCommitPinyin.isNotEmpty() &&
                canMemorizeT9Selection(
                    SettingsPreferences.isPrivacyInputEnabled(service),
                    service.isSecretEditor(),
                )
            ) {
                service.rimeEngine.t9Memorize(fullCommitText, fullCommitPinyin)
            }
            // T9 跳过了 service.rimeEngine.commit()，需显式清除 RIME composition，
            // 防止残留状态影响后续输入（在 service.keyProcessingDispatcher 上执行）。
            if (isT9) {
                service.rimeEngine.clearComposition()
                // 先消费真实码，再触发会清空原生状态的 UI 复位。
                withContext(Dispatchers.Main) {
                    service.uiState.value = service.uiState.value.copy(
                        t9ResetSignal = service.uiState.value.t9ResetSignal + 1,
                    )
                }
            }
        } else {
            withContext(Dispatchers.Main) {
                if (isT9) {
                    // partial commit：累积候选文本与拼音，供合并显示与 full commit 调频拼接。
                    service.t9PartialSegments.add(T9PartialSegment(selectedCandidate, candidatePinyin ?: ""))
                    // 保留状态字段，供 UI 层感知右侧选词事件
                    service.uiState.value = service.uiState.value.copy(
                        t9RightCandidateSelectedCount = service.uiState.value.t9RightCandidateSelectedCount + 1,
                        t9SelectedCandidatePinyin = candidatePinyin ?: ""
                    )
                    // RIME composition 未被 selectCandidate 修改（已跳过），
                    // 直接发送剩余数字到 RIME 重建 composition。
                    // 候选栏由 forceSendToRime 异步 post 刷新；此处不可同步调 updateUI，
                    // 否则与 refreshOnBackground 竞争 rimeLock，空数据覆盖候选栏。
                    service.keyboardCallbacks?.onT9ForceSendToRime?.invoke()
                } else {
                    // 非 T9 非 full commit（确认段未覆盖全部输入）：选词动作已结束
                    // 编辑会话，复位编码编辑态（displayCaretOffset 亦会失同步自愈兜底）
                    service.editingCaretPos = -1
                    service.editingCaretInput = ""
                    service.updateUI()
                }
            }
        }
    }

    /**
     * 插件候选直接上屏（所见即所得）：不经引擎 select/commit。
     * 先上屏并清空候选状态（与 enter 提交分支同序），再清引擎组合态。
     */
    private suspend fun commitPluginCandidate(
        text: String,
        index: Int,
        candidate: RimeCandidate,
    ) {
        if (text.isEmpty()) return
        withContext(Dispatchers.Main) {
            // 采集：插件候选上屏 → 同口径给对应轨迹记标注（可被手动标记覆盖）
            com.kingzcheung.xime.glide.GlideTraceRecorder.labelConfirmed(
                service.glideLastTraceId(), text, service.candidateState.value.inputText)
            recordCandidatePick(index, candidate)
            service.commitText(text + service.englishSelectionSuffix(text))
            service.clearGlideSession()
            service.candidateState.value = service.candidateState.value.copy(
                inputText = "",
                preeditText = "",
                candidates = emptyList(),
                candidateComments = emptyList(),
                associationCandidates = emptyList(),
                pendingEnglishText = "",
                isComposing = false,
                isShowingRecentClipboard = false,
                hasNextPage = false,
                hasPrevPage = false,
                candidateActions = emptyList()
            )
            // T9：清 partial 累积与左栏状态（与引擎候选 full commit 同款清理，
            // 防残留 partial 混入下一轮 preedit / 左侧面板残留）
            service.t9PartialSegments.clear()
            service.uiState.value = service.uiState.value.copy(
                t9ResetSignal = service.uiState.value.t9ResetSignal + 1,
                t9RightCandidateSelectedCount = 0,
                t9SelectedCandidatePinyin = ""
            )
        }
        service.rimeEngine.clearComposition()
    }

    /** 点选、空格/数字确认及展开页共用，成功选取后只记一次。 */
    internal fun recordCandidatePick(
        index: Int, candidate: RimeCandidate, correctionCodes: Pair<String, String>? = null,
    ) {
        if (service.pluginEvents.isCurrentEditorSensitive ||
            com.kingzcheung.xime.ui.emoji.EmojiSearchInput.searchMode
        ) return
        val correction = if (correctionCodes != null || candidate.comment == CORRECTION_CANDIDATE_COMMENT) {
            CORRECTION_CANDIDATE_COMMENT
        } else ""
        com.kingzcheung.xime.stats.TypingStats.onCandidatePicked(
            index, correction,
            typedCode = correctionCodes?.first.orEmpty(),
            intendedCode = correctionCodes?.second.orEmpty(),
        )
    }

    internal fun candidateCorrectionCodes(index: Int, global: Boolean = false): Pair<String, String>? =
        if (service.pluginEvents.isCurrentEditorSensitive ||
            com.kingzcheung.xime.ui.emoji.EmojiSearchInput.searchMode ||
            !com.kingzcheung.xime.stats.TypingStats.recording()
        ) null else service.rimeEngine.getCandidateCorrectionCodes(index, global)
    
    /**
     * 输入态判定（clear_all 与 undo_clear 共用）。
     *
     * 输入态 = 存在未上屏内容：RIME 组合（candidateState 派生字段）或英文输入
     *（pendingEnglishText 非空——英文按键不经 RIME，故 inputText/preeditText/isComposing 恒空，
     * 漏判会让 clear_all 把 composing 区文本与 pendingEnglishText 重复拼接）
     * 或 T9 partial 累积。
     * 不能用 RIME getInput()——tryLocked 锁竞争时静默返回空，会误判空闲态。
     */
    private fun hasInputState(candState: CandidateState): Boolean =
        candState.isComposing ||
            candState.inputText.isNotEmpty() ||
            candState.preeditText.isNotEmpty() ||
            candState.pendingEnglishText.isNotEmpty() ||
            service.t9PartialSegments.isNotEmpty()

    /**
     * 清空输入态（预编辑/候选/联想/partial 累积/计算器），不动已上屏文本。
     * 供 clear_composition 与 clear_all 输入态分支共用。
     *
     * 显式清 preeditText（与提交路径"残留根治"一致），不依赖 updateUI 自愈；
     * 输入框模式清 composing 区；T9 方案重置左侧候选区（其他键盘无左栏，跳过）。
     */
    private suspend fun clearInputStateForKeys() {
        wubiReverseLookupInput = ""
        service.predictionManager.invalidatePendingPredictions()
        service.dismissEnglishSuggestions()
        service.calculatorEngine.clear()
        updateCalculatorCandidates()
        service.t9PartialSegments.clear()
        service.rimeEngine.clearComposition()
        service.candidateState.value = service.candidateState.value.copy(
            candidates = emptyList(),
            candidateComments = emptyList(),
            associationCandidates = emptyList(),
            associationComments = emptyList(),
            forceCandidateComments = false,
            pendingEnglishText = "",
            inputText = "",
            preeditText = "",
            isComposing = false,
            isShowingRecentClipboard = false
        )
        if (SettingsPreferences.getInputTextLocation(service) ==
            SettingsPreferences.INPUT_TEXT_INPUT_BOX
        ) {
            withContext(Dispatchers.Main) { service.endComposingInputBox() }
        }
        if (isT9Schema(service.uiState.value.currentSchemaId)) {
            service.uiState.value = service.uiState.value.copy(
                t9ResetSignal = service.uiState.value.t9ResetSignal + 1,
                t9RightCandidateSelectedCount = 0,
                t9SelectedCandidatePinyin = ""
            )
        }
    }

    /**
     * 更新计算器候选栏显示
     * 显示两个候选：
     * - index 0: 计算结果（如 "2"），点击直接替换为结果
     * - index 1: 带公式的结果（如 "1+1=2"），点击显示公式和结果
     */
    internal fun updateCalculatorCandidates() {
        val candidate = service.calculatorEngine.getCandidate()
        val result = service.calculatorEngine.getResult()
        service.candidateState.value = if (candidate != null && result.isNotEmpty()) {
            service.candidateState.value.copy(
                candidates = listOf(result, candidate),
                candidateComments = emptyList()
            )
        } else {
            // 如果计算器之前有显示但现在已清除，也要清空候选栏
            if (service.candidateState.value.candidates.isNotEmpty() && !service.calculatorEngine.isActive()) {
                service.candidateState.value.copy(
                    candidates = emptyList(),
                    candidateComments = emptyList()
                )
            } else {
                service.candidateState.value
            }
        }
    }

    internal fun selectCandidate(index: Int) {
        service.composeViewRef?.let { service.feedbackManager.performKeyPressEffect(view = it) }

        // 五笔 z 键反查模式：直接上屏 bypassLookup 结果，不经引擎
        if (isWubiReverseLookupActive()) {
            val state = service.candidateState.value
            val text = state.candidates.getOrNull(index) ?: return
            val input = state.inputText
            val session = service.editorUndoSession
            postRimeJob {
                if (input.isEmpty() || input != wubiReverseLookupInput || session != service.editorUndoSession) {
                    return@postRimeJob
                }
                service.rimeEngine.clearComposition()
                withContext(Dispatchers.Main) {
                    if (session != service.editorUndoSession) return@withContext
                    updateWubiReverseLookup("")
                    recordCandidatePick(index, RimeCandidate(text, ""))
                    service.commitText(text)
                }
            }
            return
        }

        // 计算器模式（仅在数字/常用符号键盘下生效，防止状态残留导致其他键盘候选词点击异常）
        val layoutState = service.keyboardViewModel.keyboardState.value
        val isCalculatorKeyboard = layoutState is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.Number
                || layoutState is com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState.CommonSymbol
        if (service.calculatorEngine.isActive() && isCalculatorKeyboard) {
            val result = service.calculatorEngine.getResult()
            val expression = service.calculatorEngine.getExpression()
            val formulaResult = service.calculatorEngine.getFormulaResult()
            if (result.isNotEmpty() && expression.isNotEmpty()) {
                val textToCommit: String
                // index 0: 纯结果（如 "2"）
                // index 1: 公式结果（如 "1+1=2"）
                textToCommit = when (index) {
                    0 -> result
                    1 -> formulaResult
                    else -> ""
                }
                if (textToCommit.isNotEmpty()) {
                    service.calculatorEngine.clear()
                    service.serviceScope.launch(Dispatchers.Main) {
                        val ic = service.currentInputConnection
                        if (ic != null) {
                            // 删除表达式 + 提交结果：净光标位移 = 结果长度 - 表达式长度
                            service.noteSelfWriteCaretDelta(textToCommit.length - expression.length)
                            // 删除输入框中已键入的表达式
                            ic.deleteSurroundingText(expression.length, 0)
                            // 提交选中的文本
                            ic.commitText(textToCommit, textToCommit.length)
                        }
                        service.candidateState.value = CandidateState()
                    }
                }
            }
            return
        }
        
        if (service.candidateState.value.isShowingRecentClipboard && index >= 0 && index < service.recentClipboardItemsState.value.size) {
            // 文本与图片共用同一候选索引空间：图片走"commitContent 直插 → 失败落系统剪贴板"链路
            val item = service.recentClipboardItemsState.value[index]
            if (item.isImage) {
                service.textCommit.selectClipboardImage(item)
            } else {
                service.textCommit.selectClipboardItem(item.text, item.id, item.isExtractedLink)
            }
            service.candidateState.value = service.candidateState.value.copy(
                isShowingRecentClipboard = false,
                candidates = emptyList(),
                candidateComments = emptyList()
            )
        } else {
            val session = service.editorUndoSession
            postRimeJob {
                if (session == service.editorUndoSession) selectCandidateAsync(index)
            }
        }
    }

    /**
     * 长按候选删除自造词（键盘无关，T9/全键盘通用）。
     * 标准 C API delete_candidate_on_current_page：librime 对 userdb 词条
     * 做 tombstone 标记（UpdateEntry -1），对非用户词由 rime 侧自行判定。
     * 显示索引经 resolveRimeCandidateIndex 映射回引擎原始索引（插件候选
     * 注入会使两者错位，与 selectCandidateAsync 同口径），删除后刷新候选。
     */
    internal fun deleteCandidate(displayIndex: Int) {
        postRimeJob {
            val state = service.candidateState.value
            val text = state.candidates.getOrNull(displayIndex)
            if (text.isNullOrEmpty()) return@postRimeJob
            val action = state.candidateActions.getOrNull(displayIndex)
            // 外部候选（插件变换 / 智能纠错）：不属于实时会话候选页，按显示索引删除会因
            // resolveRimeCandidateIndex 的"找不到即回退 uiIndex"删到同序号的真实候选，
            // 故直接跳过（只读建议不可删）。
            if (action != null && action.isPluginCandidate) {
                FileLogger.i(
                    XimeInputMethodService.TAG,
                    "DeleteCandidate: skip external candidate '$text' display=$displayIndex"
                )
                return@postRimeJob
            }
            val engineIndex = if (action != null && action.engineIndex >= 0) {
                action.engineIndex
            } else {
                resolveRimeCandidateIndex(displayIndex, text, service.rimeEngine.getCandidates().toList())
            }
            val ok = service.rimeEngine.deleteCandidateOnCurrentPage(engineIndex)
            FileLogger.i(
                XimeInputMethodService.TAG,
                "DeleteCandidate: text='$text' display=$displayIndex engine=$engineIndex ok=$ok"
            )
            if (ok) {
                withContext(Dispatchers.Main) {
                    service.updateUI()
                }
            }
        }
    }
    
    internal fun pageDown() {
        postRimeJob {
            service.rimeEngine.pageDown()
            withContext(Dispatchers.Main) {
                service.updateUI()
            }
        }
    }
    
    internal fun pageUp() {
        postRimeJob {
            service.rimeEngine.pageUp()
            withContext(Dispatchers.Main) {
                service.updateUI()
            }
        }
    }

    /**
     * 候选展开页点选：按跨页全局索引选词（select_candidate，区别于候选栏的
     * 当前页内索引 select_candidate_on_current_page）。
     *
     * 关键：rime 的 select 只是把候选放进内部 commit 缓冲，宿主必须再调
     * [RimeEngine.commit]（get_commit）拉取文本并自行上屏——只刷新 composition
     * 拿不到上屏内容（编码已消费、字却丢失，即此前"展开页点选无法上屏"的根因）。
     */
    internal fun selectCandidateGlobal(globalIndex: Int) {
        if (isWubiReverseLookupActive()) {
            selectCandidate(globalIndex)
            return
        }
        // 点选震动反馈与候选栏同源（performKeyPressEffect），保证手感一致
        service.composeViewRef?.let { service.feedbackManager.performKeyPressEffect(view = it) }
        // 入队前先按全局索引取全量候选：调用线程读到的 expandedCandidates 正是
        // UI 渲染的同一份列表；入队后再取可能被编码刷新清空/重建而扑空
        val state = service.candidateState.value
        val expandedCandidate = state.expandedCandidates.getOrNull(globalIndex) ?: return
        val session = service.editorUndoSession
        // 外部候选（智能纠错）：不属于实时会话候选页，直接上屏其文本并清空组合，
        // 不能走 select_candidate(globalIndex)（会选到引擎侧同序号候选）。
        val action = state.expandedActions.getOrNull(globalIndex)
        if (action != null && action.isPluginCandidate) {
            postRimeJob {
                if (session != service.editorUndoSession) return@postRimeJob
                if (service.rimeEngine.getInput().isNotEmpty() || service.rimeEngine.getCandidates().isNotEmpty()) {
                    commitPluginCandidate(action.commitText, globalIndex, expandedCandidate)
                }
            }
            return
        }
        postRimeJob {
            if (session != service.editorUndoSession) return@postRimeJob
            // T9 方案的选词消费由 t9_processor 独立完成，直接调引擎 select 会
            // 遗留 [confirmed, phony] 残留组合态（见 selectCandidateAsync 注释），
            // 降级走候选栏同款路径；取词/注释必须用展开页同一份全量候选——
            // 全局索引与引擎当前页列表错位时会取错词/丢字
            if (isT9Schema(service.uiState.value.currentSchemaId)) {
                selectCandidateAsync(globalIndex, expandedCandidate)
                return@postRimeJob
            }
            val correctionCodes = candidateCorrectionCodes(globalIndex, global = true)
            val ok = service.rimeEngine.selectCandidateByGlobalIndex(globalIndex)
            FileLogger.i(
                "ImeKeyRouter",
                "selectCandidateGlobal: index=$globalIndex ok=$ok"
            )
            if (!ok) return@postRimeJob
            val committedText = service.rimeEngine.commit()
            if (session != service.editorUndoSession) return@postRimeJob
            recordCandidatePick(globalIndex, expandedCandidate, correctionCodes)

            if (committedText.isNotEmpty()) {
                // 智能联想记录（对齐候选栏点选路径，以引擎实际返回文本为准）
                if (SettingsPreferences.isSmartPredictionEnabled(service) && AssociationManager.isInitialized()) {
                    if (service.predictionManager.lastCommittedText.isNotEmpty()) {
                        val lastChar = service.predictionManager.lastCommittedText.last().toString()
                        service.predictionManager.recordInputPair(lastChar, committedText)
                    }
                }
                withContext(Dispatchers.Main) {
                    service.candidateState.value = service.candidateState.value.copy(
                        inputText = "",
                        preeditText = "",
                        candidates = emptyList(),
                        candidateComments = emptyList(),
                        isComposing = false,
                        hasNextPage = false,
                        hasPrevPage = false,
                        isShowingRecentClipboard = false,
                        expandedCandidates = emptyList(),
                        expandedActions = emptyList()
                    )
                    service.commitText(service.spaceEnglishRimeSelection(committedText, service.uiState.value.currentSchemaId))
                }
            } else {
                // 引擎未产生 commit（选中后继续组句的多段场景）：刷新组合态
                withContext(Dispatchers.Main) {
                    service.updateUI()
                }
            }
        }
    }

    /** 候选展开页长按删除自造词：按跨页全局索引删除，删除后重拉全量候选 */
    internal fun deleteCandidateGlobal(globalIndex: Int) {
        if (isWubiReverseLookupActive()) return
        postRimeJob {
            val state = service.candidateState.value
            // 外部候选（智能纠错）：非实时会话词条，禁止按全局索引删除
            val action = state.expandedActions.getOrNull(globalIndex)
            if (action != null && action.isPluginCandidate) {
                FileLogger.i("ImeKeyRouter", "deleteCandidateGlobal: skip external index=$globalIndex")
                return@postRimeJob
            }
            val text = state.expandedCandidates.getOrNull(globalIndex)?.text
            if (text.isNullOrEmpty()) return@postRimeJob
            val ok = service.rimeEngine.deleteCandidateByGlobalIndex(globalIndex)
            FileLogger.i(
                "ImeKeyRouter",
                "deleteCandidateGlobal: text='$text' index=$globalIndex ok=$ok"
            )
            if (!ok) return@postRimeJob
            withContext(Dispatchers.Main) {
                service.updateUI()
            }
        }
    }

}
