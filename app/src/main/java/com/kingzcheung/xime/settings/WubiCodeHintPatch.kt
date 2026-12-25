package com.kingzcheung.xime.settings

import com.kingzcheung.xime.rime.RimeConfigHelper
import java.io.File

/**
 * 五笔候选显示完整五笔编码。
 *
 * table_translator 的注释只给“剩余码”（如 `ypw` → `~h`），完整码候选则是空注释；
 * 这里给五笔方案挂 `reverse_lookup_filter`（反查方案自己的主词典）把注释改写为完整
 * 五笔码。写入 `# >>> xime:wubi-code-hint` 托管块，其余 custom 内容原样保留。
 */
object WubiCodeHintPatch {

    const val FILTER_ITEM = "reverse_lookup_filter@wubi_code_hint"
    private const val NAMESPACE = "wubi_code_hint"

    internal val BLOCK = SchemaCustomPatch.Block(
        "wubi-code-hint",
        "# >>> xime:wubi-code-hint",
        "# <<< xime:wubi-code-hint",
    )

    internal fun body(dictionary: String): String = buildString {
        append("  \"engine/filters/+\": [").append(FILTER_ITEM).append("]\n")
        append("  ").append(NAMESPACE).append(":\n")
        append("    dictionary: ").append(dictionary).append('\n')
        append("    overwrite_comment: true\n")
        // 一个词可能有多个码（简码+全码），只展示第一个完整码，避免 "wh whj" 这类拼接
        append("    comment_format:\n")
        append("      - \"xform/ .*//\"\n")
    }

    /** 为五笔方案写入/更新编码注释滤镜；非五笔或无主词典时跳过。 */
    fun ensure(userDataDir: String, schemaId: String): Boolean {
        if (!WubiSchemas.isWubi(schemaId)) return false
        val dir = File(userDataDir)
        val schemaFile = File(dir, "$schemaId.schema.yaml")
        if (!schemaFile.isFile) return false
        val text = runCatching { schemaFile.readText() }.getOrDefault("")
        val dictionary = RimeConfigHelper.mainTranslatorNames(text).first ?: return false
        val custom = File(dir, "$schemaId.custom.yaml")
        return SchemaCustomPatch.upsert(custom, BLOCK, body(dictionary))
    }
}
