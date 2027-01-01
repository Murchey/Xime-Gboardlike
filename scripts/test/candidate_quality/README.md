# 候选质量回放

在项目根目录用 Python 3.10+ 直接复算已保存的修改前后快照：

```powershell
python -B scripts/test/candidate_quality/analyze.py scripts/test/candidate_quality/before.tsv scripts/test/candidate_quality/after.tsv
```

每个快照 720 行，依次为方案、键串、目标文本、整串耗时（微秒）、最多 20 个候选，制表符分隔。按 cases.tsv 行序核对，不按键串去重。基线含此前已做的共享词库和多音/错音表。仅使用人工样本，不是线上准确率。

## 重新生成新版快照

需已完成 assembleDebug、项目 NDK 编译数据库及唯一的 x86_64 测试模拟器。只用新建的本机输出目录和空的模拟器临时目录；不要用真实用户目录。默认给两方案注入内置 gram 和上下文建议，仅全拼额外开启纠错。可在 stage.py 后追加 --no-gram 单独对照。

```powershell
python -B scripts/test/candidate_quality/stage.py app/build/outputs/apk/debug/XimeGboard-1.5.3-x86_64.apk build/quality/current
python -B scripts/test/candidate_quality/build_probes.py build/quality/current
adb shell "mkdir /data/local/tmp/IME_QA"
adb push build/quality/current/input.tsv /data/local/tmp/IME_QA/
adb push build/quality/current/data /data/local/tmp/IME_QA/data
adb push build/quality/current/librime_jni.so build/quality/current/probe /data/local/tmp/IME_QA/
adb shell "cd /data/local/tmp/IME_QA && chmod +x probe && LD_LIBRARY_PATH=. ./probe /data/local/tmp/IME_QA/data < input.tsv > after.tsv"
adb pull /data/local/tmp/IME_QA/after.tsv build/quality/after.tsv
python -B scripts/test/candidate_quality/analyze.py scripts/test/candidate_quality/before.tsv build/quality/after.tsv
```

## 选词和学习检查

用另一份全新数据检查去重前的候选对象顺序、真实选词、隐私开关和撤销；会写入隔离测试库，不要复用上一次的学习目录。

```powershell
adb push build/quality/current/native_checks /data/local/tmp/IME_QA/
adb push build/quality/current/data /data/local/tmp/IME_QA/learn
adb shell "cd /data/local/tmp/IME_QA && chmod +x native_checks && LD_LIBRARY_PATH=. ./native_checks /data/local/tmp/IME_QA/learn"
```

## 前文排序实验

独立开关默认开启，已保存选择继续生效。运行关闭对照时须显式关闭开关，并检查 Debug 全局覆盖。完整结果与限制见 [阶段报告](../../../docs/pinyin-rank-phase1.md)。

- `context.tsv` 是 120 行人工输入集，`check_context.py` 检查配对与读音。
- `context-off.tsv` 和 `context-on.tsv` 是小米隔离库的 110 行未学习对照，跳过 `learned_word`。前七列为方案、输入、前文、目标、组、成功学习次数和微秒，余列为候选。
- `context_probe <绝对隔离数据目录> 0|1` 从标准输入读取五列输入。学习组会写隔离库，各顺序均需新库。
- `pinyin_rank_checks`、`t9_pinyin_rank_checks` 检查原生排序窗口、候选身份及保护屏障，`native_checks` 另查选词、学习、删除和事务。
- `verify_overlay.py` 在主机核验分发覆盖层哈希。
- `stage.py` 和 `build_probes.py` 可带 `--abi arm64-v8a`，必须先构建同架构 Debug。默认 x86_64。

### 隔离仪器测试构建

在仓库根目录执行，Windows 使用 `./gradlew.bat`。该 init 脚本只为本次构建的 Debug 包添加 `.rankqa` 后缀。

```bash
./gradlew -I scripts/test/candidate_quality/rank-isolated.init.gradle -PximeAbi=x86_64 :app:assembleDebug :app:assembleDebugAndroidTest --quiet
```

仅向专用测试模拟器安装上述应用和测试包，事先核实 APK 包名与目标设备。准备独立包的 `files/rime` 与语法模型后，运行 `PinyinRankScreenTest` 和 `PinyinRankDeviceTest`。`PinyinRankServiceTest` 还要求临时选择隔离 IME，并关闭两个 Debug 重排覆盖。执行后恢复原来的默认 IME、启用列表和偏好。切回普通构建前去掉 `-I` 参数。
