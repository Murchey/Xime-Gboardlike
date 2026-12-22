package com.kingzcheung.xime.settings

import android.content.Context
import org.tukaani.xz.XZInputStream
import java.io.InputStream

/** 随包 .xz 资产透明解压；写入 rime 目录时使用去掉 .xz 的逻辑文件名。 */
internal object CompressedAssets {
    const val XZ_SUFFIX = ".xz"

    fun isCompressed(name: String): Boolean = name.endsWith(XZ_SUFFIX)

    fun logicalName(name: String): String = name.removeSuffix(XZ_SUFFIX)

    fun open(context: Context, assetPath: String): InputStream =
        wrap(context.assets.open(assetPath), isCompressed(assetPath))

    internal fun wrap(input: InputStream, compressed: Boolean): InputStream =
        if (compressed) XZInputStream(input) else input
}
