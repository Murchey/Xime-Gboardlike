package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.File
import java.util.zip.ZipFile

/** 完整备份归档级验证：个人词典快照、个人微调模型/偏好与打字统计都必须进包。 */
class FullBackupArchiveTest {
    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun `full backup archive contains user dictionary snapshot personal model prefs and typing stats`() {
        val filesDir = tempDir.newFolder("files")
        val cacheDir = tempDir.newFolder("cache")
        val id = "11111111-2222-3333-4444-555555555555"
        val rimeDir = File(filesDir, "rime").apply { mkdirs() }
        val snapshot = File(rimeDir, "sync/$id/rime_ice.userdb.txt")
        snapshot.parentFile?.mkdirs()
        snapshot.writeText("# Rime user dictionary\n你\tnizai\tc=2 d=0 t=1\n")
        val model = """{"version":1,"sentences":2,"chars":10,"trainedAt":1,"uni":{"你":2,"好":1,"<s>":2,"</s>":2},"bi":{},"tri":{}}"""
        val modelFile = File(filesDir, "personal-ngram/model.json")
        modelFile.parentFile?.mkdirs()
        modelFile.writeText(model)
        val prefsByName = mapOf(
            "kime_settings" to mapOf<String, Any>("typing_stats_enabled" to true, "rime_installation_id" to id),
            "personal_ngram_prefs" to mapOf<String, Any>("rerank_enabled" to true, "user_dicts" to "[\"rime_ice\"]"),
        )
        val context = mock<Context>()
        whenever(context.applicationContext).thenReturn(context)
        whenever(context.filesDir).thenReturn(filesDir)
        whenever(context.cacheDir).thenReturn(cacheDir)
        whenever(context.getSharedPreferences(any(), any())).thenAnswer { invocation ->
            val entries = prefsByName[invocation.getArgument<String>(0)] ?: emptyMap()
            mock<SharedPreferences> {
                on { all } doReturn entries.toMutableMap()
                on { getString(eq("rime_installation_id"), anyOrNull()) } doReturn id
            }
        }

        val (_, archive) = RimeExportManager.buildArchiveToFile(context).getOrThrow()
        try {
            val entries = ZipFile(archive).use { zip ->
                zip.entries().asSequence().associate { entry ->
                    entry.name to zip.getInputStream(entry).use { it.readBytes() }
                }
            }
            assertTrue("个人词典快照应进包: ${entries.keys}", "sync/$id/rime_ice.userdb.txt" in entries)
            assertTrue("个人微调模型应进包", "_xime_backup/files/personal-ngram/model.json" in entries)
            assertTrue("个人微调偏好应进包", "_xime_backup/prefs/personal_ngram_prefs.json" in entries)
            assertTrue("打字统计应进包", "_xime_backup/typing_stats.txt" in entries)
            assertTrue(
                "备份中的个人模型应与原文件一致",
                entries.getValue("_xime_backup/files/personal-ngram/model.json").toString(Charsets.UTF_8) == model,
            )
            assertTrue(
                "备份中的统计应为有效统计文本",
                entries.getValue("_xime_backup/typing_stats.txt").toString(Charsets.UTF_8).startsWith("v=1"),
            )
            assertTrue(
                "备份应保留个人微调偏好",
                entries.getValue("_xime_backup/prefs/personal_ngram_prefs.json").toString(Charsets.UTF_8).contains("rerank_enabled"),
            )
        } finally {
            archive.delete()
        }
    }
}
