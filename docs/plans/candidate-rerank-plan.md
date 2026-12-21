# 候选整句重排：本轮已完成项与 MNN 模型后续接入计划

- 日期：2026-12-21
- 范围：XimeGboard（`com.ximegboard`，debug/release-debuggable 自检包）
- 状态：代码骨架、原生 n-best 导出、上下文/停顿管线、融合回退、schema 开关与模型槽位已完成；**真实自训 MNN 重排模型与分数校准尚未接入**，因此功能默认关闭。
- 约束：不使用/不打包 CyIME 的代码、模型或权重；不把自训模型硬编码进 APK；保留用户 .gram 加载/启用能力。

## 本轮已实现（不依赖 MNN 权重可验证）

### 1. 不再默认随包 ngram，同时保留加载能力
- 从 `app/src/main/assets/gram/XimeGboard.gram` 移除随包资源；删除只服务默认落盘启用的 `GramBundledModel.kt`。
- `BundledResources.VERSION` 升到 6；资源清单只保留随包手写模型 `ochwpro`。
- 已有设备上已安装的 `files/rime/XimeGboard.gram` 与用户设置不主动删除；`GramImporter`、`GramPreferences`、`GramActivation`、`rim_jni` 的 octagram/grammar 能力与设置页保留，用户仍可导入/启用 `.gram`。
- 不迁移、不自动激活任何原有内置 gram；全新安装默认无语法模型。

### 2. 原生 n-best 候选页快照（只读 JNI）
- `rime_jni.cc`：`Rime::getRerankPageJson()` + JNI `nativeGetRerankPageJson`。
- `RimeEngine.getRerankPageJson()`：在 `rimeLock.tryLocked` 中读取当前会话、当前 fps composition 最后一段的当前页；无会话/无菜单/无组合返回空串。
- 导出与 `getCandidatesWithComments` 当前页同序的 JSON：候选 `index/text/comment/type/quality/isSentence`；整句候选额外含 `sentenceWeight/sentenceStart/sentenceEnd/words`；词项含 `text/weight/codeSize/matchingCodeSize/commitCount/qualityLen/codeStart/codeEnd`。`codeStart/codeEnd` 由 Rime `Sentence::word_lengths_` 累加得到，用于把分词边界对齐到 raw input 位置。
- JSON 仅在本进程用于排序；不写入日志/数据库；坐标/分词信息只读，不改 Rime 候选生成。

### 3. Kotlin 候选模型/解析与纯函数排序层
- `rerank/RerankModels.kt`：`RerankWord/RerankCandidate/RerankPage` 与 `RerankPageParser`；无效 JSON 或字段异常返回 null，调用方回退。
- `rerank/CandidateRerankScoring.kt`：
  - `RerankContextFactory`：前文尾部最多 24 字、换行压平；句首判断覆盖空白、`。！？!?.;；…` 及结束引号后再判断；`isPaused` 进入评分门槛。
  - `CandidateRerankEngine.order()`：页内 z-score 基线（Rime `sentenceWeight` 原序先验 0.5）融合词质量、更少词、单字词比例、前文词重合（句首不加前文重合）与可选 MNN `modelScore`（1.0，未接入时忽略）；热路径门槛 0.12，停顿重评门槛 0.04；分数不足以越过门槛或模型分数不完整时返回 null，保留原序。
  - 实验权重是未校准初值，仅在重排开关启用时使用，不能视为质量结论。
- `rerank/CandidateRerankPresentation.kt`：纯函数逐位生成显示候选与引擎原页 index；非法排列返回 null。
- `service/CandidateRerankCoordinator.kt`：
  - 仅非 T9、非手写、非笔画方案且非密码编辑器、隐私输入关闭时运行。
  - 先核对 native 快照文本/注释与调用方候选完全一致，再进入排序，避免错页。
  - 输出 `CandidateTransformResult(candidates, actions)`，每个显示候选的动作是 `CandidateAction.engine(原页 index)`；Rime 选词仍走原页 index。
  - 停顿重评：新候选更新后约 380ms，只有当前输入/方案/展示候选/动作仍与上次一致，且 Rime raw 页与上次相同，才以 `isPaused=true` 重评；结果为空不更新。
  - 模型缺失或模型抛异常/分数缺项返回 null，保留 Rime 原候选与动作（回退）。
  - 调试日志只写数量/开关，不写候选文本或前文。

### 4. 主输入路径接入
- `ImeKeyRouter.sendTransformedResult()`：插件不变换（`transformed == null`）且非 ASCII、非空输入时，在纠错候选升位前调用重排；结果继续走既有纠错升位与动作映射。
- `ImeKeyRouter` 的内联候选刷新路径：同样仅插件不干预时调用。
- `XimeInputMethodService.updateUI()`：插件不干预时调用；`applyComposition` 接收动作列表。
- 插件返回变换结果时不叠加本重排，避免破坏插件索引语义。
- 新增默认关闭开关 `SettingsPreferences.isCandidateRerankEnabled()`（`candidate_rerank_enabled=false`）；debug/debuggable 可用 `adb shell settings put global xime_candidate_rerank_experiment 1` 强制试验，关闭后不产生 n-best 补丁与重排。

### 5. 受控 n-best schema 补丁
- `rerank/CandidateRerankSchemaPatch.kt`：仅对 `script_translator` 方案且非 T9 写入带 `# xime-candidate-rerank` 标记的：
  - `translator/max_sentences: 4`
  - `translator/sentence_cutoff_threshold: 0.5`（默认 0.1 相对截断在实测短语只留 1 句；0.5 后得到多句）
- 用户已手写的同名键值不覆盖；关闭时只删除本工具标记行，保留用户其它 patch（含 imported_dicts/grammar 等）。
- 在 `RimeEngine.ensureT9SchemaPatchesForDeployedSchemas()` 内按当前开关幂等同步；custom 变更随后由既有 `ensureDeployment` 增量部署。
- 已在设备验证：开启后 `files/rime/build/double_pinyin_flypy.schema.yaml` 出现 `max_sentences: 4`；用例见下。

### 6. MNN 模型槽位占位
- `CandidateRerankModelSlot`：固定目录 `files/models/candidate-rerank/`，固定文件名 `model.mnn`；提供 `modelFile()/isModelFilePresent()/open()`。
- `CandidateRerankModel` 接口与 `CandidateRerankModelRequest(page, context)` 已定义；`open()` 当前恒返回 null（不加载任何模型）。
- APK 不包含该槽位模型，不把训练源模型打包；`files/models/candidate-rerank/model.mnn` 预留未来放置自训转换产物。

## 本轮测试/真机验证

- 单测（`com.kingzcheung.xime.rerank.*`）：上下文句首/24 字截断、词路径融合、句首不加前文分、停顿门槛、非整句槽位不动、模型分数/缺失回退、合法排列动作映射、非法排列回退、schema 补丁幂等/尊重用户键/关闭只删标记/T9 排除，全部通过。
- 全量单测：`test` 共 2,335 项，3 项既有基线失败（`KeyboardPanelConfigTest`、`KeyboardRowsLayoutConfigTest`、`KeysConfigLayoutReloadTest`），与本轮改动无关。
- 构建：`assembleDebug` 与 `assembleRelease -PximeAbi=arm64-v8a -PreleaseDebuggable=true` 成功；不执行 `clean`。
- 真机：Xiaomi 21091116AC（Android 13，serial `GM4XIV8TGABUTOPJ`），通过 adb 安装兼容签名的 release-debuggable 测试包验证。
- 真机验证记录（开关强制开）：
  - 新安装 APK 中已无 `assets/gram/XimeGboard.gram`；`ime list`/应用仍正常加载（用户目录旧 gram 不删除）。
  - `rime_ice` 全拼新组合输入 `womenyiqiquchifan`：日志出现 `snapshot candidates=50 sentences=4 words=10 ... start=true`，约 400ms 后出现停顿日志 `paused=true`。
  - 未放宽 cutoff（默认 0.1）时实测只保留 1 句；代码补丁同时写 `max_sentences=4` 与 `sentence_cutoff_threshold=0.5`，重建部署后同一输入出现 4 句。
  - 提交一句后继续输入新短语 `mingtianwomenyiqiqugongyuan`：日志 `start=false`、`sentences=4 words=15`，随后 `paused=true`；前文识别与停顿重评均在真机触发。
  - 关闭 debug 全局开关并重启进程后，日志 `CandidateRerankSchemaPatch enabled=false changed=8`；两个工具键的标记行全部移除、用户 `imported_dicts`/grammar 补丁保留，`build/double_pinyin_flypy.schema.yaml` 中 n-best 工具键消失；再输入时 `CandidateRerank: snapshot` 日志计数不再增长（运行期停用）。
  - 测试期间未观察到密码/敏感输入日志内容；候选文本未写入 rerank 日志；新安装 APK 无随包 gram 资源。
  - 真机测试完成后已还原原应用版本（1.3.6）、原默认 IME、原 schema 偏好与 `default.custom.yaml`、删除 debug 全局开关，并移除临时截图/备份文件。

## 未完成 / 依赖模型完成后的后续会话

以下不是当前代码缺陷，而是必须等自训模型产物或后续产品决策才能完成的部分：

1. **MNN 读取与推理适配器**：实现 `CandidateRerankModel`（可用现有进程内 MNN 3.6.2/JNI 机制），在 `CandidateRerankModelSlot.open(context)` 加载 `files/models/candidate-rerank/model.mnn`；模型不存在、加载失败、不支持算子或输出缺项必须返回 null 回退原序。
2. **模型转换与接口契约**：训练阶段先产出 `model.onnx`（当前训练目标是词级 GRU 语言模型，不等于最终 reranker）；后续需定稿 ONNX→MNN 转换、输入/输出张量形状、量化格式、是否要特征重排模型；当前导出字段不足以覆盖的 pinyin 拼写/声调/模糊音/纠错标记等，需要扩展 native JSON（保持字段向后兼容）与 `RerankModels`。
3. **融合权重与门槛校准**：`RerankFusionWeights`（base 0.50、wordQuality 0.12、fewerWords 0.10、contextOverlap 0.35、singleChar -0.04、model 1.0、activeMargin 0.12、pauseMargin 0.04）目前是待回放校准的初值；需用真实自训模型分数与用户输入回放集确定权重、margin、句首/停顿差异，并决定是否替换/叠加当前启发式分数。
4. **模型质量与性能验收**：需要离线回放指标（首选命中、MRR/Recall@K、句首/停顿场景、分句边界、长句），真机 p50/p95 延迟、内存峰值、低端机回退；当前禁用/无模型路径已验证不阻塞。
5. **停顿重评的真实模型验证**：本轮已验证句首/前文场景的热路径 n-best snapshot 与 `paused=true` 停顿重评触发，以及不候改序时保持原序的回退；模型到位后需验证模型分数下停顿能改序、且不抖动/不抢用户已选候选。注意：复输已提交过的同一短语会命中 Rime 用户词可靠短语，不产 Multi-sentence（本轮实测续写同串时 `sentences=0`，换新短语后为 4 句），这是预期的可靠词短路，不应强行覆盖。
6. **范围/产品控制层**：本轮只接入 26 键/全拼等非 T9 `script_translator` 页；候选展开页、T9、滑行/英文、表情搜索未接入；之前调研中更广的 CyIME 对齐项（用户 pin 固定位、隐藏、纠错置信度门控、直接语言补全、统一学习事件等）仍是后续产品层工作，不应和 MNN 槽位混淆。
7. **开关放量**：当前默认关闭，仅设置页之外的 `candidate_rerank_enabled` 偏好或 debug 全局可开（debug/releaseDebuggable）；模型质量验收通过后再决定 UI 开关、模型导入/下载/存储管理及默认值。
8. **发布清理**：最终启用前移除/降噪调试日志或保留无文本统计；评估 `CandidateRerankSchemaPatch` 写入的 `sentence_cutoff_threshold=0.5` 是否对非重排用户/方案有额外候选成本（当前仅开关开启时写）。

## 模型完成后的下一步清单（给重启后的会话）

1. 检查训练产物（本地/云 `outputs/models_v1`：`model.onnx`、`model_int8_dynamic.onnx`、`vocab.json`、`metrics.json`、`MODEL_CARD.json`）；不把训练服务器状态轮询当作本任务前提，也不使用 CyIME 权重。
2. 明确这是一个词级 LM 的打分器还是训练得到的 reranker：若要用作整句重排，先在回放/离线脚本中定义逐候选打分接口，再转 MNN；不要直接把 `token ids → logits` 套到当前 `CandidateRerankModel` 上。
3. 实现 `CandidateRerankModelSlot.open` 适配器，保持现有 `RerankPage`/`RerankRequestContext` 输入与 `Map<Int, Double>` 输出；失败全回退。
4. 校准 `RerankFusionWeights`，补充单测 + 回放；真机复测：新组合 n-best（多句）、前文上下文、停顿、选词上屏 index/上屏文本、禁用开关回退、T9/密码跳过、连续快速输入延迟。
5. 更新 `PROGRESS.md` 与本计划状态；中文 commit（不 push），不执行 `clean`。
