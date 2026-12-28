package com.kingzcheung.xime.settings

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.File
import java.nio.file.Files

class LayoutStoreTest {

    private fun contextWith(filesDir: File, prefs: SharedPreferences): Context = mock<Context>().also { context ->
        whenever(context.filesDir).thenReturn(filesDir)
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)
    }

    @Test
    fun `删除布局会移除本地布局包目录与版本记录`() {
        val filesDir = Files.createTempDirectory("layout-store").toFile()
        val prefs = mock<SharedPreferences>()
        val editor = mock<SharedPreferences.Editor>()
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.remove(any())).thenReturn(editor)
        val context = contextWith(filesDir, prefs)

        val src = File(filesDir, "source.xly").apply { writeText("layout-package") }
        assertTrue(LayoutStore.storePackage(context, "demo_layout", src))
        assertTrue(LayoutStore.isDownloaded(context, "demo_layout"))
        assertTrue(LayoutStore.layoutDir(context, "demo_layout").isDirectory)

        assertTrue(LayoutStore.deleteDownload(context, "demo_layout"))

        assertFalse(LayoutStore.isDownloaded(context, "demo_layout"))
        assertFalse(LayoutStore.layoutDir(context, "demo_layout").exists())
        verify(editor).remove("layout:demo_layout")
        verify(editor).remove("layout_name:demo_layout")
        verify(editor).apply()
    }

    @Test
    fun `删除不存在的布局仍清理版本记录`() {
        val filesDir = Files.createTempDirectory("layout-store-missing").toFile()
        val prefs = mock<SharedPreferences>()
        val editor = mock<SharedPreferences.Editor>()
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.remove(any())).thenReturn(editor)
        val context = contextWith(filesDir, prefs)

        assertTrue(LayoutStore.deleteDownload(context, "missing_layout"))
        verify(editor).remove("layout:missing_layout")
        verify(editor).remove("layout_name:missing_layout")
    }
}
