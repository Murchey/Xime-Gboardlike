package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class HintLocalesAsciiPolicyTest {
    private fun locales(vararg tags: String): List<Locale> = tags.map(Locale::forLanguageTag)

    @Test
    fun `英文提示进入 ASCII`() {
        for (tag in listOf("en", "en-US", "en-GB", "en-Latn-US", "EN-us")) {
            assertTrue(tag, HintLocalesAsciiPolicy.shouldUseAscii(locales(tag), isPassword = false))
        }
    }

    @Test
    fun `中文提示回到中文`() {
        for (tag in listOf("zh", "zh-CN", "zh-TW", "zh-HK", "zh-Hans", "zh-Hant-TW")) {
            assertFalse(tag, HintLocalesAsciiPolicy.shouldUseAscii(locales(tag), isPassword = false))
        }
    }

    @Test
    fun `按提示顺序取首个支持的 zh 或 en`() {
        assertTrue(HintLocalesAsciiPolicy.shouldUseAscii(locales("en-US", "zh-CN"), false))
        assertFalse(HintLocalesAsciiPolicy.shouldUseAscii(locales("zh-CN", "en-US"), false))
        assertTrue(HintLocalesAsciiPolicy.shouldUseAscii(locales("ja-JP", "en-US", "zh-CN"), false))
        assertFalse(HintLocalesAsciiPolicy.shouldUseAscii(locales("fr-FR", "zh-TW", "en-US"), false))
    }

    @Test
    fun `空或仅不支持的提示回退原行为`() {
        val cases = listOf<Pair<String, List<Locale>?>>(
            "null" to null,
            "empty" to emptyList(),
            "unsupported" to locales("ja-JP", "fr-FR", "ko-KR"),
            "undefined" to locales("und"),
            "three-letter" to locales("eng"),
        )
        for ((label, hintLocales) in cases) {
            assertFalse(label, HintLocalesAsciiPolicy.shouldUseAscii(hintLocales, isPassword = false))
        }
    }

    @Test
    fun `密码框优先进入 ASCII 不受提示影响`() {
        val cases = listOf<Pair<String, List<Locale>?>>(
            "null" to null,
            "empty" to emptyList(),
            "zh" to locales("zh-CN"),
            "unsupported" to locales("ja-JP"),
            "en" to locales("en-US"),
        )
        for ((label, hintLocales) in cases) {
            assertTrue(label, HintLocalesAsciiPolicy.shouldUseAscii(hintLocales, isPassword = true))
        }
    }

    @Test
    fun `no_suggestions 文本框仍按 hintLocales 适配语言`() {
        val inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val info = EditorInfo().apply { this.inputType = inputType }
        assertTrue(EditorInfoClassifier.supportsHintLocales(inputType))
        val password = EditorInfoClassifier.isPasswordEditor(info)
        assertFalse(password)
        assertTrue(HintLocalesAsciiPolicy.shouldUseAscii(locales("en"), password))
        assertFalse(HintLocalesAsciiPolicy.shouldUseAscii(locales("zh-CN"), password))
    }

    @Test
    fun `结果不依赖系统默认语言`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            assertTrue(HintLocalesAsciiPolicy.shouldUseAscii(locales("en-US"), false))
            assertFalse(HintLocalesAsciiPolicy.shouldUseAscii(locales("zh-CN"), false))
            assertFalse(HintLocalesAsciiPolicy.shouldUseAscii(locales("ja-JP"), false))
        } finally {
            Locale.setDefault(previous)
        }
    }
}
