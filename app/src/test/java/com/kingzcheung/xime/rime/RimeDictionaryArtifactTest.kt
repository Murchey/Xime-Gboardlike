package com.kingzcheung.xime.rime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 部署完整性：不能只看 <schemaId>.prism.bin / schema.yaml 副本，
 * 还要确认主词典真正编译出了 <dictionary>.table.bin（脚本翻译器还要 prism.bin）。
 *
 * 回归点：prism 在、主词典 table.bin 缺失（或只有 schema 副本）会被判部署成功并写
 * 部署 hash，之后不再补编——用户表现为只出词组、单字缺候选。
 */
class RimeDictionaryArtifactTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun schema(dir: File, id: String, text: String): File =
        File(dir, "$id.schema.yaml").also { it.writeText(text) }

    private fun buildFile(dir: File, name: String, content: String = "x") =
        File(dir, name).also { it.writeText(content) }

    @Test
    fun `主翻译器字典只取 translator 段，忽略次翻译器`() {
        val text = """
            translator:
              dictionary: rime_ice
              prism: flypy
            melt_eng:
              dictionary: melt_eng
            cn_en:
              dictionary: ""
        """.trimIndent()
        val (dictionary, prism) = RimeConfigHelper.mainTranslatorNames(text)
        assertEquals("rime_ice", dictionary)
        assertEquals("flypy", prism)
    }

    @Test
    fun `t9 通过 include 继承 rime_ice 的词典并保留自己的 prism`() {
        val dir = temp.newFolder("rime")
        schema(dir, "rime_ice", """
            translators:
              - script_translator
            translator:
              dictionary: rime_ice
        """.trimIndent())
        schema(dir, "t9", """
            __include: rime_ice.schema.yaml:/
            translator:
              prism: t9
            engine:
              translators:
                - script_translator
        """.trimIndent())

        val needs = RimeConfigHelper.schemaArtifactNeeds(dir, "t9")
        assertEquals("rime_ice", needs.dictionary)
        assertEquals("t9", needs.prism)
        assertTrue(needs.scriptTranslator)
    }

    @Test
    fun `脚本方案有 prism 但缺主词典 table 判缺失`() {
        val dir = temp.newFolder("rime2")
        schema(dir, "flypy", """
            engine:
              translators:
                - script_translator
            translator:
              dictionary: rime_ice
              prism: flypy
        """.trimIndent())
        buildFile(dir, "rime_ice.dict.yaml", "name: rime_ice\n")
        val buildDir = temp.newFolder("build2")
        buildFile(buildDir, "flypy.prism.bin")

        val missing = RimeConfigHelper.missingDictionaryArtifacts(dir, buildDir, listOf("flypy"))
        assertEquals(listOf("flypy"), missing)

        buildFile(buildDir, "rime_ice.table.bin")
        assertTrue(
            RimeConfigHelper.missingDictionaryArtifacts(dir, buildDir, listOf("flypy")).isEmpty()
        )
    }

    @Test
    fun `脚本方案缺 prism 也判缺失`() {
        val dir = temp.newFolder("rime3")
        schema(dir, "flypy", """
            engine:
              translators:
                - script_translator
            translator:
              dictionary: rime_ice
              prism: flypy
        """.trimIndent())
        buildFile(dir, "rime_ice.dict.yaml", "name: rime_ice\n")
        val buildDir = temp.newFolder("build3")
        buildFile(buildDir, "rime_ice.table.bin")

        assertEquals(
            listOf("flypy"),
            RimeConfigHelper.missingDictionaryArtifacts(dir, buildDir, listOf("flypy")),
        )
    }

    @Test
    fun `表翻译器只要求主词典 table，不强制 prism`() {
        val dir = temp.newFolder("rime4")
        schema(dir, "wubi86", """
            translator:
              dictionary: wubi86
              prism: wubi86
        """.trimIndent())
        buildFile(dir, "wubi86.dict.yaml", "name: wubi86\n")
        val buildDir = temp.newFolder("build4")
        buildFile(buildDir, "wubi86.table.bin")

        assertTrue(
            RimeConfigHelper.missingDictionaryArtifacts(dir, buildDir, listOf("wubi86")).isEmpty()
        )
    }

    @Test
    fun `词典源文件缺失时不误报未编译`() {
        val dir = temp.newFolder("rime5")
        schema(dir, "broken", """
            translator:
              dictionary: nothere
        """.trimIndent())
        val buildDir = temp.newFolder("build5")

        assertTrue(
            RimeConfigHelper.missingDictionaryArtifacts(dir, buildDir, listOf("broken")).isEmpty()
        )
    }

    @Test
    fun `内置方案解析出的主词典与 prism 与配置一致`() {
        val rimeDir = File("src/main/assets/rime")
        val ice = RimeConfigHelper.schemaArtifactNeeds(rimeDir, "rime_ice")
        assertEquals("rime_ice", ice.dictionary)
        assertNull(ice.prism)
        assertTrue(ice.scriptTranslator)

        val t9 = RimeConfigHelper.schemaArtifactNeeds(rimeDir, "t9_pinyin")
        assertEquals("pinyin_simp", t9.dictionary)
        assertEquals("t9_pinyin", t9.prism)
        assertTrue(t9.scriptTranslator)
        assertFalse(File(rimeDir, "t9.schema.yaml").exists())

        val wubi = RimeConfigHelper.schemaArtifactNeeds(rimeDir, "wubi86")
        assertEquals("wubi86", wubi.dictionary)
        assertFalse(wubi.scriptTranslator)

        val flypy = RimeConfigHelper.schemaArtifactNeeds(rimeDir, "double_pinyin_flypy")
        assertEquals("rime_ice", flypy.dictionary)
        assertEquals("double_pinyin_flypy", flypy.prism)
        assertTrue(flypy.scriptTranslator)
    }
}
