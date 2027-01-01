# librime 覆盖层（fork 侧持久化 native 补丁）

本目录把 Xime 上游近期几项 native 改动固化到父仓库，避免依赖「未提交的子模块改动」。
子模块是独立仓库：本地改了不会随父仓库分发，CI 还会按 SHA 重新拉取，改动会被覆盖。

## 内容

| 补丁 | 对应上游 | 作用 |
| --- | --- | --- |
| `patches/0001-userdb-repair-only-on-corruption.patch` | `51061e75`（rime/librime，stormeyes） | 只有 `status.IsCorruption()` 才允许 `RepairDB`。此前 LOCK 被别的实例占用也会被当损坏去修复，会把活着的写入方日志归档进 `lost/`。 |
| `patches/0002-t9-userdict-query-perf.patch` | `44826831`（ximeiorg/librime） | T9 增量合成的大词库卡顿：DFS 按图可达距离整枝剪枝、增量阶段跳过不可能产出新桶的起点、userdb 键值内存镜像（上限 5 万条）、去掉热路径 DLOG。 |
| `patches/0003-dict-entry-iterator-heap.patch` | `829c13a5` 中的堆式迭代那部分（`a104ec6c` 的 Iteration O(log n)） | `DictEntryIterator` 用 `make_heap/pop_heap/push_heap` 取代每次 `partial_sort`，大批量补全候选由 O(n²) 降为 O(log n)/条；`Skip()` 会失效堆序与缓存。 |

`src/**` 保存当前分发的完整文件副本，`manifest.sha256` 记录基线与目标哈希。`patches/` 保留早期上游补丁以便审阅，不能单独代表后续所有修改。本轮新增前文排序与共享用户库缓存失效处理后，部分旧补丁的输出不再等于目标哈希，CMake 会核验并回退到完整副本。`poet.h` 仅以完整副本提供 grammar 访问器，两个新增排序头文件由主仓 include 路径提供。链路说明见[技术归档](../../../../../docs/pinyin-rerank-input-chain.md)。

## 机制

`app/src/main/jni/cmake/Rime.cmake` 在 `add_subdirectory(librime)` 之前 `include(LibrimeOverlay)`，
由 `cmake/LibrimeOverlay.cmake` 逐行比对 `manifest.sha256`：

- 当前文件哈希 == 改后 hash → 已应用，跳过（幂等，多次 configure 无副作用）
- 当前文件哈希等于基线或代码明确列出的旧版覆盖层哈希时，先尝试旧补丁。输出哈希不匹配或补丁失败时，复制 `src/` 完整副本并再次核验。
- 当前文件哈希既不是基线、目标，也不在允许升级的旧版哈希集合内时，以 `FATAL_ERROR` 停止。先审阅差异并更新清单，不覆盖未知本地修改。

## 基线

fork 子模块 `https://github.com/Murchey/librime.git`，分支 `xime-privacy`，提交 `c1832503`
（`1141816` UnwrapGenuineProtocol 判空修复 + `c183250` 用户词库学习运行时开关）。
这两项 fork 功能保持。覆盖层涉及词典、用户库、`script_translator` 与 `poet.h`，`gear/memory.*` 未修改。构建应用的副本由父仓提交，不重复提交到 librime 子模块。

## 子模块升级时

1. 在独立的干净检出中核对目标分支和基线，使用 `git -C app/src/main/jni/librime` 操作子模块，避免切换父仓分支。
2. 按清单逐个审阅上游变化、历史补丁和完整副本之间的差异，保留本地重排与缓存修复。仅能套用历史补丁并不代表已完成升级。
3. 按 LF 归一化计算新基线和目标副本的 SHA-256，更新 `manifest.sha256`，包括 `poet.h`。新增排序头文件由父仓直接编译，不计入子模块覆盖清单。
4. 在仓库根目录运行 `python -B scripts/test/candidate_quality/verify_overlay.py` 核对目标副本，再从未应用覆盖层的新基线构建，确认首次应用与重复配置都通过。
