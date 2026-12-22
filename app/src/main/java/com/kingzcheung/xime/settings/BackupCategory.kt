package com.kingzcheung.xime.settings

/** 本地备份的分类范围；全量沿用完整备份格式。 */
enum class BackupCategory(val id: String) {
    DICTIONARY("dictionary"),
    SETTINGS("settings"),
    MODELS("models"),
    PLUGINS_LAYOUTS("plugins_layouts"),
    FULL("full"),
}

private val modelPrefs = setOf(
    "prefs/gram_model.json",
    "prefs/prediction_source_prefs.json",
    "prefs/asr_model.json",
    "prefs/personal_ngram_prefs.json",
)

/** rime 目录下的条目是否属于该分类（路径已由 includeRimeEntry 过滤）。 */
internal fun BackupCategory.includesRimePath(rawPath: String): Boolean {
    if (this == BackupCategory.FULL) return true
    val path = rawPath.replace('\\', '/')
    return when (this) {
        BackupCategory.DICTIONARY ->
            path.endsWith(".dict.yaml") ||
                path == "custom_phrase.txt" ||
                path == "imported_dicts.txt" ||
                path.startsWith("imported/") ||
                path.endsWith(".userdb.txt")
        BackupCategory.SETTINGS ->
            (path.endsWith(".yaml") && !path.endsWith(".schema.yaml") && !path.endsWith(".dict.yaml")) ||
                path.startsWith("themes/") || path.startsWith("fonts/")
        BackupCategory.MODELS -> path.endsWith(".gram")
        BackupCategory.PLUGINS_LAYOUTS ->
            path.endsWith(".schema.yaml") ||
                path.endsWith(".dict.yaml") ||
                path.startsWith("opencc/") ||
                path.startsWith("lua/") ||
                path == "default.custom.yaml" ||
                path == "xime.custom.yaml"
        BackupCategory.FULL -> true
    }
}

/** `_xime_backup/` 元数据条目是否属于该分类。 */
internal fun BackupCategory.includesMetaEntry(entryName: String): Boolean {
    if (this == BackupCategory.FULL) return true
    val rel = entryName.removePrefix(BackupManager.META_PREFIX)
    return when (this) {
        BackupCategory.DICTIONARY -> false
        BackupCategory.SETTINGS ->
            rel == "settings.json" ||
                rel.startsWith("prefs/") ||
                rel.startsWith("files/themes/")
        BackupCategory.MODELS ->
            rel == "files/custom_prediction_models.json" ||
                rel == "files/personal-ngram/model.json" ||
                rel.startsWith("files/models/") ||
                rel in modelPrefs
        BackupCategory.PLUGINS_LAYOUTS ->
            rel == "plugins.json" ||
                rel == "plugins.xml" ||
                rel.startsWith("plugins/") ||
                rel.startsWith("plugin_configs/") ||
                rel == "schemas/registry.json" ||
                rel.startsWith("schemas/manifests/") ||
                rel.startsWith("prefs/plugin_cfg_")
        BackupCategory.FULL -> true
    }
}
