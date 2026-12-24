OpenCC runtime data for librime's simplifier（简繁转换）
==================================================

librime 在 `<rime user_data_dir>/opencc/` 下按 `opencc_config` 的文件名查找这些文件
（源码见 `app/src/main/jni/librime/src/rime/gear/simplifier.cc`）。缺失时简繁转换
不生效，日志表现为 `opencc config not found: ...json`。

本目录内置三个地区字形配置，随方案一起分发/导出/备份：
- `s2hk.json`：香港标准，引用 HKVariants / HKVariantsPhrases。
- `s2tw.json`：台湾标准，引用官方 TWVariants / TWVariantsPhrases 文本词典（type: text）。
- `s2mo.json`：澳门标准，以香港标准为底，再用 `MOVariants.txt` 校正澳门字形表采用的「兌/悅/閱/稅/脫/說/銳/蛻」等字形。

运行时由 `RimeConfigHelper.ensureOpenccAssets()` 复制到 `filesDir/rime/opencc/`
（只补缺失，不覆盖用户或方案包自带的数据）。

数据来源：https://github.com/BYVoid/OpenCC （Apache License 2.0，见 LICENSE），
版本 1.4.2。`.ocd2` 文件头为 `OPENCC_MARISA_0.2.5`；`s2tw.json` 的两个小词典保留
为 UTF-8 纯文本（OpenCC 支持 `type: text`），避免额外打包体积。
