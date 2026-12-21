package com.kingzcheung.xime.correction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SpellingCorrectionPatchTest {

    @Test
    fun `空文件生成 rime_ice 的拼写纠错补丁`() {
        assertEquals(
            "patch:\n  \"translator/enable_correction\": true\n",
            SpellingCorrectionPatch.apply(null),
        )
    }

    @Test
    fun `已有 patch 时保留其他配置且重复调用幂等`() {
        val existing = "patch:\n  \"correction/enable\": true\n"
        val updated = SpellingCorrectionPatch.apply(existing)!!
        assertTrue(updated.contains("  \"translator/enable_correction\": true\n"))
        assertTrue(updated.contains("  \"correction/enable\": true\n"))
        assertEquals(1, updated.lines().count { it.trim() == "patch:" })
        assertNull(SpellingCorrectionPatch.apply(updated))
    }

    @Test
    fun `用户已显式配置时不被覆盖`() {
        val existing = "patch:\n  \"translator/enable_correction\": false\n"
        assertNull(SpellingCorrectionPatch.apply(existing))
        val nested = "patch:\n  translator:\n    enable_correction: false\n"
        assertNull(SpellingCorrectionPatch.apply(nested))
    }

    @Test
    fun `重复 patch 块会合并`() {
        val existing = "patch:\n  a: 1\npatch:\n  b: 2\n"
        val updated = SpellingCorrectionPatch.apply(existing)!!
        assertEquals(1, updated.lines().count { it.trim() == "patch:" })
        assertTrue(updated.contains("a: 1"))
        assertTrue(updated.contains("b: 2"))
        assertTrue(updated.contains("translator/enable_correction"))
    }

    @Test
    fun `BOM 的 patch 头也能识别`() {
        val updated = SpellingCorrectionPatch.apply("\uFEFFpatch:\n  a: 1\n")!!
        assertEquals(1, updated.lines().count { it.removePrefix("\uFEFF").trim() == "patch:" })
        assertTrue(updated.contains("translator/enable_correction"))
    }

    @Test
    fun `ensure 只写一次 rime_ice_custom_yaml`() {
        val dir = Files.createTempDirectory("spelling-patch").toFile()
        try {
            assertTrue(SpellingCorrectionPatch.ensure(dir.absolutePath))
            val file = File(dir, "rime_ice.custom.yaml")
            assertTrue(file.isFile)
            assertTrue(file.readText().contains("translator/enable_correction"))
            assertFalse(SpellingCorrectionPatch.ensure(dir.absolutePath))
        } finally {
            dir.deleteRecursively()
        }
    }
}
