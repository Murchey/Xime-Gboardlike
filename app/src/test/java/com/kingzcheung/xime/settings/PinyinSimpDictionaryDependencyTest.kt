package com.kingzcheung.xime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 九键方案 t9_pinyin 改挂 rime_ice 词库后的内置包资产依赖保护：
 * 雾凇包（builtin_rime_ice）被卸载时，只要九键包（builtin_pinyin_simp）还在，
 * rime_ice.dict.yaml 与 cn_dicts 目录下的词表不能被删除、跳过同步或跳过缺失恢复。
 */
class PinyinSimpDictionaryDependencyTest {

    private val rimeIceFiles = setOf("builtin_rime_ice")
    private val bothDisabled = setOf("builtin_rime_ice", "builtin_pinyin_simp")

    @Test
    fun `识别九键依赖的 rime_ice 词库资产`() {
        assertTrue(BuiltinPackages.isPinyinSimpDictionaryAsset("rime_ice.dict.yaml"))
        assertTrue(BuiltinPackages.isPinyinSimpDictionaryAsset("cn_dicts/base.dict.yaml"))
        assertTrue(BuiltinPackages.isPinyinSimpDictionaryAsset("cn_dicts/duoyin_extra.dict.yaml"))
        assertTrue(BuiltinPackages.isPinyinSimpDictionaryAsset("cn_dicts/cuoyin.dict.yaml"))
        assertTrue(BuiltinPackages.isPinyinSimpDictionaryAsset("/cn_dicts/ext.dict.yaml"))

        assertFalse(BuiltinPackages.isPinyinSimpDictionaryAsset("rime_ice.schema.yaml"))
        assertFalse(BuiltinPackages.isPinyinSimpDictionaryAsset("pinyin_simp.dict.yaml"))
        assertFalse(BuiltinPackages.isPinyinSimpDictionaryAsset("t9_pinyin.schema.yaml"))
        assertFalse(BuiltinPackages.isPinyinSimpDictionaryAsset("en_dicts/en.dict.yaml"))
        assertFalse(BuiltinPackages.isPinyinSimpDictionaryAsset("cn_dicts_extra/base.dict.yaml"))
    }

    @Test
    fun `卸载雾凇但九键未卸载时不跳过词库资产`() {
        assertFalse(BuiltinPackages.isSkippedAsset("rime_ice.dict.yaml", rimeIceFiles))
        assertFalse(BuiltinPackages.isSkippedAsset("cn_dicts/base.dict.yaml", rimeIceFiles))
        assertFalse(BuiltinPackages.isSkippedAsset("cn_dicts/tencent.dict.yaml.xz", rimeIceFiles))
        assertTrue(BuiltinPackages.isRequiredByPinyinSimp("rime_ice.dict.yaml", rimeIceFiles))
        assertTrue(BuiltinPackages.isRequiredByPinyinSimp("cn_dicts/cuoyin.dict.yaml", rimeIceFiles))

        // 雾凇包其余资产仍按已卸载跳过，避免把整套雾凇灌回来
        assertTrue(BuiltinPackages.isSkippedAsset("rime_ice.schema.yaml", rimeIceFiles))
        assertTrue(BuiltinPackages.isSkippedAsset("double_pinyin.schema.yaml", rimeIceFiles))
        assertTrue(BuiltinPackages.isSkippedAsset("en_dicts/en.dict.yaml", rimeIceFiles))
        assertFalse(BuiltinPackages.isSkippedAsset("symbols.yaml", rimeIceFiles))
    }

    @Test
    fun `九键也卸载后词库资产回到可清理语义`() {
        assertTrue(BuiltinPackages.isSkippedAsset("rime_ice.dict.yaml", bothDisabled))
        assertTrue(BuiltinPackages.isSkippedAsset("cn_dicts/base.dict.yaml", bothDisabled))
        assertFalse(BuiltinPackages.isRequiredByPinyinSimp("cn_dicts/base.dict.yaml", bothDisabled))

        // 只卸载九键而雾凇仍在：词库归雾凇包，不能被跳过
        val onlyT9Disabled = setOf("builtin_pinyin_simp")
        assertFalse(BuiltinPackages.isSkippedAsset("rime_ice.dict.yaml", onlyT9Disabled))
        assertFalse(BuiltinPackages.isSkippedAsset("cn_dicts/base.dict.yaml", onlyT9Disabled))
    }

    @Test
    fun `卸载雾凇时保护九键依赖的词库文件不被删除`() {
        val manifestFiles = listOf(
            "rime_ice.schema.yaml",
            "rime_ice.dict.yaml",
            "cn_dicts/base.dict.yaml",
            "cn_dicts/duoyin_extra.dict.yaml",
            "cn_dicts/cuoyin.dict.yaml",
            "double_pinyin.schema.yaml",
        )
        val shared = setOf("rime_ice.schema.yaml", "rime_ice.dict.yaml")

        val protectedWhenT9Alive = SchemaManifestManager.uninstallProtectedFiles(
            manifestFiles, shared, rimeIceFiles,
        )
        assertTrue("rime_ice.dict.yaml" in protectedWhenT9Alive)
        assertTrue("cn_dicts/base.dict.yaml" in protectedWhenT9Alive)
        assertTrue("cn_dicts/duoyin_extra.dict.yaml" in protectedWhenT9Alive)
        assertTrue("cn_dicts/cuoyin.dict.yaml" in protectedWhenT9Alive)
        assertTrue("rime_ice.schema.yaml" in protectedWhenT9Alive)
        assertFalse("double_pinyin.schema.yaml" in protectedWhenT9Alive)

        val protectedWhenT9Disabled = SchemaManifestManager.uninstallProtectedFiles(
            manifestFiles, shared, bothDisabled,
        )
        assertEquals(shared, protectedWhenT9Disabled)
    }
}
