package com.kingzcheung.xime.rime

import android.content.Context
import com.kingzcheung.xime.settings.BuiltinPackages
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import java.io.File

/** 将用户的繁体地区选择应用到方案补丁：内置方案始终适配，第三方仅在强制替换开启时写入。 */
object TraditionalVariantManager {
    private const val TAG = "TraditionalVariantManager"

    fun openccConfig(context: Context): String = when (SettingsPreferences.getTraditionalVariant(context)) {
        SettingsPreferences.TRADITIONAL_VARIANT_TW -> "s2tw.json"
        SettingsPreferences.TRADITIONAL_VARIANT_MO -> "s2mo.json"
        else -> "s2hk.json"
    }

    fun syncAll(context: Context): Int {
        val rimeDir = SchemaManager.getRimeDir(context)
        val enabled = runCatching { SchemaManager.getEnabledSchemas(context) }.getOrDefault(emptyList())
        var changed = 0
        for (schemaId in enabled) {
            if (syncSchema(context, schemaId, rimeDir)) changed++
        }
        if (changed > 0) FileLogger.i(TAG, "updated traditional variant patches on $changed schema(s)")
        return changed
    }

    @Synchronized
    fun syncSchema(context: Context, schemaId: String, rimeDir: File = SchemaManager.getRimeDir(context)): Boolean {
        val schemaFile = File(rimeDir, "$schemaId.schema.yaml")
        val source = runCatching { schemaFile.readText(Charsets.UTF_8) }.getOrNull() ?: return false
        val keys = TraditionalVariantPatch.targetKeys(source)
        val custom = File(rimeDir, "$schemaId.custom.yaml")
        val existing = if (custom.isFile) runCatching { custom.readText(Charsets.UTF_8) }.getOrNull() else null
        val builtin = BuiltinPackages.isBuiltinSchema(schemaId)
        val force = builtin || SettingsPreferences.isTraditionalForceReplaceEnabled(context)
        val updated = if (force && keys.isNotEmpty()) {
            TraditionalVariantPatch.apply(existing, keys, openccConfig(context))
        } else {
            TraditionalVariantPatch.restore(existing)
        }
        if (updated == existing) return false
        return runCatching {
            if (updated.isNullOrBlank()) {
                if (custom.exists()) custom.delete()
            } else {
                custom.parentFile?.mkdirs()
                custom.writeText(updated, Charsets.UTF_8)
            }
            true
        }.getOrElse {
            FileLogger.w(TAG, "failed to update ${custom.name}: ${it.message}")
            false
        }
    }
}
