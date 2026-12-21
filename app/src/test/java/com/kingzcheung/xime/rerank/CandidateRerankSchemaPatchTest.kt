package com.kingzcheung.xime.rerank

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateRerankSchemaPatchTest {

    private val maxLine = "  'translator/max_sentences': 4  # xime-candidate-rerank"
    private val cutoffLine = "  'translator/sentence_cutoff_threshold': 0.5  # xime-candidate-rerank"

    @Test fun `空白 custom 文件生成完整 patch 块`() {
        assertEquals(
            "patch:\n$maxLine\n$cutoffLine\n",
            CandidateRerankSchemaPatch.apply(null, true),
        )
    }

    @Test fun `已有其它补丁时插到第一个 patch 下且幂等`() {
        val existing = "patch:\n  'grammar/language': 'XimeGboard'\n"
        val updated = CandidateRerankSchemaPatch.apply(existing, true)!!
        assertEquals(
            "patch:\n$maxLine\n$cutoffLine\n  'grammar/language': 'XimeGboard'\n",
            updated,
        )
        assertNull(CandidateRerankSchemaPatch.apply(updated, true))
    }

    @Test fun `用户已有 max_sentences 时只补缺失的 cutoff 且不覆盖用户值`() {
        val existing = "patch:\n  translator/max_sentences: 2\n  'grammar/language': 'XimeGboard'\n"
        val updated = CandidateRerankSchemaPatch.apply(existing, true)!!
        assertEquals(
            "patch:\n$cutoffLine\n  translator/max_sentences: 2\n  'grammar/language': 'XimeGboard'\n",
            updated,
        )
        assertNull(CandidateRerankSchemaPatch.apply(updated, true))
        val disabled = CandidateRerankSchemaPatch.apply(updated, false)!!
        assertTrue(disabled.contains("translator/max_sentences: 2"))
        assertFalse(disabled.contains("sentence_cutoff_threshold"))
        assertFalse(disabled.contains("xime-candidate-rerank"))
    }

    @Test fun `用户已有两个键时完全不写入且关闭不删除`() {
        val existing = "patch:\n  translator/max_sentences: 2\n  translator/sentence_cutoff_threshold: 0.9\n"
        assertNull(CandidateRerankSchemaPatch.apply(existing, true))
        assertNull(CandidateRerankSchemaPatch.apply(existing, false))
    }

    @Test fun `关闭只删除本工具标记行并保留用户其它键`() {
        val existing = "patch:\n$maxLine\n$cutoffLine\n  'grammar/language': 'XimeGboard'\n"
        assertEquals(
            "patch:\n  'grammar/language': 'XimeGboard'\n",
            CandidateRerankSchemaPatch.apply(existing, false),
        )
    }

    @Test fun `ensureAll 只改 script_translator 且服从 eligible 排除 T9`() {
        val dir = Files.createTempDirectory("xime-rerank-patch").toFile()
        try {
            File(dir, "pinyin.schema.yaml").writeText("translators:\n  - script_translator\n")
            File(dir, "t9.schema.yaml").writeText("translators:\n  - script_translator\n")
            File(dir, "wubi.schema.yaml").writeText("translators:\n  - table_translator\n")
            val changed = CandidateRerankSchemaPatch.ensureAll(dir.absolutePath, true) { it != "t9" }
            assertEquals(1, changed)
            val custom = File(dir, "pinyin.custom.yaml")
            assertTrue(custom.readText().contains("translator/max_sentences"))
            assertTrue(custom.readText().contains("sentence_cutoff_threshold"))
            assertTrue(!File(dir, "t9.custom.yaml").exists())
            assertTrue(!File(dir, "wubi.custom.yaml").exists())
            assertEquals(0, CandidateRerankSchemaPatch.ensureAll(dir.absolutePath, true) { it != "t9" })
            val removed = CandidateRerankSchemaPatch.ensureAll(dir.absolutePath, false) { it != "t9" }
            assertEquals(1, removed)
            assertFalse(custom.readText().contains("xime-candidate-rerank"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
