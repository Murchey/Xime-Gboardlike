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
