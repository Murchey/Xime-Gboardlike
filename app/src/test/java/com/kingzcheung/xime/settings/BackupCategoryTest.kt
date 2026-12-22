package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupCategoryTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private fun zipOfText(entries: Map<String, String>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, value) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun `category filters keep only matching rime entries`() {
        val dict = listOf("rime_ice.dict.yaml", "custom_phrase.txt", "imported/讯飞.txt", "sync/id/rime_ice.userdb.txt")
        dict.forEach { assertTrue("词库应含 $it", BackupCategory.DICTIONARY.includesRimePath(it)) }
        assertFalse(BackupCategory.DICTIONARY.includesRimePath("rime_ice.schema.yaml"))
        assertFalse(BackupCategory.DICTIONARY.includesRimePath("rime_ice.gram"))

        assertTrue(BackupCategory.SETTINGS.includesRimePath("double_pinyin_flypy.custom.yaml"))
        assertTrue(BackupCategory.SETTINGS.includesRimePath("themes/bg.jpg"))
        assertTrue(BackupCategory.SETTINGS.includesRimePath("fonts/custom.ttf"))
        assertFalse(BackupCategory.SETTINGS.includesRimePath("rime_ice.schema.yaml"))
        assertFalse(BackupCategory.SETTINGS.includesRimePath("rime_ice.dict.yaml"))

        assertTrue(BackupCategory.MODELS.includesRimePath("rime_ice.gram"))
        assertFalse(BackupCategory.MODELS.includesRimePath("rime_ice.dict.yaml"))

        assertTrue(BackupCategory.PLUGINS_LAYOUTS.includesRimePath("rime_ice.schema.yaml"))
        assertTrue(BackupCategory.PLUGINS_LAYOUTS.includesRimePath("opencc/ts.txt"))
        assertTrue(BackupCategory.PLUGINS_LAYOUTS.includesRimePath("lua/t9.lua"))
        assertTrue(BackupCategory.PLUGINS_LAYOUTS.includesRimePath("default.custom.yaml"))
        assertFalse(BackupCategory.PLUGINS_LAYOUTS.includesRimePath("rime_ice.gram"))

        listOf("rime_ice.dict.yaml", "x.custom.yaml", "rime_ice.gram", "rime_ice.schema.yaml").forEach {
            assertTrue("全量应含 $it", BackupCategory.FULL.includesRimePath(it))
        }
    }

    @Test
    fun `category filters keep only matching metadata entries`() {
        val meta = "_xime_backup/"
        assertTrue(BackupCategory.SETTINGS.includesMetaEntry(meta + "settings.json"))
        assertTrue(BackupCategory.SETTINGS.includesMetaEntry(meta + "prefs/font_settings.json"))
        assertTrue(BackupCategory.SETTINGS.includesMetaEntry(meta + "prefs/personal_ngram_prefs.json"))
        assertTrue(BackupCategory.SETTINGS.includesMetaEntry(meta + "files/themes/custom_color_schemes.json"))
        assertFalse(BackupCategory.SETTINGS.includesMetaEntry(meta + "plugins.json"))

        assertTrue(BackupCategory.MODELS.includesMetaEntry(meta + "files/models/asr/weight.bin"))
        assertTrue(BackupCategory.MODELS.includesMetaEntry(meta + "files/custom_prediction_models.json"))
        assertTrue(BackupCategory.MODELS.includesMetaEntry(meta + "files/personal-ngram/model.json"))
        assertTrue(BackupCategory.MODELS.includesMetaEntry(meta + "prefs/gram_model.json"))
        assertTrue(BackupCategory.MODELS.includesMetaEntry(meta + "prefs/personal_ngram_prefs.json"))
        assertFalse(BackupCategory.MODELS.includesMetaEntry(meta + "settings.json"))
        assertFalse(BackupCategory.MODELS.includesMetaEntry(meta + "typing_stats.txt"))

        assertTrue(BackupCategory.PLUGINS_LAYOUTS.includesMetaEntry(meta + "plugins.json"))
        assertTrue(BackupCategory.PLUGINS_LAYOUTS.includesMetaEntry(meta + "plugins/demo/main.js"))
        assertTrue(BackupCategory.PLUGINS_LAYOUTS.includesMetaEntry(meta + "schemas/manifests/demo.json"))
        assertTrue(BackupCategory.PLUGINS_LAYOUTS.includesMetaEntry(meta + "plugin_configs/demo.json"))
        assertFalse(BackupCategory.PLUGINS_LAYOUTS.includesMetaEntry(meta + "files/models/asr/weight.bin"))

        assertTrue(BackupCategory.FULL.includesMetaEntry(meta + "typing_stats.txt"))
        assertTrue(BackupCategory.FULL.includesMetaEntry(meta + "files/personal-ngram/model.json"))
        assertTrue(BackupCategory.FULL.includesMetaEntry(meta + "prefs/personal_ngram_prefs.json"))
    }

    @Test
    fun `model file paths must stay inside models dir`() {
        assertTrue(BackupManager.isRestorableFilesEntry("models/asr/weight.bin"))
        assertTrue(BackupManager.isRestorableFilesEntry("models/prediction/vocab.json"))
        assertTrue(BackupManager.isRestorableFilesEntry("personal-ngram/model.json"))
        assertFalse(BackupManager.isRestorableFilesEntry("personal-ngram/../evil.json"))
        assertFalse(BackupManager.isRestorableFilesEntry("models/../evil.bin"))
        assertFalse(BackupManager.isRestorableFilesEntry("models/"))
        assertFalse(BackupManager.isRestorableFilesEntry("models/a/../../evil.bin"))
        assertTrue(RimeExportManager.isSafeRelativePath("asr/weight.bin"))
        assertFalse(RimeExportManager.isSafeRelativePath("../evil.bin"))
    }

    @Test
    fun `settings restore ignores other categories`() {
        val filesDir = tempDir.newFolder("settings-files")
        val prefs = mutableMapOf<String, String>()
        val bytes = zipOfText(
            mapOf(
                "default.custom.yaml" to "patch:",
                "rime_ice.dict.yaml" to "dict:",
                "_xime_backup/settings.json" to "{}",
                "_xime_backup/plugins.json" to "{}",
                "_xime_backup/scope.txt" to "settings",
                "_xime_backup/files/themes/custom_color_schemes.json" to "theme",
                "_xime_backup/files/models/demo/weight.bin" to "model",
            )
        )
        val outcome = BackupManager.restoreArchiveOutcome(
            filesDir, { name, json -> prefs[name] = json.toString(Charsets.UTF_8) }, bytes, BackupCategory.SETTINGS
        ).getOrThrow()

        assertEquals(setOf("kime_settings"), prefs.keys)
        assertEquals("patch:", File(filesDir, "rime/default.custom.yaml").readText())
        assertTrue(File(filesDir, "themes/custom_color_schemes.json").isFile)
        assertFalse(File(filesDir, "rime/rime_ice.dict.yaml").exists())
        assertFalse(File(filesDir, "plugins.json").exists())
        assertFalse(File(filesDir, "models/demo/weight.bin").exists())
        assertEquals(3, outcome.entryCount)
    }

    @Test
    fun `model restore lands model files without touching settings`() {
        val filesDir = tempDir.newFolder("models-files")
        val prefs = mutableMapOf<String, String>()
        val personalModel = """{"version":1,"sentences":1,"chars":2,"trainedAt":1,"uni":{"你":1,"好":1,"<s>":2,"</s>":1},"bi":{},"tri":{}}"""
        val bytes = zipOfText(
            mapOf(
                "rime_ice.gram" to "gram",
                "default.custom.yaml" to "patch:",
                "_xime_backup/settings.json" to "{}",
                "_xime_backup/prefs/gram_model.json" to "{\"language\":{\"t\":\"s\",\"v\":\"XimeGboard\"}}",
                "_xime_backup/prefs/personal_ngram_prefs.json" to "{\"rerank_enabled\":{\"t\":\"b\",\"v\":true}}",
                "_xime_backup/files/models/demo/weight.bin" to "model",
                "_xime_backup/files/custom_prediction_models.json" to "[]",
                "_xime_backup/files/personal-ngram/model.json" to personalModel,
                "_xime_backup/scope.txt" to "models",
            )
        )
        val outcome = BackupManager.restoreArchiveOutcome(
            filesDir, { name, json -> prefs[name] = json.toString(Charsets.UTF_8) }, bytes, BackupCategory.MODELS
        ).getOrThrow()

        assertTrue(File(filesDir, "rime/rime_ice.gram").isFile)
        assertTrue(File(filesDir, "models/demo/weight.bin").isFile)
        assertTrue(File(filesDir, "custom_prediction_models.json").isFile)
        assertEquals(personalModel, File(filesDir, "personal-ngram/model.json").readText())
        assertEquals(setOf("gram_model", "personal_ngram_prefs"), prefs.keys)
        assertFalse(File(filesDir, "rime/default.custom.yaml").exists())
        assertEquals(6, outcome.entryCount)
    }

    @Test
    fun `dictionary restore lands snapshots and dictionaries`() {
        val filesDir = tempDir.newFolder("dict-files")
        val bytes = zipOfText(
            mapOf(
                "rime_ice.dict.yaml" to "dict:",
                "custom_phrase.txt" to "phrase",
                "default.custom.yaml" to "patch:",
                "sync/id/rime_ice.userdb.txt" to "snapshot",
                "_xime_backup/settings.json" to "{}",
                "_xime_backup/scope.txt" to "dictionary",
            )
        )
        val prefs = mutableMapOf<String, String>()
        val outcome = BackupManager.restoreArchiveOutcome(
            filesDir, { name, json -> prefs[name] = json.toString(Charsets.UTF_8) }, bytes, BackupCategory.DICTIONARY
        ).getOrThrow()

        assertTrue(File(filesDir, "rime/rime_ice.dict.yaml").isFile)
        assertTrue(File(filesDir, "rime/custom_phrase.txt").isFile)
        assertTrue(File(filesDir, "rime/sync/id/rime_ice.userdb.txt").isFile)
        assertEquals(1, outcome.dictSnapshotCount)
        assertFalse(File(filesDir, "rime/default.custom.yaml").exists())
        assertTrue(prefs.isEmpty())
        assertEquals(3, outcome.entryCount)
    }

    @Test
    fun `plugin and layout restore keeps plugin packages and schemas`() {
        val filesDir = tempDir.newFolder("plugin-files")
        val bytes = zipOfText(
            mapOf(
                "rime_ice.schema.yaml" to "schema:",
                "opencc/ts.txt" to "opencc",
                "default.custom.yaml" to "patch:",
                "_xime_backup/plugins.json" to "{}",
                "_xime_backup/plugins/demo/main.js" to "plugin",
                "_xime_backup/schemas/manifests/demo.json" to "{}",
                "_xime_backup/settings.json" to "{}",
                "_xime_backup/scope.txt" to "plugins_layouts",
            )
        )
        val outcome = BackupManager.restoreArchiveOutcome(
            filesDir, { _, _ -> }, bytes, BackupCategory.PLUGINS_LAYOUTS
        ).getOrThrow()

        assertTrue(File(filesDir, "rime/rime_ice.schema.yaml").isFile)
        assertTrue(File(filesDir, "rime/opencc/ts.txt").isFile)
        assertTrue(File(filesDir, "plugins.json").isFile)
        assertTrue(File(filesDir, "plugins/demo/main.js").isFile)
        assertTrue(File(filesDir, ".manifests/demo.json").isFile)
        assertFalse(File(filesDir, "rime/settings.json").exists())
        assertEquals(6, outcome.entryCount)
    }

    @Test
    fun `category backup file names carry category prefix`() {
        val date = "2026-12-18"
        assertEquals("Xime完整备份-${date}.zip", RimeExportManager.backupFileName("", date))
        assertTrue(RimeExportManager.backupFileName("Pixel 7", date, BackupCategory.SETTINGS).startsWith("Xime设置备份-"))
        assertTrue(RimeExportManager.backupFileName("Pixel 7", date, BackupCategory.MODELS).startsWith("Xime模型备份-"))
        assertTrue(RimeExportManager.backupFileName("Pixel 7", date, BackupCategory.PLUGINS_LAYOUTS).startsWith("Xime插件与布局备份-"))
    }
}
