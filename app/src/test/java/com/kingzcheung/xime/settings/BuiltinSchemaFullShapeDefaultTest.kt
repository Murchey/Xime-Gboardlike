package com.kingzcheung.xime.settings

import com.charleskorn.kaml.YamlList
import com.charleskorn.kaml.YamlMap
import com.charleskorn.kaml.YamlScalar
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 内置方案半角/全角开关必须有显式 `reset: 0`：
 * librime 只重置声明了 reset 的开关，缺省会沿用上一个方案的运行时状态。
 * 资源按构建覆盖顺序合并：assets-upstream/rime 覆盖 assets/rime 同名文件。
 */
class BuiltinSchemaFullShapeDefaultTest {

    private val baseDir = File("src/main/assets/rime")
    private val overlayDir = File("src/main/assets-upstream/rime")

    /** 与构建脚本一致：先取基础 assets，再用官方覆盖层同名文件覆盖。 */
    private fun mergedSchemaFiles(): List<File> {
        val byName = sortedMapOf<String, File>()
        baseDir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") }
            ?.forEach { byName[it.name] = it }
        overlayDir.listFiles { f -> f.isFile && f.name.endsWith(".schema.yaml") }
            ?.forEach { byName[it.name] = it }
        return byName.values.toList()
    }

    private fun isHalfFullShapeSwitch(file: File): Boolean =
        SchemaManager.parseSchemaSwitches(file).any {
            it.name == "full_shape" && it.states.take(2) == listOf("半角", "全角")
        }

    private fun fullShapeResetValue(text: String): Int? {
        val block = SchemaManager.extractSwitchesBlock(text) ?: return null
        val list = SchemaManager.yaml.parseToYamlNode(block) as? YamlList ?: return null
        val item = list.items
            .mapNotNull { it as? YamlMap }
            .firstOrNull { (it["name"] as? YamlScalar)?.content == "full_shape" }
            ?: return null
        return (item["reset"] as? YamlScalar)?.content?.toIntOrNull()
    }

    @Test
    fun `所有内置半角全角方案都显式默认半角`() {
        val files = mergedSchemaFiles()
        val checked = files.filter(::isHalfFullShapeSwitch)
        assertTrue("未找到内置半角/全角方案", checked.isNotEmpty())
        val required = listOf(
            "rime_ice", "double_pinyin", "t9_pinyin", "wubi86",
            "wubi86_pinyin", "wubi86_trad", "wubi86_trad_pinyin", "wubi98", "handwriting",
        )
        for (schema in required) {
            assertTrue("半角/全角方案缺少开关：$schema", files.any {
                it.name == "$schema.schema.yaml" && isHalfFullShapeSwitch(it)
            })
        }
        for (file in checked) {
            val reset = fullShapeResetValue(file.readText())
            assertTrue("${file.name} 的 full_shape 未显式 reset: 0（实际 $reset）", reset == 0)
        }
    }

    @Test
    fun `九键只内置独立可部署的拼音九键方案`() {
        val files = mergedSchemaFiles()
        assertTrue(files.any { it.name == "t9_pinyin.schema.yaml" })
        assertFalse(files.any { it.name == "t9.schema.yaml" })
    }
}
