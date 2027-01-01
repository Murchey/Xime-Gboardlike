package com.kingzcheung.xime.settings

import android.content.Context

/** 地球键使用的有序方案表，English 表示内置英文模式。 */
object LanguageSwitchTable {
    const val ENGLISH_ID = "__english__"
    /** 内置纯英文方案：无论引擎 ascii_mode 为直输或候选态，都属于 English 语言位。 */
    const val ENGLISH_SCHEMA_ID = "english"
    private const val KEY = "language_key_switch_table"
    private const val KNOWN_KEY = "language_key_switch_table_known"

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
        // 已知方案快照：只把「本次新部署出现」的方案补进表，
        // 用户手动移除的条目不会在下次读取时被重新加回来。
        val known = prefs.getString(KNOWN_KEY, null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            ?.toSet()
        val base = if (stored == null) defaults(current, available)
            else normalize(stored.split('\n'), current, available)
        val synced = mergeNewlyAvailable(base, available, known)
        // 部署尚未完成（无可用方案）时不固化，避免留下只有 English 的表。
        if (available.isNotEmpty() && (stored == null || synced != base || known == null)) {
            persist(context, synced, available)
        }
        return synced
    }

    fun set(context: Context, entries: List<String>) {
        val clean = entries.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return
        persist(context, clean, availableSchemas(context).map { it.schemaId })
    }

    private fun persist(context: Context, entries: List<String>, available: List<String>) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .putString(KEY, entries.joinToString("\n"))
            .putString(KNOWN_KEY, available.joinToString("\n"))
            .apply()
    }

    internal fun defaults(current: String, available: List<String>): List<String> =
        listOfNotNull(current.takeIf { it in available } ?: available.firstOrNull(), ENGLISH_ID)

    internal fun normalize(entries: List<String>, current: String, available: List<String>): List<String> =
        entries.filter { it == ENGLISH_ID || it in available }.distinct()
            .ifEmpty { defaults(current, available) }

    /**
     * 将本次新部署出现的方案插到 English 之前（无 English 则加到末尾）。
     *
     * [known] 为 null 表示首次记录快照：此时不补任何方案，
     * 避免升级后把用户过去手动移除的方案一次性加回来。
     */
    internal fun mergeNewlyAvailable(
        entries: List<String>,
        available: List<String>,
        known: Set<String>?,
    ): List<String> {
        if (known == null) return entries
        val newly = available.filter { it !in known && it !in entries }
        if (newly.isEmpty()) return entries
        val englishIndex = entries.indexOf(ENGLISH_ID)
        return if (englishIndex >= 0) {
            entries.toMutableList().apply { addAll(englishIndex, newly) }
        } else {
            entries + newly
        }
    }

    internal fun next(entries: List<String>, currentSchema: String, ascii: Boolean): String? {
        if (entries.isEmpty()) return null
        val isEnglish = ascii || currentSchema == ENGLISH_SCHEMA_ID
        val current = if (isEnglish) ENGLISH_ID else currentSchema
        return entries[(entries.indexOf(current) + 1) % entries.size]
    }
}
