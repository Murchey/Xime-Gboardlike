package com.kingzcheung.xime.settings

import android.content.Context
import com.kingzcheung.xime.rime.RimeConfigHelper
import java.io.File

/**
 * 五笔连打：开启时给五笔方案打开 Rime 句子组合模式，让连续输入的多码能直接
 * 拼出词组/整句候选；关闭时移除补丁，恢复方案原有的四码自动上屏行为。
 *
 * 写入 `# >>> xime:wubi-chained-input` 托管块，块外内容原样保留。
 */
object WubiChainedInputPatch {

    /**
     * 连续输入上限（按键数）。达到后由 Rime 的 auto_select 溢出逻辑自动选词，
     * 避免超长连续输入时句子词图过于庞大而卡顿。
     */
    const val MAX_INPUT_CODES = 32

    internal val BLOCK = SchemaCustomPatch.Block(
        "wubi-chained-input",
        "# >>> xime:wubi-chained-input",
        "# <<< xime:wubi-chained-input",
    )

    internal fun body(): String = buildString {
        append("  \"speller/max_code_length\": ").append(MAX_INPUT_CODES).append('\n')
        append("  \"speller/auto_select\": false\n")
        append("  \"speller/auto_select_unique_candidate\": false\n")
        append("  \"translator/enable_sentence\": true\n")
        append("  \"translator/sentence_over_completion\": true\n")
    }

    /** 对所有五笔方案写入/移除连打补丁；返回发生变化的方案数。 */
    fun syncAll(context: Context, enabled: Boolean): Int =
        syncAll(SchemaManager.getRimeDir(context), enabled)

    internal fun syncAll(rimeDir: File, enabled: Boolean): Int {
        val schemas = rimeDir.listFiles { f ->
            f.isFile && f.name.endsWith(".schema.yaml")
        }?.map { it.name.removeSuffix(".schema.yaml") } ?: return 0
        var changed = 0
        for (schemaId in schemas) {
            if (!WubiSchemas.isWubi(schemaId)) continue
            val custom = File(rimeDir, "$schemaId.custom.yaml")
            val body = if (enabled) body() else ""
            if (SchemaCustomPatch.upsert(custom, BLOCK, body)) changed++
        }
        return changed
    }

    /** 写入偏好并同步补丁，随后部署使其生效；返回部署是否成功。 */
    fun applyAndDeploy(context: Context, enabled: Boolean): Boolean {
        val appContext = context.applicationContext
        SettingsPreferences.setWubiChainedInput(appContext, enabled)
        syncAll(appContext, enabled)
        return RimeConfigHelper.deployInstalledSchema(appContext)
    }
}
