package com.kingzcheung.xime.ui.keyboard

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Scale
import com.kingzcheung.xime.settings.CandidateBarIconsConfig
import com.kingzcheung.xime.settings.KeysConfigHelper
import java.io.File

/** 候选栏图标默认显示尺寸（dp）。 */
internal val CandidateBarGlyphSize: Dp = 22.dp

/** 候选栏左侧 logo 按钮触区尺寸（dp）。 */
internal val CandidateBarLogoTouchSize: Dp = 32.dp

/** 读取候选栏图标配置；配置重载（configVersion 变化）时触发重组刷新。 */
@Composable
internal fun rememberCandidateBarIconsConfig(): CandidateBarIconsConfig {
    val context = LocalContext.current
    val configVersion by KeysConfigHelper.configVersion.collectAsStateWithLifecycle()
    return remember(context, configVersion) { KeysConfigHelper.loadCandidateBarIconsConfig(context) }
}

/**
 * 解析候选栏自定义图标路径：与主题背景图一致，支持 `/themes/...`、`rime/...` 与
 * 相对 `rime/` 的路径；限制在应用数据目录内，文件不存在返回 null（回退内置图标）。
 */
internal fun resolveCandidateIconFile(context: Context, src: String?): File? {
    if (src.isNullOrBlank()) return null
    val filesBase = context.filesDir.canonicalFile
    val rimeBase = File(filesBase, "rime").canonicalFile
    val resolved = when {
        src.startsWith("/") -> File(filesBase, src.removePrefix("/"))
        src.startsWith("rime/") -> File(filesBase, src)
        else -> File(rimeBase, src)
    }.canonicalFile
    val withinBase = resolved.path.startsWith(rimeBase.path + File.separator) ||
        resolved.path.startsWith(filesBase.path + File.separator)
    return resolved.takeIf { withinBase && it.isFile }
}

/**
 * 加载自定义候选栏图标 painter。SVG 按目标显示尺寸栅格化（避免先按 viewBox 小尺寸渲染再放大导致模糊），
 * 内存缓存键带上 mtime/size 与目标尺寸，避免换图后命中旧缓存；调用方按 painter.state 判断是否成功。
 */
@Composable
internal fun rememberCandidateIconPainter(
    src: String?,
    maxWidthDp: Dp = CandidateBarGlyphSize,
    heightDp: Dp = CandidateBarGlyphSize,
): AsyncImagePainter? {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configVersion by KeysConfigHelper.configVersion.collectAsStateWithLifecycle()
    if (src.isNullOrBlank()) return null
    val file = remember(context, src, configVersion) { resolveCandidateIconFile(context, src) } ?: return null
    val targetW = with(density) { maxWidthDp.roundToPx() }.coerceAtLeast(1)
    val targetH = with(density) { heightDp.roundToPx() }.coerceAtLeast(1)
    val request = remember(context, file.path, file.lastModified(), file.length(), targetW, targetH) {
        ImageRequest.Builder(context)
            .data(file)
            .size(targetW, targetH)
            .scale(Scale.FIT)
            .memoryCacheKey("candidate_icon:${file.path}:${file.lastModified()}:${file.length()}:${targetW}x${targetH}")
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
    }
    return rememberAsyncImagePainter(model = request)
}

/** 键面自定义图标：资源加载成功后返回 painter，加载中/失败/未配置返回 null 由调用方回退内置图标。 */
@Composable
internal fun rememberCustomKeyIconPainter(src: String?, sizeDp: Dp = CandidateBarGlyphSize): AsyncImagePainter? {
    val painter = rememberCandidateIconPainter(src, maxWidthDp = sizeDp, heightDp = sizeDp)
    return painter?.takeIf { it.state is AsyncImagePainter.State.Success }
}

/** 键面自定义整图（如自定义空格图案）：加载成功后返回 painter，调用方按 FillBounds 绘制。 */
@Composable
internal fun rememberCustomKeyArtPainter(src: String?): AsyncImagePainter? {
    val painter = rememberCandidateIconPainter(src, maxWidthDp = 96.dp, heightDp = 48.dp)
    return painter?.takeIf { it.state is AsyncImagePainter.State.Success }
}

/** 自定义图标：加载成功才显示，加载中/失败/未配置时回退 [fallback]。 */
@Composable
internal fun CandidateBarGlyph(
    src: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    fallback: @Composable () -> Unit,
) {
    val painter = rememberCandidateIconPainter(src)
    if (painter != null && painter.state is AsyncImagePainter.State.Success) {
        Image(
            painter = painter,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit,
            colorFilter = tint?.let { ColorFilter.tint(it) },
        )
    } else {
        fallback()
    }
}

/**
 * 候选栏左侧 logo：自定义资源按固定高度 22dp、宽度随原图比例且不超过 2.5 倍高（55dp）显示；
 * 加载中/失败/未配置时回退 [fallback]。
 */
@Composable
internal fun CandidateBarLogo(
    config: CandidateBarIconsConfig,
    isDarkTheme: Boolean,
    containerColor: Color,
    onClick: () -> Unit,
    fallback: @Composable () -> Unit,
) {
    val painter = rememberCandidateIconPainter(
        src = config.logoFor(isDarkTheme),
        maxWidthDp = CandidateBarGlyphSize * 2.5f,
        heightDp = CandidateBarGlyphSize,
    )
    if (painter != null && painter.state is AsyncImagePainter.State.Success) {
        val intrinsic = painter.intrinsicSize
        val aspect = if (intrinsic != Size.Unspecified && intrinsic.width > 0f && intrinsic.height > 0f) {
            intrinsic.width / intrinsic.height
        } else {
            1f
        }
        val displayWidth = CandidateBarGlyphSize * aspect.coerceAtMost(2.5f)
        val showBackground = config.logoBackground == true
        Box(
            modifier = Modifier
                .height(CandidateBarLogoTouchSize)
                .widthIn(min = CandidateBarLogoTouchSize)
                .then(
                    if (showBackground) Modifier.clip(CircleShape).background(containerColor)
                    else Modifier
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painter,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(CandidateBarGlyphSize)
                    .width(displayWidth),
            )
        }
        return
    }
    fallback()
}
