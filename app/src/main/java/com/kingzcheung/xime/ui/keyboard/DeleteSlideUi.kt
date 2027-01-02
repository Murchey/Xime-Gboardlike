package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import kotlin.math.floor

/** 键盘当前是否提供滑动删除控制器；为 null 时退格保留旧长按连删。 */
internal val LocalDeleteSlideController = staticCompositionLocalOf<DeleteSlideController?> { null }

private const val RAIL_INSET_X_DP = 3f
private const val RAIL_INSET_Y_DP = 5f
private const val EDGE_PADDING_DP = 2f
private const val MAX_THUMB_RADIUS_DP = 15f
private const val MIN_THUMB_RADIUS_DP = 7f
private const val THUMB_GAP_DP = 1f
private const val STEP_DP = 12f

internal data class DeleteSlideTrackGeometry(
    val rowBounds: Rect,
    val railBounds: Rect,
    val centerY: Float,
    val thumbRadiusPx: Float,
    /** 未删除时滑块圆心 X（右端起点）。 */
    val startX: Float,
    /** 可删字素耗尽时滑块圆心 X；短文本时行程被截断到这里。 */
    val endX: Float,
    /** 固定刻度步长（12dp）。 */
    val stepPx: Float,
    /** 整行固定步长刻度数（不论文本长短都画满）。 */
    val maxSteps: Int,
    /** 本次最多可删字素数 = min(maxCount, maxSteps)。 */
    val activeSteps: Int,
) {
    /** 位移换算成已删字素数：每跨过一格加一，向右回退；不超过实际可删数量。 */
    fun countForOffset(offsetX: Float): Int {
        val distance = -offsetX
        if (distance <= 0f || stepPx <= 0f || activeSteps <= 0) return 0
        return floor(distance / stepPx + COUNT_EPSILON).toInt().coerceIn(0, activeSteps)
    }

    /** 滑块圆心跟手，行程夹在 [endX] 与 [startX] 之间。 */
    fun thumbCenterX(offsetX: Float): Float = (startX + offsetX).coerceIn(endX, startX)

    fun tickX(index: Int): Float = startX - index.coerceIn(0, maxSteps) * stepPx

    private companion object {
        /** 浮点误差容差：位移恰好落在一个刻度上时算作已跨过。 */
        const val COUNT_EPSILON = 1e-4f
    }
}

internal object DeleteSlideGeometry {
    /**
     * 由退格行矩形解出轨道与固定步长刻度几何；行太小/滑块放不下返回 null。
     * [maxCount] 为服务层给出的最多可删字素数，用于截断滑块行程与进度上限。
     */
    fun resolve(rowBounds: Rect, density: Float, maxCount: Int): DeleteSlideTrackGeometry? {
        if (maxCount <= 0) return null
        if (!rowBounds.width.isFinite() || !rowBounds.height.isFinite()) return null
        if (rowBounds.width <= 0f || rowBounds.height <= 0f) return null
        val d = density.coerceAtLeast(0.1f)
        val insetX = RAIL_INSET_X_DP * d
        val insetY = RAIL_INSET_Y_DP * d
        val left = rowBounds.left + insetX
        val right = rowBounds.right - insetX
        val top = rowBounds.top + insetY
        val bottom = rowBounds.bottom - insetY
        if (right <= left || bottom <= top) return null
        val railHeight = bottom - top
        val maxThumb = MAX_THUMB_RADIUS_DP * d
        val minThumb = (MIN_THUMB_RADIUS_DP * d).coerceAtMost(maxThumb)
        val thumb = (railHeight / 2f - THUMB_GAP_DP * d).coerceIn(minThumb, maxThumb)
        if (railHeight < thumb * 2f) return null
        val startX = right - EDGE_PADDING_DP * d - thumb
        val leftAnchor = left + EDGE_PADDING_DP * d + thumb
        val travel = startX - leftAnchor
        if (travel <= 0f) return null
        val stepPx = STEP_DP * d
        val maxSteps = floor(travel / stepPx).toInt()
        if (maxSteps < 1) return null
        val activeSteps = minOf(maxCount, maxSteps)
        return DeleteSlideTrackGeometry(
            rowBounds = rowBounds,
            railBounds = Rect(left, top, right, bottom),
            centerY = (top + bottom) / 2f,
            thumbRadiusPx = thumb,
            startX = startX,
            endX = startX - activeSteps * stepPx,
            stepPx = stepPx,
            maxSteps = maxSteps,
            activeSteps = activeSteps,
        )
    }
}

internal data class DeleteSlideTrackState(
    val geometry: DeleteSlideTrackGeometry,
    val dragOffsetX: Float = 0f,
    val count: Int = 0,
)

/**
 * 滑动删除 UI 状态机：持有服务层回调与可观察轨道状态。
 *
 * 状态只在绘制阶段被读取，拖动过程不会让整棵键盘重组；服务端因外部改写提前中止时，
 * 后续 update/finish 会被服务忽略，UI 仍在松手时收尾。
 */
@Stable
internal class DeleteSlideController(
    private val callbacksProvider: () -> KeyboardCallbacks,
) {
    var trackState: DeleteSlideTrackState? by mutableStateOf(null)
        private set

    private var rowBoundsInRoot: Rect? = null
    private var activeFinish: ((Boolean) -> Unit)? = null
    private var activeUpdate: ((Int) -> Unit)? = null

    val count: Int get() = trackState?.count ?: 0

    /** 退格键所在整行的 root 坐标，由渲染行在布局后上报。 */
    fun updateRowBounds(boundsInRoot: Rect) {
        rowBoundsInRoot = boundsInRoot
    }

    /**
     * 长按退格：服务层确认可删且轨道可用才进入滑动模式并返回 true；
     * 返回 false 时调用方回退旧的退格长按连删。
     */
    fun tryStart(density: Float): Boolean {
        if (trackState != null) return false
        val callbacks = callbacksProvider()
        val onStart = callbacks.onDeleteSlideStart ?: return false
        val onUpdate = callbacks.onDeleteSlideUpdate ?: return false
        val onFinish = callbacks.onDeleteSlideFinish ?: return false
        val rowBounds = rowBoundsInRoot ?: return false
        // 先确认轨道尺寸可用，避免服务层已开会话却无法展示轨道
        if (DeleteSlideGeometry.resolve(rowBounds, density, maxCount = 1) == null) return false
        val maxCount = onStart()
        if (maxCount <= 0) return false
        val geometry = DeleteSlideGeometry.resolve(rowBounds, density, maxCount)
        if (geometry == null) {
            onFinish(false)
            return false
        }
        activeUpdate = onUpdate
        activeFinish = onFinish
        trackState = DeleteSlideTrackState(geometry = geometry)
        return true
    }

    /** 手指相对按下点的累计位移（向左为负）；进度变化时才通知服务层删/回填。 */
    fun drag(offsetX: Float) {
        val state = trackState ?: return
        val count = state.geometry.countForOffset(offsetX)
        if (count == state.count) {
            trackState = state.copy(dragOffsetX = offsetX)
            return
        }
        trackState = state.copy(dragOffsetX = offsetX, count = count)
        activeUpdate?.invoke(count)
    }

    /** 松手/取消：仅「未取消且已删至少一个字素」才提交，归零与取消都恢复原文。 */
    fun finish(cancelled: Boolean) {
        val state = trackState ?: return
        val commit = !cancelled && state.count > 0
        val finishCallback = activeFinish
        activeFinish = null
        activeUpdate = null
        trackState = null
        finishCallback?.invoke(commit)
    }
}

internal data class DeleteSlideColors(
    val rowBackground: Color,
    val railBackground: Color,
    val railBorder: Color,
    val tick: Color,
    val passedTick: Color,
    val progress: Color,
    val thumb: Color,
    val thumbIcon: Color,
)

internal fun resolveDeleteSlideColors(
    keyboardBackground: Color,
    keyBackground: Color,
    keyText: Color,
    accent: Color,
): DeleteSlideColors {
    val row = keyboardBackground.copy(alpha = 1f)
    val rail = lerp(keyBackground, accent, 0.08f).copy(alpha = 1f)
    val thumb = KeyboardThemes.ensureContrast(accent, rail, 3f)
    return DeleteSlideColors(
        rowBackground = row,
        railBackground = rail,
        railBorder = accent.copy(alpha = 0.55f),
        tick = KeyboardThemes.ensureContrast(keyText, rail, 2.5f).copy(alpha = 0.55f),
        passedTick = KeyboardThemes.ensureContrast(accent, rail, 2.5f),
        progress = accent.copy(alpha = 0.30f),
        thumb = thumb,
        thumbIcon = if (thumb.luminance() > 0.5f) Color(0xFF1B1B1F) else Color.White,
    )
}

/** 在键盘覆盖层绘制整行轨道：行背景遮住原键，刻度/进度/圆角滑块跟随 [state]。 */
internal fun DrawScope.drawDeleteSlideTrack(
    state: DeleteSlideTrackState,
    colors: DeleteSlideColors,
    icon: Painter,
    origin: Offset,
) {
    val g = state.geometry
    val row = g.rowBounds.translate(-origin.x, -origin.y)
    val rail = g.railBounds.translate(-origin.x, -origin.y)
    val centerY = g.centerY - origin.y
    val startX = g.startX - origin.x
    val thumbX = g.thumbCenterX(state.dragOffsetX) - origin.x
    val corner = CornerRadius(rail.height / 2f, rail.height / 2f)

    drawRect(color = colors.rowBackground, topLeft = row.topLeft, size = row.size)
    drawRoundRect(
        color = colors.railBackground,
        topLeft = rail.topLeft,
        size = rail.size,
        cornerRadius = corner,
    )
    if (thumbX < startX - 0.01f) {
        // 填充复用整条轨道的圆角，避免窄色块的圆角变形后越过轨道末端。
        clipRect(left = thumbX, top = rail.top, right = rail.right, bottom = rail.bottom) {
            drawRoundRect(
                color = colors.progress,
                topLeft = rail.topLeft,
                size = rail.size,
                cornerRadius = corner,
            )
        }
    }

    val longTickStroke = 2.dp.toPx()
    val shortTickStroke = 1.dp.toPx()
    for (i in 0..g.maxSteps) {
        val longTick = i % 4 == 0
        val halfHeight = rail.height * if (longTick) 0.24f else 0.13f
        val x = g.tickX(i) - origin.x
        drawLine(
            color = if (i < state.count) colors.passedTick else colors.tick,
            start = Offset(x, centerY - halfHeight),
            end = Offset(x, centerY + halfHeight),
            strokeWidth = if (longTick) longTickStroke else shortTickStroke,
            cap = StrokeCap.Round,
        )
    }
    drawRoundRect(
        color = colors.railBorder,
        topLeft = rail.topLeft,
        size = rail.size,
        cornerRadius = corner,
        style = Stroke(width = 1.dp.toPx()),
    )

    drawCircle(color = colors.thumb, radius = g.thumbRadiusPx, center = Offset(thumbX, centerY))
    val iconSize = g.thumbRadiusPx * 1.12f
    translate(left = thumbX - iconSize / 2f, top = centerY - iconSize / 2f) {
        with(icon) {
            draw(
                size = Size(iconSize, iconSize),
                colorFilter = ColorFilter.tint(colors.thumbIcon),
            )
        }
    }
}
