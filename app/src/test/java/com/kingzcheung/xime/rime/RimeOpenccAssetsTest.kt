package com.kingzcheung.xime.rime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 简繁转换依赖 OpenCC 的 s2t 配置与编译词典：必须随 APK assets 分发。 */
class RimeOpenccAssetsTest {
    private val baseDir = File("src/main/assets/rime/opencc")
    private val overlayDir = File("src/main/assets-upstream/rime/opencc")

    @Test
    fun `s2t 配置指向上游编译的 ocd2 词典`() {
        val config = File(overlayDir, "s2t.json")
        assertTrue("缺少 opencc/s2t.json overlay", config.exists())
        val text = config.readText()
        assertTrue("s2t.json 未引用 STPhrases.ocd2", text.contains("STPhrases.ocd2"))
        assertTrue("s2t.json 未引用 STCharacters.ocd2", text.contains("STCharacters.ocd2"))
        assertTrue("s2t.json 应使用 ocd2 类型", text.contains("\"type\": \"ocd2\""))
        assertFalse("s2t.json 不应再引用原始 txt", text.contains(".txt"))

        for (name in listOf("STPhrases.ocd2", "STCharacters.ocd2")) {
            val dict = File(overlayDir, name)
            assertTrue("缺少 $name", dict.isFile)
            val header = dict.inputStream().use { input -> ByteArray(19).also { input.read(it) } }
            assertTrue("$name 不是有效 ocd2", header.decodeToString().startsWith("OPENCC_MARISA_0.2.5"))
        }
    }

    @Test
    fun `emoji 文本配置与词典仍保留`() {
        val config = File(baseDir, "emoji.json")
        assertTrue(config.isFile)
        val text = config.readText()
        assertTrue(text.contains("emoji.txt"))
        assertTrue(text.contains("others.txt"))
        assertTrue(File(baseDir, "emoji.txt").isFile)
        assertTrue(File(baseDir, "others.txt").isFile)
    }

    @Test
    fun `台湾与澳门字形配置及依赖随资产分发`() {
        val expected = mapOf(
            "s2hk.json" to listOf("Hong Kong", "HKVariants.ocd2", "HKVariantsPhrases.ocd2"),
            "s2tw.json" to listOf("Taiwan", "TWVariants.txt", "TWVariantsPhrases.txt"),
            "s2mo.json" to listOf("Macau", "MOVariants.txt", "HKVariants.ocd2"),
        )
        for ((name, needles) in expected) {
            val config = File(overlayDir, name)
            assertTrue("缺少 $name", config.isFile)
            val text = config.readText()
            for (needle in needles) assertTrue("$name 缺少 $needle", text.contains(needle))
            val files = Regex("\"file\"\\s*:\\s*\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }
            for (file in files) {
                val present = File(overlayDir, file).isFile || File(baseDir, file).isFile ||
                    File("src/main/assets-upstream/rime/opencc", file).isFile
                assertTrue("$name 引用了缺失的 $file", present)
            }
        }
    }
}