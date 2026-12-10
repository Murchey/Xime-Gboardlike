package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.stats.TypingStatsData
import com.kingzcheung.xime.stats.TypingStatsText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 统计分享卡。
 *
 * 回归点：分享图曾静默退化成分享文字。原因是分享卡写在 `cache/stats_share/`，
 * 而 `res/xml/filepaths.xml` 没有声明该目录，`FileProvider.getUriForFile` 抛
 * IllegalArgumentException 后被 runCatching 吞掉。这里锁住两件事：
 * 目录必须被 FileProvider 覆盖、分享文案必须用本应用名。
 */
class TypingStatsShareTest {

    private fun filePaths(): String = File("src/main/res/xml/filepaths.xml").readText()

    @Test
    fun `分享卡目录被 FileProvider 覆盖`() {
        val xml = filePaths()
        assertTrue(
            "filepaths.xml 缺少 cache/stats_share 声明，分享图片会拿不到 content Uri",
            xml.contains("path=\"${TypingStatsShare.DIR}/\""),
        )
    }

    @Test
    fun `分享文字使用本应用名`() {
        val stats = TypingStatsData()
        stats.add(0, TypingStatsData.Day.CHARS, 200)
        stats.combo("rime_ice|full|zh", "简体全拼")?.counts?.set(TypingStatsData.Combo.CHARS, 200)

        val text = TypingStatsText.shareText(stats, "手机", "1.3.0")
        assertTrue(text, text.startsWith("我的 ${TypingStatsText.APP_NAME} 打字速度"))
        assertTrue(text, text.contains("· ${TypingStatsText.APP_NAME} 1.3.0"))
        assertFalse("分享文案里不能残留旧应用名", text.contains("CyIME"))
    }
}
