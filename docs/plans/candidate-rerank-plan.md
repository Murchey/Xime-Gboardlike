# 候选整句重排：本轮已完成项与 MNN 模型后续接入计划

- 日期：2026-12-21
- 范围：XimeGboard（`com.ximegboard`，debug/release-debuggable 自检包）
- 状态（2026-12-21）：代码骨架、原生 n-best 导出、上下文/停顿管线、融合回退、schema 开关与模型槽位已完成并提交 `aa44aee5`。
- 状态（2026-12-22 更新）：自训 GRU 已转换为 MNN 并接入实验槽位（`model.mnn` + `vocab.json`），MNN 仅在停顿重评时调用；**仍默认关闭**。真机质量评估见文末“2026-12-22 MNN 接入与真机评估”：链路可用、可改序并正确上屏，但当前词级 LM 尚未证明能带来稳定的重排优化。
- 状态（2026-12-22 补充评估）：上游商店 v3 int8（small-v3/base-v3）虽能改序，但在“反映/反应”等真实同音歧义上均误选，体积/延迟也高于旧 gram；**决定继续沿用旧版 XimeGboard.gram，已恢复随包旧 gram 资产与默认安装（BundledResources v7）**。旧 gram + 结构化规则层实测未见排序提升，神经重排继续默认关闭。详见文末“上游 v3 与旧版 gram 对照”。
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

## 2026-12-21 当时的未完成清单（2026-12-22 已部分推进，最新结论见文末更新）

以下保留作历史计划；MNN 转换、接入和首轮真机评估已于 2026-12-22 完成，其余质量/控制层事项仍待后续。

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

## 2026-12-22 MNN 接入与真机评估

### 模型转换与运行接入

- 使用 MNN 3.6.2 `mnnconvert` 将训练产物 `model.onnx` 转为 native-GRU MNN（`--useOriginRNNImpl`；避免 While 子图，Interpreter 可直接运行）：`model.mnn` 29,334,588 字节，SHA-256 `16752c85d60448fd56b9cb505a5d741756a8c8c569206ff1fe78842c8203f8b4`。
- 与 ONNX Runtime 在 seq=4/17 上对比，最大绝对误差约 7.6e-6；本地保存于 `modelTrainning/models_v1/model.mnn`（另一份在本地部署镜像 `InnovativeSpace/ubuntu-cloud/xime-rerank/outputs/models_v1/`）。
- 槽位文件：`files/models/candidate-rerank/model.mnn` + `vocab.json`；应用启动时仅在实验启用时后台加载，`open()` 未就绪/失败返回 null。
- 词表：训练 vocab 12,753（6000 词 + 6749 单字 + 4 特殊）；端侧最长匹配（最大词长 7 字）+ 单字/UNK 回退，输入上限 48 token（BOS/前文/候选/EOS；前文不参与分数）。
- 打分定义：对候选 token + EOS 求总 logprob（序列对数概率，越大越好）。实测发现对 token 求**平均** logprob 会偏向拆成更多常见字的错误候选（如“公寓”→“公会”），改为总 logprob 后该偏差明显消失；因此采用总和。
- 由于 MNN 单词级 GRU 在按键冲突测试中约 35–100ms/次（冷启动首评约 130–150ms），最终只在 380ms 停顿重评时调用 MNN；热按键路径仅保留轻量规则基线，防止拖慢打字。

### 真机评估（小米 21091116AC / Android 13 / rime_ice / 测试构建）

- 正常链路验证（总 logprob 版本，11 条自然短语、每条取停顿后 n-best）：模型自身最高分候选与 Rime 首选一致 9/11；其中 1 条模型更偏好可接受的同义/写法差异（“你在干嘛…”→“你在干吗…”）并被融合层采纳；另 1 条模型误选（“今天天气真好我们…”→“今天天气真使我们…”）被 Rime 基础先验挡住，未改变首选。
- 可复现改序案例：输入 `nizaiganmawoxiangquzhaonile`，基线首页首选为索引 0「你在干嘛我想去找你了」；停顿后模型输出 `order=[1,0,3,2,...]`，首位变为索引 1「你在干吗我想去找你了」。真机点击首位后短信正文准确上屏「你在干吗我想去找你了」，验证了 MNN 推理、停顿重评与 `CandidateAction.engine(原页 index)` 映射。
- 对照：改用总 logprob 前（平均 logprob，早期测试构建），输入 `mingtianwomenyiqiqugongyu` 曾把基线首选索引 0「明天我们一起去公寓」换成索引 2「明天我们一起去公会」（模型分数更高但质量存疑）；总 logprob 后该案例不再改序，说明评分归一化对当前小模型影响很大。
- 真机延迟记录：停顿重评 `modelMs` 约 30–107ms（首次/偶发约 130–152ms，含 MNN resize/padding 及日志开销）；热路径 `modelMs≈0.0`，未见模型加载阻塞 App 启动。
- 已知边界：只有 `page.sentenceIndices.size >= 2` 且输入/展示态稳定时才会在停顿重评调用模型；Rime 命中可靠整句/用户词（sentence=0/1）时按原序；上下文测试（提交「我妹妹是护士」后输入 `taquyiyuanle`）中 Rime 候选集未生成“她”，模型无法修正未出现在 n-best 中的目标。

### 验证

- 重排相关单测 22 项全部通过（含新增 `RerankWordLmModelTest` 6 项）；全量单测 2,341 项，仅既有 3 项基线失败（KeyboardPanelConfigTest / KeyboardRowsLayoutConfigTest / KeysConfigLayoutReloadTest）。`assembleRelease -PximeAbi=arm64-v8a -PreleaseDebuggable=true` 与 `assembleDebug` 均成功，未执行 clean。
- 最终清理构建在真机复测：`paused=true modelUsed=true changed=true order=[1,0,2,3,...]`；临时 Eval 文本捕获与入口诊断日志已移除；真机已恢复 1.3.6 原包/IME/偏好并删除推送模型。

### 结论与后续

- **结论：MNN 接入/回退/动作映射链路已通过真机验证，但当前词级 LM 尚未证明能稳定优化重排质量；单独依赖该模型反而会在个别句子上偏好好拆字/高频字候选。** 因此保持默认关闭，不建议直接对用户开启。
- 原因判断：词级 GRU 仅训练 3 epoch、验证 ppl≈259，训练目标是 next-token；作为候选排序器缺少成对/列表偏好训练与长度/分词校准；Rime 本身首选通常已是自然候选，能改进的空间集中在少量歧义/上下文案例。
- 下一步建议：以候选选择日志/回放集训练**成对或列表式 reranker**（或至少对词级 LM 进行候选级校准/微调），扩大 oracle 标注集；保留总 logprob 作为特征而非唯一答案；若继续用词级 LM，需评估长度归一化、词表/子词惩罚、上下文窗口与融合权重。后台个人微调规划见 `docs/plans/background-personal-finetune-plan.md`。

## 2026-12-22 上游商店 v3 与旧版 gram 对照

### 上游 v3 量化 int8 模型

- 从上游模型索引 https://index.ximei.me/models/mnn/index.yaml 下载并按 SHA-256 校验：`predictive-text-small-v3` `model.mnn` 26,607,928 字节（SHA-256 `1cce5bf7...0eee00d`）；`predictive-text-base-v3` `model.mnn` 41,747,212 字节（SHA-256 `d0a6ad1a...d14fb9`）；共用 `vocab.json` 163,638 字节。
- 模型合同：`input_ids` int32[1,L] → `logits` float[1,L,10000]；词表 10,000（去特殊 9,996），最长匹配整词/字、跳过 OOV；v3 为连续 token 流，不加 BOS/EOS，上限 64 token。端侧扩展 `RerankVocabulary` 解析顶层直接词表；新增 `RerankPredictiveLmModel`，以“，”作句首边界，连续序列只对候选 token 求总 logprob；JNI 输入上限放宽至 63。
- 真机 small-v3：11 条自然短语的模型首选均与 Rime 首选索引 0 一致，`order=none`；停顿耗时约 71–114ms。
- 真机同音歧义 `taxiangwofanyingleyigewenti`：原始 0「他向我反映了一个问题」(-48.4374 / small -51.3053 / base -53.3979)，2「他向我反应了一个问题」(-56.6613 / small -41.5333 / base -39.5402)，两个 v3 模型都把索引 2 提到首位（`order=[2,0,1,3,...]`），选择错误用词；base-v3 该次停顿约 224ms。离线复测“反映真实情况/反应真实情况”等同向偏好；上下文“我妹妹是护士”下离线两者偏好“她”，但真实 Rime n-best 没有“她”，端侧不能修正候选集外目标。
- 结论：上游 v3 两档是成立的候选 LM、评测链路正常，但会因词频偏差做有害改序，未达到替换旧 gram 的门槛。

### 旧版 gram 与结构化改造

- 保留设备上已有 `files/rime/XimeGboard.gram`（13,790,196 字节，SHA-256 `ac481878...7a4e7fb`）；构建后 rime_ice 的 `grammar.language=XimeGboard`；不放任何神经模型文件，仅启用 schema n-best 扩展（max_sentences=4、sentence_cutoff_threshold=0.5）与现有规则融合/停顿重评。
- 11 条自然短语全部 `order=none`；`taxiangwofanyingleyigewenti` 保持原首选「他向我反映了一个问题」；前文「我住在」后输入 `gongyulimianzhusuhenshufu` 也保持「公寓里面住宿很舒服」。
- 反例 `zhegecaizhentaihaochile`：旧 gram 首选「这个才真太好吃了」不自然，4 个整句候选未生成正确“这个菜真太好吃了”，结构化规则层 `order=none`，无法凭空修复。
- 结论：当前结构化层相对旧 gram **没有观察到排序质量提升**；它提供 n-best 多样性与回退护栏，但规则权重保守且候选缺失时无能为力。产品决策：继续沿用旧版 gram，不启用神经候选重排。
- 代码处置：恢复 `assets/gram/XimeGboard.gram`、`GramBundledModel.kt` 及 `BundledResources` 随包安装（VERSION=7，旧用户已有选择仍尊重）；上游/自训 MNN 适配保留为默认关闭的实验代码，不随包权重。
- 验证：重排相关单测 27 项通过；全量单测 2,346 项仅既有 3 项基线失败；最终 `assembleRelease -PximeAbi=arm64-v8a -PreleaseDebuggable=true` 与 `assembleDebug` 成功，APK 含旧 gram 资产且真机加载无异常。
- 评测截图与明细另存 `modelTrainning/models_v1/evaluation-2026-12-22/upstream-v3-and-gram/README.md`（不纳入仓库）。
