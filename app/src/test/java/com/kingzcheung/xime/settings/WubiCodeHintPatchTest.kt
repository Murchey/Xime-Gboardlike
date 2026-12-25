package com.kingzcheung.xime.settings

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WubiCodeHintPatchTest {

    @Test
    fun `五笔方案写入完整编码滤镜块`() {
        val dir = Files.createTempDirectory("wubi-hint").toFile()
        try {
            File(dir, "wubi86.schema.yaml").writeText(
                "schema:\n  schema_id: wubi86\n\ntranslator:\n  dictionary: wubi86\n"
            )
            assertTrue(WubiCodeHintPatch.ensure(dir.absolutePath, "wubi86"))
            val custom = File(dir, "wubi86.custom.yaml").readText()
            assertTrue(custom.contains("reverse_lookup_filter@wubi_code_hint"))
            assertTrue(custom.contains("dictionary: wubi86"))
            assertTrue(custom.contains("overwrite_comment: true"))
            // 幂等：再次调用不重复写块
            assertFalse(WubiCodeHintPatch.ensure(dir.absolutePath, "wubi86"))
            assertEquals(1, Regex("# >>> xime:wubi-code-hint").findAll(custom).count())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `crlf 方案也能解析词典且非五笔跳过`() {
        val dir = Files.createTempDirectory("wubi-hint").toFile()
        try {
            File(dir, "wubi86.schema.yaml").writeText(
                "translator:\r\n  dictionary: wubi86\r\n"
            )
            assertTrue(WubiCodeHintPatch.ensure(dir.absolutePath, "wubi86"))
            assertTrue(File(dir, "wubi86.custom.yaml").readText().contains("dictionary: wubi86"))
            assertFalse(WubiCodeHintPatch.ensure(dir.absolutePath, "rime_ice"))
            assertFalse(File(dir, "rime_ice.custom.yaml").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
