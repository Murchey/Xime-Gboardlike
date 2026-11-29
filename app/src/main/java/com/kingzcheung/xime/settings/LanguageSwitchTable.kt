package com.kingzcheung.xime.settings

import android.content.Context

/** 地球键使用的有序方案表，English 表示内置英文模式。 */
object LanguageSwitchTable {
    const val ENGLISH_ID = "__english__"
    private const val KEY = "language_key_switch_table"

    fun availableSchemas(context: Context): List<SchemaMeta> {
        val enabled = SchemaManager.getEnabledSchemas(context).toSet()
        return SchemaManager.discoverSchemas(context).filter {
            it.schemaId in enabled && SchemaManager.isSchemaCompiled(context, it.schemaId)
        }
    }

    fun get(context: Context): List<String> {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val available = availableSchemas(context).map { it.schemaId }
        val current = SettingsPreferences.getCurrentSchema(context)
        val stored = prefs.getString(KEY, null)
        if (stored == null) {
            val initial = defaults(current, available)
            // 部署尚未完成时不要把仅 English 的临时结果持久化，避免后续永远缺少方案。
            if (available.isNotEmpty()) set(context, initial)
            return initial
        }
        return normalize(stored.split('\n'), current, available)
    }

    fun set(context: Context, entries: List<String>) {
        val clean = entries.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return
        SettingsPreferences.getPrefsPublic(context).edit()
            .putString(KEY, clean.joinToString("\n"))
            .apply()
    }

    internal fun defaults(current: String, available: List<String>): List<String> =
        listOfNotNull(current.takeIf { it in available } ?: available.firstOrNull(), ENGLISH_ID)

    internal fun normalize(entries: List<String>, current: String, available: List<String>): List<String> =
        entries.filter { it == ENGLISH_ID || it in available }.distinct()
            .ifEmpty { defaults(current, available) }

    internal fun next(entries: List<String>, currentSchema: String, ascii: Boolean): String? {
        if (entries.isEmpty()) return null
        val current = if (ascii) ENGLISH_ID else currentSchema
        return entries[(entries.indexOf(current) + 1) % entries.size]
    }
}
