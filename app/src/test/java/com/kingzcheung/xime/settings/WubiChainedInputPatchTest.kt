package com.kingzcheung.xime.settings

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WubiChainedInputPatchTest {

    @Test
    fun `开启时写入句子组合配置且仅作用于五笔方案`() {
        val dir = Files.createTempDirectory("wubi-chained").toFile()
        try {
            File(dir, "wubi86.schema.yaml").writeText("schema_id: wubi86\n")
            File(dir, "rime_ice.schema.yaml").writeText("schema_id: rime_ice\n")
            File(dir, "wubi86.custom.yaml").writeText("patch:\n  \"translator/user_dict\": rime_ice\n")

            assertEquals(1, WubiChainedInputPatch.syncAll(dir, enabled = true))
            val custom = File(dir, "wubi86.custom.yaml").readText()
            assertTrue(custom.contains("# >>> xime:wubi-chained-input"))
            assertTrue(custom.contains("\"speller/max_code_length\": ${WubiChainedInputPatch.MAX_INPUT_CODES}"))
            assertTrue(custom.contains("\"speller/auto_select\": false"))
            assertTrue(custom.contains("\"translator/enable_sentence\": true"))
            assertTrue(custom.contains("\"translator/sentence_over_completion\": true"))
            // 块外内容保留
            assertTrue(custom.contains("\"translator/user_dict\": rime_ice"))
            assertFalse(File(dir, "rime_ice.custom.yaml").exists())
            // 幂等
            assertEquals(0, WubiChainedInputPatch.syncAll(dir, enabled = true))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `关闭时移除补丁并保留其他内容`() {
        val dir = Files.createTempDirectory("wubi-chained").toFile()
        try {
            File(dir, "wubi86.schema.yaml").writeText("schema_id: wubi86\n")
            File(dir, "wubi86.custom.yaml").writeText("patch:\n  \"translator/user_dict\": rime_ice\n")
            WubiChainedInputPatch.syncAll(dir, enabled = true)
            assertEquals(1, WubiChainedInputPatch.syncAll(dir, enabled = false))
            val custom = File(dir, "wubi86.custom.yaml").readText()
            assertFalse(custom.contains("wubi-chained-input"))
            assertTrue(custom.contains("\"translator/user_dict\": rime_ice"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
