# 拼音前文重排输入链路

在普通编辑框里输入“警方正在调查这起”，再键入 `shijian`。在本阶段的隔离词库中，关闭实验时首选为“时间”，开启后为“事件”。同样的前文和九键码 `7445426` 也能选中“事件”并消耗全部数字。本文沿这个例子说明前文从哪里来、哪个候选可以移动、选择后怎样学习，以及如何定位回归。

**开关在语法模型页，名称为“启用拼音前文排序”，默认开启。** 尚未保存偏好时采用开启值，已显式开启或关闭的用户继续沿用原选择。 使用已部署的本地 `.gram`，无需训练或下载新模型。关闭后停止向新组合提供编辑器前文，原有词典、句内语法、联想和个人学习仍按各自设置运行。切换开关后请清空当前组合再比较。

[第一阶段验证报告](pinyin-rank-phase1.md) · [原生回放说明](../scripts/test/candidate_quality/README.md) · [外部 PR 标准](external-pr-standard.md)

## 1. 输入从编辑框到候选栏

```text
编辑框光标前文 → 主线程检查资格 → 按会话和方案保存短快照
   ├─ 全拼 / 双拼 / 合并键 → 逐键输入或重建编码 ────┐
   └─ 九键 → 串行队列处理数码或退格 → flush ──────┤
                                                 ↓
标准 UTF-8 → JNI 单次调用作用域 → ScriptTranslator 查询与去重
   ├─ 普通拼音 → 最多 12 个原生候选 → 原有后续过滤
   └─ 九键 → 合并翻译结果 → 最多 5 个候选 → 单字提权与去重
                                                 ↓
候选栏 → 选择实际候选 → 完整或分段消费 → 按原有资格学习
```

**职责边界。** 词典和译码器决定能召回哪些词。前文重排只对已召回的原生候选换序，不补词、不改编码，也不调整组句搜索宽度。上屏后的联想预测是另一条路径。原生对象随位置一起移动，选择操作使用重排后的菜单，不能按旧索引在界面上单独替换文字。

## 2. 资格、隐私和快照

[语法模型页](../app/src/main/java/com/kingzcheung/xime/ui/settings/GrammarModelScreen.kt) 通过 [PinyinRankActivation](../app/src/main/java/com/kingzcheung/xime/rerank/PinyinRankActivation.kt) 保存 `pinyin_rank_enabled`。Debug 构建中，系统全局项 `xime_pinyin_rank_experiment=1` 也可启用。做关闭对照前先检查该项，发布构建忽略它。

[输入法服务](../app/src/main/java/com/kingzcheung/xime/service/XimeInputMethodService.kt) 的 `capturePinyinRank` 在读取宿主前检查以下条件。

| 条件 | 行为 |
| --- | --- |
| 方案 | [白名单](../app/src/main/java/com/kingzcheung/xime/rerank/PinyinRankGate.kt) 接受 `rime_ice`、七种内置双拼及其 `_14jian`、`_17jian`、`_18jian` 派生方案（含 `_abcde`），另含 `t9_pinyin`。五笔、手写、笔画与白名单外方案不参与。 |
| 编辑器 | 仅限普通宿主，选区起点已知且首尾相等。缺少 `EditorInfo`、受限编辑器、密码框、宿主指定 `IME_FLAG_NO_PERSONALIZED_LEARNING` 时跳过。 |
| 输入状态 | 英文直输、应用隐私输入或九键尚有已选分段时跳过。 |
| 个人重排 | 非九键若 [CandidateRerankActivation](../app/src/main/java/com/kingzcheung/xime/rerank/CandidateRerankConfig.kt) 已开启，继续走原路径，避免两次重排。九键不受这项互斥限制。 |

新组合开始时，主线程向 `InputConnection` 请求光标前最多 16 个 UTF-16 代码单元。[PinyinRankSession](../app/src/main/java/com/kingzcheung/xime/rerank/PinyinRankSession.kt) 按码点从尾部取最多 8 个，避免切断代理对。读取失败、返回空值或仅有空白时不提供前文。新路径不为这份快照增加持久化、网络请求或内容日志。

快照含 `editorUndoSession`、方案 ID 和前文。后续按键复用快照。开始或结束输入、隐藏窗口、组合区外移动选区、上屏清理或重新采样时，旧快照会失效。排队任务持有读取函数，实际调用时检查快照对象身份、会话、方案、英文和隐私状态。过期时返回 `null`，避免把旧编辑框内容带到下一次查询。

## 3. 两种输入时序与 JNI

| 操作 | 前文在哪里传入 | 原因 |
| --- | --- | --- |
| 普通拼音按键 | [ImeKeyRouter](../app/src/main/java/com/kingzcheung/xime/service/ImeKeyRouter.kt) → `processKeyAndGetResult` | 新组合用 `isInputEmptyForRank()` 判断。引擎锁忙、会话变化时放弃本次前文。 |
| 编码中间插入、分隔符、退格 | 重建编码的 `setInput` 或处理单键的 `processKeyAndGetResult` | 复用已有快照。是否允许移动仍由原生实际段范围和编码光标决定。 |
| 九键数码、退格、合并的连续退格 | [T9InputController](../app/src/main/java/com/kingzcheung/xime/rime/T9InputController.kt) → `processKey` → `t9FlushRimeInput` | `processKey` 只登记待处理动作，真正的组合查询发生在 flush。主线程按 `cachedInput.isEmpty()` 判断新组合，后台队列读取快照，不跨线程访问编辑框。 |

[RimeEngine](../app/src/main/java/com/kingzcheung/xime/rime/RimeEngine.kt) 把可空字符串转为标准 UTF-8 字节数组。[JNI 入口](../app/src/main/jni/librime_jni/rime_jni.cc) 的 `RankPreceding` 用 `GetByteArrayRegion` 读取，空数组和超过 32 字节的输入按空前文处理。上限来自 8 个码点每个最多 4 字节，也避免了 JNI 修改版 UTF-8 对补充平面字符的编码差异。

每次逐键调用、编码重建或九键刷新各创建一个 `PinyinRankScope`。作用域保存线程局部的旧状态，写入本次前文并清空语法指针与纠错回调，退出时恢复前值。这样嵌套调用也不会污染外层。异步任务必须在触发实际查询的线程上建立作用域。

## 4. 候选窗口与评分规则

[ScriptTranslator::Query](../app/src/main/jni/librime-overlay/src/rime/gear/script_translator.cc) 先执行已有的词典、用户库和纠错查询，再包装 `DistinctTranslation`。新逻辑要求作用域已启用、有前文、`Poet` 提供 grammar、命名空间为 `translator`、输入段覆盖整串且编码光标在末尾。条件不足时沿用原来的 `ContextualWeighted` 或去重流。

普通方案符合条件时直接返回 [PinyinRankTranslation](../app/src/main/jni/librime-overlay/src/rime/gear/pinyin_rank_translation.h)，避免再叠加一次原有上下文建议。它最多缓存前 **12** 个候选对象，输出缓存后从已前移的原始候选流继续读取。九键在这里仅登记 grammar 和纠错回调，等待过滤器取得合并流。

### 哪些候选可以移动

1. 原生对象可转换为 `Phrase`，类型恰为 `phrase`，`commit_count == 0`。
2. 精确匹配，覆盖 `[0, end)`，且 `quality_len >= end`，未被纠错器标记。
3. 文本非空、UTF-8 合法，每个码点均在 `U+3400` 到 `U+9FFF`，码点数等于 `phrase->code().size()`。这是实现使用的数值范围，不涵盖所有汉字扩展区。

不满足资格的对象固定在原位，形成不可跨越的屏障。用户词、非完整匹配和纠错结果因此得到保护。非有限先验或边界分也会切断可排序区间。

### 怎么比较相邻候选

[PinyinRankOrder](../app/src/main/jni/librime-overlay/src/rime/gear/pinyin_rank.h) 对每段连续可移动且分数有限的候选单独做受限插入排序。

```text
prior    = Phrase::weight()
boundary = Grammar::Query(preceding, text, false)
floor    = 当前连续可移动区间内最小的 boundary
score    = prior + 0.35 × clamp(boundary - floor, 0, 6)
```

增量最多为 2.1。待移动项每越过一个前邻，必须同时满足 `score` 高出 **大于 0.30**、`boundary` 高出 **大于 0.5**。等于阈值时不交换。每个新插入的候选最多向前移动三位，后续候选仍可能把它向后挤。

举例，区间只有甲、乙两词。甲的先验为 0、边界分为 −12，乙的先验为 −0.4、边界分为 −9。得分分别为 0 和 0.65，乙可升到甲之前。若中间有一条已学习词，两项分属不同区间，不能交换。数值为算法示例，与回放样本的真实权重无关。

## 5. 九键选择与学习

[T9Filter::Apply](../app/src/main/jni/librime-t9/src/t9_filter.cc) 在合并翻译结果后、构造 `T9Translation` 前处理全数字输入。要求原单字提权已启用、语法与纠错回调存在、光标位于尾部。窗口为 `min(5, promote_after)`，小于 2 时跳过。左选拼音或手动分隔后编码含字母或撇号，也会退出该路径。

**九键额外检查重复文本。** 窗口中若有两个同文候选，整窗保留原序，防止后续去重选错代表。普通方案已在翻译器去重，不启用这项整窗回退。下游单字提权、合并与显示过滤仍可改变最终页中第五位之后的顺序。例如 `5468426` 的日期候选从第 2 位移至第 10 位。

确认右选时，[T9Processor](../app/src/main/jni/librime-t9/src/t9_processor.cc) 使用实际候选、注释和音节码消费数字。部分选取暂存分段，完整选取后才按原资格调用 `t9Memorize`，随后清组合并触发界面复位。捕获完整时按确认段学习，捕获不完整时保留原解析回退。撤销未落库的分段不应写入删除墓碑。重排本身不代表一次选择，也不会写词频。

### 为什么要修复共享用户词库缓存

九键直写和翻译器读取可能使用不同的 `UserDictionary` 实例。旧索引仅知道自身是否有效，另一个实例写入后仍可能命中旧数据。反向学习五个词时，只有最先学的词升至首位，说明问题随写入顺序变化。

[共享 Db](../app/src/main/jni/librime-overlay/src/rime/dict/db.h) 增加原子版本号。[UserDictionary](../app/src/main/jni/librime-overlay/src/rime/dict/user_dictionary.cc) 的 `UpdateEntry` 写入成功、事务提交成功或回滚成功时递增版本。`EnsureKeyIndex` 仅在本地索引有效且版本相同的情况下复用缓存，否则重建。空库不标有效，超过 50,000 条时仍回退到原数据库查询。删除使用负计数标记，复活与衰减遵循既有规则。

该修复独立于前文开关。关闭重排不撤销用户主动学习的词，也不恢复旧缓存问题。共享版本号作用于同一个 `Db` 对象，不能据此推断跨进程或跨设备同步。

## 6. 如何复验和排查

在仓库根目录执行以下只读校验。第一条校验样本配对，安装 `pypinyin` 时还会核验读音。第二条比较覆盖层清单与分发副本。

```bash
python -B scripts/test/candidate_quality/check_context.py
python -B scripts/test/candidate_quality/verify_overlay.py
```

按[回放说明](../scripts/test/candidate_quality/README.md) 用匹配 ABI 的 Debug APK 建立全新的测试数据目录。`stage.py` 与 `build_probes.py` 默认使用 x86_64，测试 arm64 时两条命令都要加 `--abi arm64-v8a`。不要使用真实用户目录。

| 要验证的行为 | 操作与判据 |
| --- | --- |
| 手动关闭的兼容性 | 使用同一版词库、模型与 720 行旧输入集，在改动前和关闭实验时逐行比较方案、编码、目标及候选次序，排除计时列。仓内 `before.tsv` 和 `after.tsv` 是上一次召回改动的对照，不能直接当成本次开关对照。 |
| 前文效果 | 从 [context.tsv](../scripts/test/candidate_quality/context.tsv) 剔除 `learned_word`，分别以 `context_probe <绝对隔离目录> 0` 和 `1` 读取其余 110 行。检查目标首选、前五、前二十含重复次数的文本集合，以及原本正确的首选是否退化。 |
| 选词与学习 | `pinyin_rank_checks` 和 `t9_pinyin_rank_checks` 验证排序窗口与对象身份。`native_checks` 会写库，检查数字消费、删词复活、事务和衰减。分方案将学习组在独立新库正序、逆序各跑一次。 |
| 设备入口 | [仪器测试](../app/src/androidTest/java/com/kingzcheung/xime/rerank) 仅在包名后缀 `.rankqa` 下运行。准备已部署的 `files/rime`。`PinyinRankScreenTest` 操作开关，`PinyinRankDeviceTest` 直接驱动 JNI，`PinyinRankServiceTest` 还要求临时选中隔离 IME 并关闭调试覆盖。执行后恢复原 IME 和启用列表。跳过的用例不计入通过。 |

**按症状定位。**

- 开启后仍为“时间”。先确认语法模型已部署、所在方案受支持、非九键个人重排未生效、光标在末尾，再用空用户库排除已学习词保护。没有足够分差时保留原序是预期行为。
- 测试传入前文有效，实际键入无效。检查编辑器资格、选区、旧快照失效以及实际触发组合的 JNI 入口。不要把真实前文写进日志。
- 九键显示正常但选取异常。用真实注释检查右选后剩余数字和分段记录，检查去重代表是否变化。只比较文本集合无法验证消费行为。
- 学习只对第一词有效。比较正序和逆序的新库结果，确认读写实例共享 `Db`，并检查写入、提交与撤销是否使索引版本变化。

## 7. 构建、分发和回退

[Rime.cmake](../app/src/main/jni/cmake/Rime.cmake) 在编译前加载[覆盖层](../app/src/main/jni/librime-overlay/README.md)。主仓维护完整文件副本、校验清单、两个新增排序头文件、T9 过滤器与 JNI。构建会在 librime 检出目录内生成覆盖副本和插件链接。不要把这些文件重复提交到子模块。真正更新子模块基线时先发布可达的子模块提交，再更新主仓指针并验证全新检出。

需要暂停实验时，关闭设置项，Debug 环境同时检查全局覆盖，结束当前组合后重试。无需清空用户词库。若修改原生接口或排序条件，应同步核对三条 JNI 入口、四种 ABI 的 Debug 构建、候选身份以及已学词保护。

本阶段结果与尚未覆盖的真机触屏、密码框和宿主禁止个性化学习场景见[验证报告](pinyin-rank-phase1.md)。
