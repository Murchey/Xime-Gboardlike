package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import com.kingzcheung.xime.keyboard.ToolbarButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/** 默认工具栏、智能纠错与纠错引擎的首次取值，以及既有显式偏好的兼容性。 */
class DefaultPreferencesTest {

    private class FakePrefs : SharedPreferences {
        val values = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = values

        override fun getString(key: String, defValue: String?): String? =
            (values[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            (values[key] as? MutableSet<String>) ?: defValues

        override fun getInt(key: String, defValue: Int): Int = (values[key] as? Int) ?: defValue

        override fun getLong(key: String, defValue: Long): Long = (values[key] as? Long) ?: defValue

        override fun getFloat(key: String, defValue: Float): Float = (values[key] as? Float) ?: defValue

        override fun getBoolean(key: String, defValue: Boolean): Boolean =
            (values[key] as? Boolean) ?: defValue

        override fun contains(key: String): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { values[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply { this@FakePrefs.values[key] = values }
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { values[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { values[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { values[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { values[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = apply { values.remove(key) }
            override fun clear(): SharedPreferences.Editor = apply { values.clear() }
            override fun commit(): Boolean = true
            override fun apply() {}
        }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    private fun context(prefs: FakePrefs): Context {
        val context: Context = mock()
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
        return context
    }

    private val defaultToolbar = listOf("one_handed", "emoji", "clipboard", "edit")

    @Test
    fun `拼音前文排序缺省开启且不写入偏好`() {
        val prefs = FakePrefs()
        assertTrue(SettingsPreferences.isPinyinRankEnabled(context(prefs)))
        assertFalse(prefs.contains("pinyin_rank_enabled"))
    }

    @Test
    fun `拼音前文排序保留显式选择并支持关闭后重新读取`() {
        val prefs = FakePrefs().apply { values["pinyin_rank_enabled"] = false }
        val ctx = context(prefs)
        assertFalse(SettingsPreferences.isPinyinRankEnabled(ctx))
        SettingsPreferences.setPinyinRankEnabled(ctx, true)
        assertTrue(SettingsPreferences.isPinyinRankEnabled(ctx))
        assertTrue(prefs.getBoolean("pinyin_rank_enabled", false))
        SettingsPreferences.setPinyinRankEnabled(ctx, false)
        assertFalse(SettingsPreferences.isPinyinRankEnabled(context(prefs)))
        assertFalse(prefs.getBoolean("pinyin_rank_enabled", true))
    }

    @Test
    fun `默认工具栏顺序为单手表情剪贴板编辑`() {
        assertEquals(defaultToolbar, SettingsPreferences.getToolbarButtons(context(FakePrefs())))
        assertEquals(
            listOf(
                ToolbarButton.ONE_HANDED,
                ToolbarButton.EMOJI,
                ToolbarButton.CLIPBOARD,
                ToolbarButton.EDIT,
            ),
            ToolbarButton.DEFAULT_VISIBLE,
        )
    }

    @Test
    fun `旧版空工具栏偏好迁移为新的默认顺序`() {
        val prefs = FakePrefs().apply { values["toolbar_buttons"] = "" }
        val buttons = SettingsPreferences.getToolbarButtons(context(prefs))
        // 老用户仍会一次性补上「设置」按钮，其后是新的默认四项顺序
        assertEquals(listOf("settings") + defaultToolbar, buttons)
        assertTrue(prefs.getBoolean("toolbar_default_migrated", false))
        assertTrue(prefs.getBoolean("toolbar_settings_migrated", false))
    }

    @Test
    fun `已有自定义工具栏顺序保持不变`() {
        val prefs = FakePrefs().apply {
            values["toolbar_buttons"] = "settings,symbol,clipboard"
            values["toolbar_default_migrated"] = true
            values["toolbar_settings_migrated"] = true
        }
        assertEquals(
            listOf("settings", "symbol", "clipboard"),
            SettingsPreferences.getToolbarButtons(context(prefs)),
        )
    }

    @Test
    fun `用户主动清空工具栏不再被默认顺序填回`() {
        val prefs = FakePrefs().apply {
            values["toolbar_buttons"] = ""
            values["toolbar_default_migrated"] = true
        }
        assertTrue(SettingsPreferences.getToolbarButtons(context(prefs)).isEmpty())
    }

    @Test
    fun `智能纠错与 Gboard 仿版引擎默认启用`() {
        val context = context(FakePrefs())
        assertTrue(SettingsPreferences.isCorrectorEnabled(context))
        assertEquals(1, SettingsPreferences.getCorrectionEngine(context))
    }

    @Test
    fun `已保存的纠错关闭与原版引擎选择保持不变`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        SettingsPreferences.setCorrectorEnabled(context, false)
        SettingsPreferences.setCorrectionEngine(context, 0)

        assertFalse(SettingsPreferences.isCorrectorEnabled(context))
        assertEquals(0, SettingsPreferences.getCorrectionEngine(context))
    }

    @Test
    fun `五笔字根提示默认开启且可关闭`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        assertTrue(SettingsPreferences.isWubiRadicalHintsEnabled(context))

        SettingsPreferences.setWubiRadicalHintsEnabled(context, false)
        assertFalse(SettingsPreferences.isWubiRadicalHintsEnabled(context))

        SettingsPreferences.setWubiRadicalHintsEnabled(context, true)
        assertTrue(SettingsPreferences.isWubiRadicalHintsEnabled(context))
    }

    @Test
    fun `英文首字母自动大写默认开启且可关闭`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        assertTrue(SettingsPreferences.isEnglishAutoCapitalizeEnabled(context))

        SettingsPreferences.setEnglishAutoCapitalizeEnabled(context, false)
        assertFalse(SettingsPreferences.isEnglishAutoCapitalizeEnabled(context))
    }

    @Test
    fun `横屏自动悬浮默认开启且可关闭`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        assertTrue(SettingsPreferences.isLandscapeAutoFloatEnabled(context))
        assertTrue(SettingsPreferences.isFloatingMode(context, isLandscape = true))
        assertFalse(SettingsPreferences.isFloatingMode(context, isLandscape = false))
        SettingsPreferences.setLandscapeAutoFloatEnabled(context, false)
        assertFalse(SettingsPreferences.isFloatingMode(context, isLandscape = true))
    }

    @Test
    fun `变更自动悬浮开关清除横屏覆盖但保留竖屏状态`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        prefs.values["floating_mode_landscape"] = false
        assertFalse(SettingsPreferences.isFloatingMode(context, isLandscape = true))
        SettingsPreferences.setFloatingMode(context, true, isLandscape = true)
        SettingsPreferences.setFloatingMode(context, true)
        assertTrue(SettingsPreferences.isFloatingMode(context, isLandscape = true))
        SettingsPreferences.setLandscapeAutoFloatEnabled(context, false)
        assertFalse(SettingsPreferences.isFloatingMode(context, isLandscape = true))
        assertTrue(SettingsPreferences.isFloatingMode(context))
        SettingsPreferences.setFloatingMode(context, true, isLandscape = true)
        assertTrue(SettingsPreferences.isFloatingMode(context, isLandscape = true))
    }

    @Test
    fun `繁体字形默认香港且支持三地选择与强制替换开关`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        assertEquals(SettingsPreferences.TRADITIONAL_VARIANT_HK, SettingsPreferences.getTraditionalVariant(context))
        assertFalse(SettingsPreferences.isTraditionalForceReplaceEnabled(context))
        for (variant in listOf(SettingsPreferences.TRADITIONAL_VARIANT_TW, SettingsPreferences.TRADITIONAL_VARIANT_MO)) {
            prefs.values[SettingsPreferences.KEY_TRADITIONAL_VARIANT] = variant
            assertEquals(variant, SettingsPreferences.getTraditionalVariant(context))
        }
        prefs.values[SettingsPreferences.KEY_TRADITIONAL_VARIANT] = "unknown"
        assertEquals(SettingsPreferences.TRADITIONAL_VARIANT_HK, SettingsPreferences.getTraditionalVariant(context))
        prefs.values[SettingsPreferences.KEY_TRADITIONAL_FORCE_REPLACE] = true
        assertTrue(SettingsPreferences.isTraditionalForceReplaceEnabled(context))
    }

    @Test
    fun `英文建议独立于中文联想且自动空格默认关闭`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        assertTrue(SettingsPreferences.isEnglishSuggestionsEnabled(context))
        assertFalse(SettingsPreferences.isEnglishSpaceAfterSelectionEnabled(context))
        assertFalse(SettingsPreferences.isEnglishSpaceAfterPunctuationEnabled(context))
        SettingsPreferences.setEnglishSuggestionsEnabled(context, false)
        assertFalse(SettingsPreferences.isEnglishSuggestionsEnabled(context))
        assertTrue(SettingsPreferences.isSmartPredictionEnabled(context))
        prefs.values[SettingsPreferences.KEY_ENGLISH_SPACE_AFTER_SELECTION] = true
        assertTrue(SettingsPreferences.isEnglishSpaceAfterSelectionEnabled(context))
        assertFalse(SettingsPreferences.isEnglishSpaceAfterPunctuationEnabled(context))
    }

    @Test
    fun `英文直输为主默认开启且可关闭`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        assertTrue(SettingsPreferences.isEnglishDirectPrimaryEnabled(context))
        SettingsPreferences.setEnglishDirectPrimaryEnabled(context, false)
        assertFalse(SettingsPreferences.isEnglishDirectPrimaryEnabled(context))
    }

    @Test
    fun `统一符号提示模式兼容旧开关并持久化新值`() {
        val defaults = FakePrefs().let { prefs -> context(prefs) to prefs }
        assertEquals(
            SettingsPreferences.SYMBOL_HINT_MODE_ALL,
            SettingsPreferences.getSymbolHintMode(defaults.first),
        )

        val hiddenLegacy = FakePrefs().apply {
            values[SettingsPreferences.KEY_HIDE_KEY_SYMBOLS] = true
        }
        assertEquals(
            SettingsPreferences.SYMBOL_HINT_MODE_NUMBERS,
            SettingsPreferences.getSymbolHintMode(context(hiddenLegacy)),
        )

        val lettersOffLegacy = FakePrefs().apply {
            values[SettingsPreferences.KEY_SHOW_LETTER_HINT_SYMBOLS] = false
        }
        assertEquals(
            SettingsPreferences.SYMBOL_HINT_MODE_NONE,
            SettingsPreferences.getSymbolHintMode(context(lettersOffLegacy)),
        )

        val prefs = FakePrefs().apply {
            values[SettingsPreferences.KEY_HIDE_KEY_SYMBOLS] = true
        }
        val ctx = context(prefs)
        SettingsPreferences.setSymbolHintMode(ctx, SettingsPreferences.SYMBOL_HINT_MODE_NONE)
        assertEquals(
            SettingsPreferences.SYMBOL_HINT_MODE_NONE,
            SettingsPreferences.getSymbolHintMode(ctx),
        )
        SettingsPreferences.setSymbolHintMode(ctx, "invalid")
        assertEquals(
            SettingsPreferences.SYMBOL_HINT_MODE_ALL,
            SettingsPreferences.getSymbolHintMode(ctx),
        )
    }

    @Test
    fun `英文联想行为与中文独立且默认关闭空格上屏和单次模式`() {
        val prefs = FakePrefs()
        val context = context(prefs)
        assertFalse(SettingsPreferences.isEnglishSpaceCommitAssociationEnabled(context))
        assertFalse(SettingsPreferences.isEnglishSingleAssociationMode(context))
        assertFalse(SettingsPreferences.isSpaceCommitAssociationEnabled(context))
        assertFalse(SettingsPreferences.isSingleAssociationMode(context))

        SettingsPreferences.setEnglishSpaceCommitAssociationEnabled(context, true)
        SettingsPreferences.setEnglishAssociationSingleMode(context, true)
        assertTrue(SettingsPreferences.isEnglishSpaceCommitAssociationEnabled(context))
        assertTrue(SettingsPreferences.isEnglishSingleAssociationMode(context))
        assertFalse(SettingsPreferences.isSpaceCommitAssociationEnabled(context))
        assertFalse(SettingsPreferences.isSingleAssociationMode(context))
    }
}
