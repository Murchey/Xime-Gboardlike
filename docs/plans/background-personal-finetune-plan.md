# 后台个人模型微调行为任务规划

- 日期：2026-12-22
- 状态：规划稿（本轮只落盘规划，不实现训练任务）
- 目标：用户显式开启后，设备处于空闲/充电条件时，使用**用户自己的模型文件与自己的词库文件**在本地训练个人化增量产物，让候选重排逐步适应用户用词习惯；所有数据留在设备内。

## 1. 边界与已知前提

- 现有 `candidate-rerank` 推理链路是 MNN 推理（`files/models/candidate-rerank/model.mnn` + `vocab.json`），当前词级 GRU 语言模型为冻结推理模型；MNN 本仓库配置 `MNN_BUILD_TRAIN=OFF`，不是训练框架。
- 用户词库由 Rime 管理（`rime_ice.userdb`，可导出 `.userdb.txt`；应用注释明确只有主进程能碰 userdb）。词库/模型都视为用户私有文件，训练只能读快照，不能原地改写。
- 后台微调不能阻塞输入法按键线程；不在密码/隐私输入状态下采集或训练；不默认联网、不上传模型或词典。
- 建议分两层交付：**v1 轻量适配器微调（本机可落地）** 与 **v2 基座权重全量微调（研究/高门槛，不默认开启）**。

## 2. 两种“微调”方案与建议

### v1：冻结基座 MNN，训练个人增量适配器（推荐）

- 基座 `model.mnn`、`vocab.json` 只读，不改权重；模型继续提供候选语言模型分数 `lmScore(candidate|context)`。
- 训练两层可解释的轻量参数：
  1. **候选重排适配器 `adapter.json`**：输入为候选页特征（Rime 基础分、LM 平均 logprob、候选词数/单字比例、前文重合、用户词库命中/词频/最近使用等），输出个人融合权重/偏置。用**列表 softmax / pairwise logistic** 学习用户实际选中的候选；对默认融合权重做 L2 正则（避免少量样本过拟合）。
  2. **词级偏置 `word_bias.bin`（可选）**：仅对模型词表内 token 学习小幅 log 概率偏置；由用户词库频次、命中、手动编辑反馈初始化，再通过选择样本更新；限制 ±1.0、小学习率、只更新高频/近期 token。
- 产物只有几 KB～几十 KB，纯本地 CPU 训练；推理延迟增量 < 1ms。
- 优点：无需反向传播通过 GRU；不改用户模型；可单独回滚；离线可复现。

### v2：基座 GRU/输出层全量或 LoRA 权重微调（暂缓）

- 需要训练运行时、反向传播、优化器状态与更大内存/电量；4.07M 参数 GRU+BPTT 在手机上可能占用数百 MB 并持续发热，难以满足“空闲无感”。
- v1 稳定并证明收益后，再评估：导出可训练 checkpoint/LoRA、仅限高端机充电 80%+、每日 CPU 分钟数预算，或者用户主动选择 PC/云端训练（默认关闭）。

## 3. 数据来源与隐私处理

### 3.1 用户自己的模型文件

- 支持当前 `candidate-rerank` 契约：`model.mnn` + `vocab.json`（可选 `manifest.json` 记录 hash、max_context_tokens、vocab_size、来源）。
- 训练前校验：文件存在、大小上限（例如 ≤ 100MB）、sha256、vocab 含 `[BOS]/[EOS]/[UNK]`、与输出词表尺寸一致；不解析执行任意代码；不兼容模型给出明确提示并跳过训练。
- 不修改原文件；只读取。

### 3.2 用户自己的词库文件

- 来源可勾选：
  - 当前统一用户词库（`rime_ice.userdb`，经 `RimeEngine.exportUserDict` 导出 `.userdb.txt` 快照）；
  - 已导入的 `.userdb.txt`/文本码表/`custom_phrase`/用户自选 `.dict.yaml`；
  - 用户手动指定但必须通过格式校验的词库文件。
- 词库快照包含词条、编码、频率/权重、来源时间；只在训练临时目录保存，任务结束/失败后清理（保留不包含原文的统计摘要）。
- OOV 处理：词表内词/字直接编码；未知字回退 `[UNK]` 并在样本权重中降权；v1 不扩展模型词表/embedding。

### 3.3 交互样本（可选，默认需用户勾选）

- 在现有候选重排/选词链路增加**本地环形缓冲**（SQLite 或 JSONL，上限例如 5,000 条/10MB，保留 30 天）：
  - 记录：候选（模型词 token id 序列、Rime 页 index、融合前特征、LM 分数、个人词典命中掩码），用户最终选择 index（通过 `CandidateAction` 映射回原页 index），停顿/句首、方案 id、时间桶；
  - **默认不保存原始前文**，只保存长度/token hash 或截断 token id；不保存密码/剪贴板/短信正文；上下文特征用于匹配即可。
  - 明确排除：`EditorInfoClassifier.isSecretEditor`、隐私输入开关开启、T9/手写/非中文等非目标路径、搜索/密码字段、用户停用记录。
- 选词后若用户继续编辑/撤销或删除，可标记为弱反馈或用奖励衰减；没有明确点选（空格直接首选）也可记为“接受当前 top”。
- 数据只写入 app 私有目录并设 `MODE_PRIVATE`；可选 `EncryptedFile`/Keystore 包装；设置页提供“查看使用条数/清空学习记录/停用采集”。

## 4. 调度：什么时候允许在后台跑

### 4.1 默认调度条件（全部满足才启动）

- 用户显式开启“空闲时微调个人模型”；
- 屏幕熄灭且设备空闲（JobScheduler `setRequiresDeviceIdle(true)` + `PowerManager.isInteractive == false`）；
- 正在充电（默认 `setRequiresCharging(true)`），或用户选择“允许充电/电量≥50%”；
- 电池不低（`setRequiresBatteryNotLow(true)`），温度/热状态不高于 `THERMAL_STATUS_LIGHT`（或设备不支持时经验阈值）；
- 最近 N 分钟无按键/输入法活跃（额外守卫；IME 有按键事件即取消/暂停）；
- 存储空间 ≥ 150MB，可用内存足够，当前无其他训练任务；
- 距离上次训练 ≥ 12 小时且词库/模型/样本摘要发生变化（避免空转）。

### 4.2 实现载体与生命周期

- 使用 `JobScheduler`（Android API 28+，现有 minSdk 28）：`JobInfo.Builder` 设置持久任务、`setRequiresDeviceIdle(true)`、`setRequiresCharging(true)`/BatteryNotLow、`setPeriodic`（≥15 分钟）或一次性重排；进入应用私有 `JobService`。
- 不引入第二个 Application/进程：v1 的轻量适配器训练在**主进程的后台低优先级线程**执行（避免复制 IME/Rime 状态；也遵守只有主进程操作 userdb 的限制）。
- 训练线程：`THREAD_PRIORITY_BACKGROUND`，线程数上限 1–2，不持 `rimeLock` 长时间；词库快照在启动任务前/解锁时通过已有 `RimeEngine` API 在短暂加锁内导出到临时文件，若期间系统解锁/IME 活跃立即放弃本轮等待下次。
- 任务中 `onStopJob`/`PowerManager.ACTION_SCREEN_ON`/输入法活跃回调：写 checkpoint、停止训练、返回 `true` 重调度；不得在用户已开始打字后抢占 CPU。
- 单个 run 预算：CPU 墙钟 3–10 分钟、最多 1 个 epoch/样本上限（例如 2,000 条）、内存 < 80MB、输出文件原子写；超时/电量下降/热状态上升立即停止。
- 启动延迟：JobScheduler 不保证精确时间；UI 必须显示“空闲时自动运行”，不能承诺立即执行；可额外提供用户点击“现在微调”的前台确认路径（仍可取消）。

## 5. 训练任务状态机

```
DISABLED
  → READY (有开关、模型/词库变化或样本足够)
  → SCHEDULED (JobScheduler 已注册)
  → SNAPSHOT (导出用户词库/读取样本，校验模型)
  → TRAINING (低优先级训练，可 checkpoint)
  → VALIDATING (留出集/安全门禁)
  → PROMOTED / SHADOW / DISCARDED / FAILED
```

- 持久化 `state.json`：jobId、baseModelHash、vocabHash、dictDigest、sampleDigest、startedAt、step、状态、错误码、artifactDir、上次成功时间；进程被杀后可从最近 checkpoint 恢复或标记失败。
- 同一时刻全设备只允许一个训练 Job（JobScheduler 唯一 ID + 进程内互斥）；禁止与模型下载/导入、方案部署同时进行；冲突时延后。

## 6. 训练数据与算法细节

1. **词库自监督样本**：从用户词库快照抽取词/短语（按频率与近期使用加权），构造 `[BOS] + tokens + [EOS]` 作为 LM 正样本；用于词级偏置/适配器的先验初始化。
2. **候选偏好样本**：从环形缓冲按时间切分（最后 20% 作为验证，同一输入/会话不跨集合）；每个样本是该页候选集合与用户选择。
   - 损失：`-log softmax(score_chosen)`（列表）或 `log(1+exp(score_other - score_chosen))`（成对）；只更新适配器/偏置，默认融合权重作为正则中心。
   - 特征标准化在训练时计算均值/方差并写入 `adapter.json`；推理端按版本加载；缺失特征用 0 并回退默认权重。
3. **字典项映射**：通过模型 vocab 分词；对同一词的不同编码/频率聚合；只取置信度高的用户词典条目。
4. **数据量门槛**：选词样本 < 50 或词典条数 < 20 不启动（可只更新词级偏置）；样本上限、采样/去重、按用户最近使用衰减；不使用外部语料清洗。
5. **可复现**：固定随机种子/排序，保存数据摘要、特征字典、超参数、样本计数；`metrics.json` 记录训练/验证损失、top1/MRR、耗时。

## 7. 产物、原子切换与回滚

- 目录约定（示意）：
  - `files/candidate_training/state.json`、`runs/<runId>/{manifest.json,checkpoint.bin,adapter.json,word_bias.bin,metrics.json}`；
  - `files/models/candidate-rerank-adapters/<baseHash>/<adapterId>/...`；
  - `files/models/candidate-rerank/{model.mnn,vocab.json}` 为基座只读。
- 写入只到 `.tmp`，`fsync` 后原子 `rename`；`manifest.json` 记录 base/vocab/dataset hash、格式版本、校验和、时间、训练指标、是否 shadow。
- 通过偏好/指针选择 active adapter；`CandidateRerankModelSlot` 加载时：基座可用但适配器缺失/损坏/哈希不匹配 → 只丢掉适配器，回退基座；基座不可用 → 整条重排回退 Rime 原序。
- 保留最近 2–3 个适配器版本；设置页“恢复默认”一键清除 active 指针并删除/归档个人产物；旧版本在滚动窗口后清理。

## 8. 验收与防退化门禁

- 验证集指标：相对启用前 top-1 命中提升（例如 ≥ +2% 相对值），MRR 不下降；词典困惑度只作辅助，不单独作为线上晋升依据。
- A/B 影子阶段（可选）：先只计算个人分数并记录反事实排名，不影响实际按键排序；观察 N 天且样本数足够后再晋升。
- 安全检查：在保留测试语料上无新增错误首选、无热路径延迟 P95 恶化 > 2ms、无 OOM/崩溃、无隐私样本进入训练；`max sentences`/停顿行为不回归。
- 训练失败时必须保持基座与现有候选顺序；任何门禁失败都标记 `DISCARDED` 并保留原因，不反复重试同一失败样本。

## 9. 权限/UX 与安全

- 设置页新增“个人微调”区块（默认关闭）：选择基座模型文件、词库来源、是否使用选词记录、仅充电/空闲、最近训练结果、立即运行/暂停/撤销、清空学习数据和样本计数。
- 首次勾选时明确说明：数据仅在本机使用、不联网、训练会在充电且空闲时运行、如何删除；关闭开关立即取消 Job 并清空临时快照。
- 不申请新存储/网络权限（使用应用私有目录）；若模型/词库来源是外部 SAF 文件，只读取用户明确选择的副本。
- 安全：模型/词库均视为不可信输入，校验大小/hash/字段类型，限制解析复杂度；训练仅在无 UI 的后台线程，不加载任意动态库，不执行文件中的脚本；失败日志不打印用户词内容。

## 10. 分阶段实施建议

- Phase 0（当前不做训练执行）：补候选页/用户选择本地埋点协议（可先只落特征/ID，不动现有日志开关）、词库导出快照适配层、模型/vocab manifest 校验与版本目录。
- Phase 1：实现 v1 候选重排适配器 + 词级偏置训练（纯 Kotlin/本地），在电脑回放集验证有效后上真机；产物/回滚/设置页可先内部调试开关。
- Phase 2：接入 JobScheduler 空闲充电调度、资源/热/电量/打断策略、通知与用户设置、隐私开关；真机验证息屏充电运行、亮屏即停、杀进程恢复。
- Phase 3：影子评估→自动晋升/一键撤销；统计收益与耗电，确定是否默认提议开启。
- Phase 4（研究，不默认）：基座 GRU/LoRA 权重微调或用户自选云/PC 训练导入；必须先有可训练格式与显存/电量评估。

## 11. 待产品确认的问题

1. 用户要的“微调”是否接受 v1 的**冻结基座 + 个人适配器/词偏置**，还是必须改写基座权重？（前者可立即本地空闲运行，后者大幅提高复杂度与资源门槛。）
2. 是否允许默认采集选词样本（需明确 opt-in），以及是否保存候选 token id（为训练所需）与保留期限？
3. 默认是否仅充电才训练，允许电量/温度阈值如何设定？是否接受 JobScheduler 延迟不精确？
4. 是否偏好 v1 不做 `word_bias` 只做列表重排适配器，还是同时保留词级偏置？
5. 是否提供跨设备导出/导入个人适配器（本地备份，不默认上云）？
