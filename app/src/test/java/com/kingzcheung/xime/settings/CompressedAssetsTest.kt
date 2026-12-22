package com.kingzcheung.xime.settings

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class CompressedAssetsTest {
    @Test
    fun `xz 资产按逻辑文件名写出并可透明解压`() {
        val raw = "词典内容\nq=1\n".repeat(4096).toByteArray()
        val packed = ByteArrayOutputStream().also { out ->
            XZOutputStream(out, LZMA2Options(1)).use { xz -> xz.write(raw) }
        }.toByteArray()
        assertTrue(packed.size < raw.size)
        assertTrue(CompressedAssets.isCompressed("rime/cn_dicts/base.dict.yaml.xz"))
        assertEquals("rime/cn_dicts/base.dict.yaml", CompressedAssets.logicalName("rime/cn_dicts/base.dict.yaml.xz"))
        assertEquals("gram/XimeGboard.gram", CompressedAssets.logicalName("gram/XimeGboard.gram.xz"))
        assertArrayEquals(raw, CompressedAssets.wrap(ByteArrayInputStream(packed), true).use { it.readBytes() })
    }

    @Test
    fun `非压缩资产保持原样`() {
        val raw = "plain asset".toByteArray()
        assertFalse(CompressedAssets.isCompressed("rime/opencc/s2t.json"))
        assertEquals("rime/opencc/s2t.json", CompressedAssets.logicalName("rime/opencc/s2t.json"))
        assertArrayEquals(raw, CompressedAssets.wrap(ByteArrayInputStream(raw), false).use { it.readBytes() })
    }
}
