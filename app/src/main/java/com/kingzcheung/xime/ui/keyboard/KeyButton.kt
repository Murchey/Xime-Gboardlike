package com.kingzcheung.xime.ui.keyboard

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.kingzcheung.xime.correction.KeyTapLogger
import com.kingzcheung.xime.keyboard.KeyboardDimensions
import com.kingzcheung.xime.settings.ButtonLayout
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.CharInfo
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

/** 按键视觉缩进（padding），用于消除 spacedBy 死区。
 *  pointerInput 在 padding 之前，触摸区=全尺寸；
 *  shadow/clip/background 在 padding 之后，视觉区=缩进后。
 *  各布局按需要覆盖：QWERTY 默认 (2.dp, 4.25.dp)，T9/数字 (2.dp, 2.dp) */
val LocalKeyVisualPadding = staticCompositionLocalOf {
    PaddingValues(horizontal = 2.dp, vertical = 4.25.dp)
}

/** 上滑/下滑提示改画键面角标（上滑=右上角、下滑=底部）。
 *  手机横屏键矮，提示按默认方式画在主字符上下方（offset ±hintOffset）会被键盘顶部裁掉。 */
val LocalSwipeHintCorner = staticCompositionLocalOf { false }

/** 键面提示放大系数：1f=手机；平板为 1.35f（键盘根层提供）。驱动上滑提示字号/加深/
 *  角标内边距、字母加粗与 tap 气泡缺省。键组件统一读取本 Local，布局自由自定义时
 *  任何键（字母/退格/空格等）的提示样式都随设备档一致变化。 */
val LocalHintExtraScale = staticCompositionLocalOf { 1f }

/** 用户设置的键盘主字符缩放（1f = 100%）。 */
internal val LocalKeyFontScale = staticCompositionLocalOf { 1f }

/** 按键圆角半径，由各布局在根层通过 CompositionLocalProvider 提供。
 *  独立于 shadow.shape_radius，为统一配置化而设。 */
val LocalKeyCornerRadius = staticCompositionLocalOf { 8.dp }

val LocalGlassKeyAlpha = staticCompositionLocalOf { 1f }
val LocalGlassKeysEnabled = staticCompositionLocalOf { false }

internal fun capGlassKeyAlpha(color: Color, limit: Float, enabled: Boolean): Color {
    val alphaLimit = limit.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
    return if (enabled && color.alpha > alphaLimit) color.copy(alpha = alphaLimit) else color
}

@Composable
internal fun glassFill(color: Color): Color =
    capGlassKeyAlpha(color, LocalGlassKeyAlpha.current, LocalGlassKeysEnabled.current)

@Composable
internal fun Modifier.glassRim(shape: Shape): Modifier {
    if (!LocalGlassKeysEnabled.current || LocalGlassKeyAlpha.current >= 0.99f) return this
    val strength = if (com.kingzcheung.xime.settings.KeysConfigHelper.isKeyboardGlassConfigured()) {
        com.kingzcheung.xime.settings.KeysConfigHelper.getKeyboardGlass().key.rim.coerceIn(0f, 1f)
    } else 0.6f
    if (strength <= 0f) return this
    // 顶边迎光、底边保留余光，宽键沿水平方向保持一致亮度。
    val edge = Brush.verticalGradient(
        0.00f to Color.White.copy(alpha = 0.40f * strength),
        0.16f to Color.White.copy(alpha = 0.06f * strength),
        0.50f to Color.Transparent,
        0.85f to Color.White.copy(alpha = 0.03f * strength),
        1.00f to Color.White.copy(alpha = 0.17f * strength),
    )
    return border(BorderStroke(0.85.dp, edge), shape)
}


/** 按键内容随按键实际高度放大；手机尺寸下保持原字号。 */
internal fun adaptiveKeyContentScale(
    keyHeightDp: Float,
    referenceHeightDp: Float = 56f,
): Float {
    if (!keyHeightDp.isFinite() || keyHeightDp <= 0f) return 1f
    return (keyHeightDp / referenceHeightDp).coerceIn(1f, 1.5f)
}

/** 滑动提示在大按键上比主字符增长稍快，避免视觉上仍然偏小。 */
internal fun adaptiveHintScale(contentScale: Float): Float =
    (1f + (contentScale - 1f) * 1.5f).coerceIn(1f, 1.7f)

/** 气泡跟随提示放大，但略微收敛，避免在平板上显得过重。 */
internal fun adaptiveBubbleScale(contentScale: Float): Float =
    adaptiveHintScale(contentScale).coerceAtMost(1.5f)

/** 主字符放大时同步拉开上下提示，手机尺寸下保持原来的 14dp 间距。 */
internal fun adaptiveHintOffsetDp(contentScale: Float): Float =
    (14f + (contentScale - 1f) * 25f).coerceIn(14f, 24f)

/**
 * 是否应由按键接管横向滑动、抑制父层光标手势。
 *
 * 仅当该键配置了左/右滑（[hasHorizontalSwipe]），且本次拖动为横向主导并超过 [horizontalThreshold]。
 * 阈值应低于父层光标手势激活阈值（60dp），以确保配置了左右滑的键优先接管横向滑动；
 * 未配置左右滑的键始终返回 false，横向滑动仍用于移动光标。
 */
internal fun shouldSuppressCursorMove(
    hasHorizontalSwipe: Boolean,
    dragOffsetX: Float,
    dragOffsetY: Float,
    horizontalThreshold: Float,
): Boolean = hasHorizontalSwipe &&
    abs(dragOffsetX) > abs(dragOffsetY) &&
    abs(dragOffsetX) > horizontalThreshold

/**
 * 按下态键帽底色。
 *
 * 深色主题下叠加提亮、浅色主题下叠加压暗，两种主题都能形成清晰对比；
 * 直接统一压暗在深色键面上几乎不可见（这是此前反馈「按键反馈很弱」的主因）。
 */
internal fun pressBorderColor(base: Color): Color {
    val lum = 0.299f * base.red + 0.587f * base.green + 0.114f * base.blue
    // 与 pressOverlay 相反方向：浅键压暗描边、深键提亮描边，确保始终有对比
    return if (lum < 0.5f) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.35f)
}

internal fun pressOverlay(base: Color): Color {
    val lum = 0.299f * base.red + 0.587f * base.green + 0.114f * base.blue
    return if (lum < 0.5f) {
        // 深色键面：向白色混合，提亮约 18%
        Color(
            red = (base.red + (1f - base.red) * 0.18f).coerceIn(0f, 1f),
            green = (base.green + (1f - base.green) * 0.18f).coerceIn(0f, 1f),
            blue = (base.blue + (1f - base.blue) * 0.18f).coerceIn(0f, 1f),
            alpha = base.alpha,
        )
    } else {
        // 浅色键面：压暗约 22%，比原先的 10%~20% 更明显
        Color(
            red = (base.red * 0.78f).coerceIn(0f, 1f),
            green = (base.green * 0.78f).coerceIn(0f, 1f),
            blue = (base.blue * 0.78f).coerceIn(0f, 1f),
            alpha = base.alpha,
        )
    }
}

/**
 * 统一的按键按下底色。
 *
 * Gboard 的 SoftKeyView 对所有键型（字母/功能/空格/符号）走同一条 setPressed 状态机，
 * 反馈由键帽背景的 state_pressed 决定，不存在"某些键是缩透明、某些键是加深"的差异。
 * 这里提供唯一入口，全部键区共用，避免空格/符号/T9 等分支各自叠加透明度导致手感不一。
 */
/** 主题按压高亮色；null = 按键帽亮度自动推导（旧主题行为）。 */
val LocalKeyPressHighlightColor = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }

/** 按下态底色覆盖：一般按键（字母/数字）按下时直接取键盘背景色；null = 走默认推导。 */
val LocalKeyPressedBackgroundColor = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }

/** 按压态键帽色：主题色作为半透明叠加层盖在键帽本色上，保留功能键/强调键自身的色相。 */
internal fun pressedKeyColor(base: Color, highlight: Color?): Color =
    if (highlight == null) keyPressedColor(base) else highlight.compositeOver(base)

internal fun keyPressedColor(base: Color): Color {
    // 透明底（列表面板里的条目格）没有可压暗的颜色，按下时给一层中性状态色，
    // 否则 pressOverlay(Transparent) 仍是透明——按压反馈会彻底消失。
    if (base.alpha < 0.01f) {
        return Color.Black.copy(alpha = 0.12f)
    }
    return pressOverlay(base)
}

/** 按下缩放：Gboard 的按压回弹幅度（太大显得抖动，太小看不出来）。 */
internal const val KEY_PRESS_SCALE = 0.95f
internal const val KEY_PRESS_IN_MS = 55
internal const val KEY_PRESS_OUT_MS = 120

/**
 * 统一的按键按下修饰符（缩放 + 底色 + 描边）。
 *
 * Gboard 的 SoftKeyView 对字母/功能/空格/符号/T9 全部走同一条 setPressed 状态机，
 * 反馈完全一致。原先只有字母键有缩放和描边，空格/符号/T9/手写只有透明度变化，
 * 造成"不同键区手感不一样"。所有键区统一调用本修饰符即可收敛。
 */
@Composable
internal fun Modifier.keyPressFeedback(
    isPressed: Boolean,
    baseColor: Color,
    shape: Shape,
): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !com.kingzcheung.xime.ui.theme.MinimalPowerMode.enabled) KEY_PRESS_SCALE else 1f,
        animationSpec = tween(
            durationMillis = if (isPressed) KEY_PRESS_IN_MS else KEY_PRESS_OUT_MS,
            easing = FastOutSlowInEasing,
        ),
        label = "keyPressFeedbackScale",
    )
    val bgColor = if (isPressed) LocalKeyPressedBackgroundColor.current
        ?: pressedKeyColor(baseColor, LocalKeyPressHighlightColor.current)
    else baseColor
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        // 必须带 shape：按下时 graphicsLayer 会把背景缩到 0.95，若背景是矩形，
        // 缩小后的直角会落到外层圆角 clip 之内，宽键（空格）就会露出直棱、看起来变方。
        .then(
            // 透明底（候选行等覆盖在面板上的条目）不绘制键帽背景图，否则每条会叠一张键帽
            if (baseColor == Color.Transparent) Modifier.background(bgColor, shape)
            else Modifier.keyFaceBackground(color = bgColor, isPressed = isPressed)
        )
        .then(
            // Gboard 按下只提亮键面、不描边（SoftKeyView 靠背景 state_pressed 表达）；
            // 经典样式保留高对比描边，便于浅色主题下辨认。
            // Gboard 按下只提亮键面、不描边（SoftKeyView 靠背景 state_pressed 表达）
            if (false) {
                Modifier.border(1.5.dp, pressBorderColor(baseColor), shape)
            } else Modifier
        )
}

data class SwipeState(
    val isSwiping: Boolean = false,
    val swipeText: String? = null,
    val isSwipeDown: Boolean = false,
    val charInfos: List<CharInfo> = emptyList(),
    val isPressed: Boolean = false,
    val pressedText: String? = null,
    /** 字母键按压气泡：画成圆形（与长按单项气泡同形）。 */
    val isLetterPress: Boolean = false,
    val isDanger: Boolean = false,
    // 长按弹出选择
    val isLongPress: Boolean = false,
    val longPressItems: List<String> = emptyList(),
    val selectedLongPressIndex: Int = 0,
    val longPressDrawableIds: List<Int> = emptyList(),
    /** 长按气泡每行列数；0 = 单行铺满（兼容旧调用）。 */
    val longPressColumns: Int = 0,
    /** 长按按下点（键盘根坐标 x）：气泡按手指位置摆放，右侧按键也能向左/右双向选择。 */
    val longPressAnchorX: Float = 0f,
)

/**
 * 长按气泡的换行阈值与最大列数。
 *
 * 字母变音候选最多 9 项，保持单行；句号键的中英文符号各 15/16 项，
 * 超过阈值后均分两行（15 → 8+7，16 → 8+8），与配置顺序一致。
 */
internal const val LONG_PRESS_MAX_COLUMNS = 8
internal const val LONG_PRESS_WRAP_THRESHOLD = 10

internal fun longPressColumns(itemCount: Int): Int {
    if (itemCount <= 0) return 1
    if (itemCount <= LONG_PRESS_WRAP_THRESHOLD) return itemCount
    return ((itemCount + 1) / 2).coerceAtMost(LONG_PRESS_MAX_COLUMNS)
}

internal fun longPressRows(itemCount: Int, columns: Int = longPressColumns(itemCount)): Int {
    if (itemCount <= 0 || columns <= 0) return 1
    return (itemCount + columns - 1) / columns
}

/**
 * 长按气泡单元格宽度：至少与按键同宽；文字标签（如「悬浮模式」）较宽时按实测文字加内边距撑开，
 * 与 [SwipeBubble] 的绘制宽度同源，避免气泡文字重叠、选中位置错位。
 */
internal fun longPressCellWidthPx(
    items: List<String>,
    keyWidthPx: Float,
    textSizePx: Float,
    paddingPx: Float,
    measureText: Boolean = true,
): Float {
    if (!measureText || items.isEmpty()) return keyWidthPx
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = textSizePx
        typeface = AppFonts.keyLabelTypeface
        isFakeBoldText = true
    }
    val maxTextWidth = items.maxOf { paint.measureText(it) }
    return maxOf(keyWidthPx, maxTextWidth + paddingPx * 2f)
}

/** 长按气泡主体左缘：让手指落在第一格中心；靠近屏幕边缘时整体钳制。 */
internal fun longPressBodyLeft(
    anchorX: Float,
    bodyWidthPx: Float,
    columns: Int,
    keyboardWidthPx: Float,
    marginPx: Float,
): Float {
    val cell = (bodyWidthPx / columns.coerceAtLeast(1)).coerceAtLeast(1f)
    val maxLeft = keyboardWidthPx - marginPx - bodyWidthPx
    return (anchorX - cell / 2f).coerceIn(marginPx, maxOf(marginPx, maxLeft))
}

/**
 * 长按气泡选中项：手指在气泡网格中的绝对位置选列，向上拖动选行。
 * [touchXInRoot] / [anchorX] 均为键盘根坐标；气泡按 [anchorX] 摆放，因此右侧按键
 * 初始高亮就在手指附近，向左/右都有可移动空间。
 */
internal fun longPressIndexAt(
    touchXInRoot: Float,
    anchorX: Float,
    deltaY: Float,
    cellWidthPx: Float,
    rowHeightPx: Float,
    itemCount: Int,
    keyboardWidthPx: Float,
    marginPx: Float,
    bubbleGapPx: Float = 0f,
    /** 默认选中行：手指尚未纵向移动时保持该行，横向滑动只换列。 */
    initialRow: Int? = null,
): Int {
    if (itemCount <= 1) return 0
    val columns = longPressColumns(itemCount)
    val rows = longPressRows(itemCount, columns)
    val bodyWidth = minOf(cellWidthPx * columns, keyboardWidthPx - marginPx * 2f).coerceAtLeast(1f)
    val effectiveCell = (bodyWidth / columns).coerceAtLeast(1f)
    val bodyLeft = longPressBodyLeft(anchorX, bodyWidth, columns, keyboardWidthPx, marginPx)
    val col = ((touchXInRoot - bodyLeft) / effectiveCell).toInt().coerceIn(0, columns - 1)
    // 气泡画在按键上方：最下面一行贴着按键、最上面一行离手指最远。
    // 手指一移动就按它到气泡底部的距离算行号——向下移动（离气泡更远）落在最近的一行，
    // 继续向上移动逐行上移；只有手指完全没动时才用初始行，
    // 否则「向下滑想选第二行」会被判成没动、一直停在第 0 行。
    val row = if (rows > 1 && rowHeightPx > 0f) {
        if (deltaY == 0f) {
            initialRow?.coerceIn(0, rows - 1) ?: 0
        } else {
            val fromBottom = (maxOf(-deltaY - bubbleGapPx, 0f) / rowHeightPx).toInt()
                .coerceIn(0, rows - 1)
            rows - 1 - fromBottom
        }
    } else {
        0
    }
    return (row * columns + col).coerceIn(0, itemCount - 1)
}

private val shadowColorCache = HashMap<Color, Color>()

/** 按键描边色：浅色键用淡黑、深色键用淡白，替代原先键底偏移阴影。 */
internal fun keyOutlineColor(backgroundColor: Color): Color =
    if (backgroundColor.luminance() > 0.5f) {
        Color.Black.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.10f)
    }

/**
 * 按键描边（替代底部阴影）：在内容绘制完成后沿键形描 1dp 内边线。
 * 放在原有 shadowModifier 的位置即可，无需调整各键的 clip/background 顺序。
 */
internal fun Modifier.keyOutline(
    enabled: Boolean,
    cornerRadius: Dp,
    color: Color,
): Modifier = if (!enabled) this else drawWithContent {
    drawContent()
    drawRoundRect(
        color = color,
        topLeft = Offset.Zero,
        size = size,
        cornerRadius = CornerRadius(cornerRadius.toPx()),
        style = Stroke(width = 1.dp.toPx()),
    )
}

internal fun crispShadowColor(backgroundColor: Color): Color {
    return shadowColorCache.getOrPut(backgroundColor) {
        val r = backgroundColor.red
        val g = backgroundColor.green
        val b = backgroundColor.blue
        val maxChroma = maxOf(r, g, b) - minOf(r, g, b)
        val luminance = 0.299f * r + 0.587f * g + 0.114f * b
        if (maxChroma > 0.05f) {
            Color(r * 0.95f, g * 0.95f, b * 0.95f, backgroundColor.alpha)
        } else if (luminance > 0.5f) {
            Color.Black.copy(alpha = 0.10f)
        } else {
            Color.White.copy(alpha = 0.12f)
        }
    }
}

/**
 * TalkBack 无障碍语义层：合并子节点为单一可聚焦按键、Button 角色、双击激活走语义 onClick。
 *
 * 语义动作与组件内的 pointerInput 手势互不影响——明眼用户触摸路径零变化；
 * TalkBack 双击执行 [tap]（绑定组件最新的 onClick）。语义配置只在组合期构建，
 * 不进入渲染路径、不产生额外重组；[description]/[state] 缺省时靠子 Text 自然朗读。
 */
internal fun Modifier.keySemantics(
    description: String?,
    state: String?,
    tap: () -> Unit,
): Modifier = semantics(mergeDescendants = true) {
    role = Role.Button
    if (description != null) contentDescription = description
    if (state != null) stateDescription = state
    onClick { tap(); true }
}

@Composable
fun KeyButton(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    swipeText: String? = null,
    swipeDownText: String? = null,
    onSwipe: ((String) -> Unit)? = null,
    onSwipeDown: ((String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState) -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    /** 长按回调（含震动反馈），点按仍走 [onClick] */
    onLongClick: (() -> Unit)? = null,
    /** 右上角角标文字（如 T9 数字键的数字浮标） */
    badgeText: String? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** TalkBack 朗读描述；缺省时靠键面 Text 朗读（字母/文本键无需传） */
    a11yDescription: String? = null,
    /** TalkBack 状态播报（如 Shift 的"大写锁定"） */
    a11yState: String? = null,
) {
    var isPressed by remember { mutableStateOf(false) }
    var dragOffsetX by remember { mutableStateOf(0f) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    var hasTriggeredSwipeUp by remember { mutableStateOf(false) }
    var hasTriggeredSwipeDown by remember { mutableStateOf(false) }
    var isSwiping by remember { mutableStateOf(false) }
    var isSwipeDown by remember { mutableStateOf(false) }
    var longPressActivated by remember { mutableStateOf(false) }
    var dragActivated by remember { mutableStateOf(false) }
    
    val density = LocalDensity.current
    val glideCtxLocal = com.kingzcheung.xime.glide.LocalGlideContext.current
    val view = LocalView.current
    val keyFontFamily = AppFonts.keyFontFamily
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val swipeUpThreshold = with(density) { (-50).dp.toPx() }
    val swipeDownThreshold = with(density) { 50.dp.toPx() }
    val bubbleShowThresholdUp = swipeUpThreshold
    val bubbleShowThresholdDown = swipeDownThreshold
    // 水平位移超过该值视为横向手势（如键盘区滑动移动光标），不再触发点击。
    // 与 KeyboardView 光标手势激活阈值（activationThresholdPx = 60dp）对齐，
    // 消除 30~60dp 位移区间"点击被取消但光标手势未激活"的死区（打字吃键）。
    val horizontalClickCancelThreshold = with(density) { 60.dp.toPx() }
    // 父层光标手势已接管横向滑动时，本键不再判定点击（否则会"移动光标 + 打出一个字母"）
    val cursorGestureActive = LocalCursorGestureActive.current

    // Gboard 键面是扁平的（不描边、无底部阴影层）；经典样式沿用用户的 shadow 设置。
    val shadowModifier = remember(shadowEnabled, shadowShapeRadius, backgroundColor) {
        Modifier.keyOutline(
            enabled = false, // Gboard 键面扁平：不描边
            cornerRadius = shadowShapeRadius,
            color = keyOutlineColor(backgroundColor),
        )
    }
    val keyCornerRadius = LocalKeyCornerRadius.current
    val keyClipShape = remember(keyCornerRadius) { RoundedCornerShape(keyCornerRadius) }
    
    // 辅助函数：生成更深的颜色（混合黑色）
    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }

    // 按下时的键帽缩放：统一常量（Gboard 的按压回弹幅度）
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !com.kingzcheung.xime.ui.theme.MinimalPowerMode.enabled) KEY_PRESS_SCALE else 1f,
        animationSpec = tween(
            durationMillis = if (isPressed) KEY_PRESS_IN_MS else KEY_PRESS_OUT_MS,
            easing = FastOutSlowInEasing,
        ),
        label = "keyPressScale",
    )
    
        Box(
            modifier = modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .onGloballyPositioned { coordinates ->
                    // 双拼分号韵母键：注册进滑动几何，滑动经过时解码为 ing
                    if (glideCtxLocal.enabled && text == ";") {
                        val b = coordinates.boundsInRoot()
                        glideCtxLocal.registry?.register(
                            com.kingzcheung.xime.glide.GlideKey(
                                id = "k_semicolon", code = ";",
                                rect = com.kingzcheung.xime.glide.GlideKeyRect(b.left, b.top, b.right, b.bottom),
                            )
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            dragActivated = true
                            isPressed = true
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                            hasTriggeredSwipeUp = false
                            hasTriggeredSwipeDown = false
                            isSwiping = false
                            isSwipeDown = false
                        },
                        onDragEnd = {
                            val shouldClick = !cursorGestureActive.value &&
                            !hasTriggeredSwipeUp && !hasTriggeredSwipeDown &&
                            abs(dragOffsetX) < horizontalClickCancelThreshold
                            if (shouldClick) {
                                currentOnClick()
                            }
                            isPressed = false
                            currentOnRelease?.invoke()
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                            hasTriggeredSwipeUp = false
                            hasTriggeredSwipeDown = false
                            isSwiping = false
                            isSwipeDown = false
                            longPressActivated = false
                            dragActivated = false
                            onSwipeStateChange?.invoke(SwipeState(false, null, false))
                        },
                        onDragCancel = {
                            isPressed = false
                            currentOnRelease?.invoke()
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                            hasTriggeredSwipeUp = false
                            hasTriggeredSwipeDown = false
                            isSwiping = false
                            isSwipeDown = false
                            dragActivated = false
                            onSwipeStateChange?.invoke(SwipeState(false, null, false))
                        },
                        onDrag = { change, dragAmount ->
                            dragOffsetX += dragAmount.x
                            dragOffsetY += dragAmount.y
                            
                            if (dragOffsetY < 0) {
                                if (abs(dragOffsetY) > abs(dragOffsetX) * 1.1f) {
                                    val shouldShowBubble = dragOffsetY < bubbleShowThresholdUp && swipeText != null
                                    if (shouldShowBubble != isSwiping) {
                                        isSwiping = shouldShowBubble
                                        isSwipeDown = false
                                        onSwipeStateChange?.invoke(SwipeState(shouldShowBubble, swipeText, false))
                                    }
                                    
                                    // 触发只看回调绑定，不依赖提示文本（与 SwipeableKeyButton 同规则）
                                    if (dragOffsetY < swipeUpThreshold && !hasTriggeredSwipeUp && onSwipe != null) {
                                        hasTriggeredSwipeUp = true
                                        onSwipe(swipeText ?: "")
                                    }
                                }
                            } else if (dragOffsetY > 0) {
                                if (dragOffsetY > abs(dragOffsetX) * 1.1f) {
                                    val shouldShowBubble = dragOffsetY > bubbleShowThresholdDown && swipeDownText != null
                                    if (shouldShowBubble != isSwipeDown) {
                                        isSwipeDown = shouldShowBubble
                                        isSwiping = shouldShowBubble
                                        onSwipeStateChange?.invoke(SwipeState(shouldShowBubble, swipeDownText, true))
                                    }
                                    
                                    // 触发只看回调绑定，不依赖提示文本（与 SwipeableKeyButton 同规则）
                                    if (dragOffsetY > swipeDownThreshold && !hasTriggeredSwipeDown && onSwipeDown != null) {
                                        hasTriggeredSwipeDown = true
                                        onSwipeDown(swipeDownText ?: "")
                                    }
                                }
                            }
                        }
                    )
                }
                .pointerInput(currentOnLongClick != null) {
                    if (currentOnLongClick == null) {
                        // 容差点击：不因指针漂出键格（isOutOfBounds）而取消，见 detectTolerantTapGestures
                        detectTolerantTapGestures(
                            onPress = {
                                isPressed = true
                                onPress?.invoke()
                            },
                            onPressEnd = { released ->
                                // 位移/消费导致的取消：保留按压效果，由 onDragEnd/onDragCancel 统一清理，
                                // 避免快速打字时按压反馈提前消失（无气泡感）。
                                if (released || !dragActivated) {
                                    isPressed = false
                                    currentOnRelease?.invoke()
                                }
                            },
                            onTap = {
                                if (!dragActivated && !hasTriggeredSwipeUp && !hasTriggeredSwipeDown) currentOnClick()
                            }
                        )
                    } else {
                        detectTolerantTapGestures(
                            onPress = {
                                isPressed = true
                                longPressActivated = false
                                onPress?.invoke()
                            },
                            onPressEnd = { released ->
                                if (released || !dragActivated) {
                                    isPressed = false
                                    currentOnRelease?.invoke()
                                }
                            },
                            onTap = {
                                if (!dragActivated && !hasTriggeredSwipeUp && !hasTriggeredSwipeDown && !longPressActivated) {
                                    currentOnClick()
                                }
                                longPressActivated = false
                            },
                            onLongPress = {
                                longPressActivated = true
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                currentOnLongClick?.invoke()
                            }
                        )
                    }
                }
            .padding(LocalKeyVisualPadding.current)
            .then(shadowModifier)
            // Gboard 风格按下反馈：键帽轻微缩小 + 加深，形成「按下去」的物理感。
            // 只靠 10%~20% 变暗在浅色主题下几乎看不出来，容易误触而不自知。
            .graphicsLayer {
                val s = pressScale
                scaleX = s
                scaleY = s
            }
            .clip(keyClipShape)
            .keyFaceBackground(
                color = glassFill(when {
                    isPressed -> LocalKeyPressedBackgroundColor.current ?: pressOverlay(backgroundColor)
                    isHighlighted -> backgroundColor.copy(alpha = 0.8f)
                    else -> backgroundColor
                }),
                isPressed = isPressed,
                isHighlighted = isHighlighted,
            )
            .glassRim(keyClipShape)
            // 按下描边：Gboard 只有键面提亮、不描边；经典样式保留高对比描边，
            // 让浅色主题白键也能一眼看出「确实按到了」。
            .then(
                if (false) { // Gboard 按下不描边
                    Modifier.border(
                        width = 1.5.dp,
                        color = pressBorderColor(backgroundColor),
                        shape = keyClipShape,
                    )
                } else Modifier
            )
            .keySemantics(a11yDescription, a11yState) { currentOnClick() },
        contentAlignment = Alignment.Center
    ) {
        val fontScale = LocalKeyFontScale.current
        val baseFontSize = if (fontSize != null &&
            fontSize != androidx.compose.ui.unit.TextUnit.Unspecified
        ) {
            fontSize.value
        } else if (text.length > 2) 14f else 16f
        Text(
            text = text,
            color = textColor,
            fontSize = (baseFontSize * fontScale).sp,
            fontWeight = if (text.length > 2) FontWeight.Medium else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
            fontFamily = keyFontFamily
        )
        
        if (!swipeText.isNullOrEmpty()) {
            val displayText = if (swipeText.length <= 4) swipeText else swipeText.take(4)
            Text(
                text = displayText,
                color = textColor.copy(alpha = 0.5f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.offset(y = (-14).dp),
                fontFamily = keyLabelFontFamily
            )
        }
        
        if (badgeText != null) {
            Text(
                text = badgeText,
                color = textColor.copy(alpha = 0.5f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp),
                fontFamily = keyLabelFontFamily
            )
        }
    }
}

@Composable
fun SwipeableKeyButton(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    layoutMode: ButtonLayout = ButtonLayout.STANDARD,
    icon: Painter? = null,
    iconSize: Dp = 20.dp,
    /**
     * 按下键帽气泡文本；null = 不弹按压气泡（键配置 `tap.bubble: false`）。
     * 缺省跟随键面文本，与改动前行为一致。
     */
    pressText: String? = text,
    swipeText: String? = null,
    swipeDownText: String? = null,
    /** 下滑文本显示在按键上（气泡为空，用于 display:key） */
    swipeDownKeyLabel: String? = null,
    /** 上滑文本显示在按键上（气泡则为空，用于 display:bubble） */
    swipeUpKeyLabel: String? = null,
    /** 左滑键面提示（画在键左缘、垂直居中；空串 = 显式不画，用于 display:bubble） */
    swipeLeftKeyLabel: String? = null,
    /** 右滑键面提示（画在键右缘、垂直居中；空串 = 显式不画，用于 display:bubble） */
    swipeRightKeyLabel: String? = null,
    onSwipe: ((String) -> Unit)? = null,
    onSwipeDown: ((String) -> Unit)? = null,
    /** 左/右滑动作；配置任一后该键横向滑动即接管，自动放弃父层光标手势。 */
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    onLongPressSelect: ((String) -> Unit)? = null,
    longPressItems: List<String>? = null,
    /** 长按气泡默认选中下标；null = 按手指位置（句号键配置为第二行倒数第二个）。 */
    longPressDefaultIndex: Int? = null,
    longPressDrawableIds: List<Int>? = null,
    /** 右上角角标文字（如 T9 数字键的数字浮标） */
    badgeText: String? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    swipeFontSize: androidx.compose.ui.unit.TextUnit = 9.sp,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** TalkBack 朗读描述；缺省时靠键面 Text 朗读 */
    a11yDescription: String? = null,
    /** TalkBack 状态播报 */
    a11yState: String? = null,
) {
    var isPressed by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    var hasTriggeredSwipeUp by remember { mutableStateOf(false) }
    var hasTriggeredSwipeDown by remember { mutableStateOf(false) }
    var hasTriggeredSwipeLeft by remember { mutableStateOf(false) }
    var hasTriggeredSwipeRight by remember { mutableStateOf(false) }
    var dragOffsetX by remember { mutableStateOf(0f) }
    var isSwiping by remember { mutableStateOf(false) }
    var isSwipeDown by remember { mutableStateOf(false) }
    var buttonBounds by remember { mutableStateOf(Rect(0f, 0f, 0f, 0f)) }
    var dragActivated by remember { mutableStateOf(false) }
    // 本次手势的横向净位移峰值（父层光标手势同口径），达到阈值即判为横向滑动
    var gesturePeakDx by remember { mutableStateOf(0f) }
    // 本次手势是否已产出点击（点击分支与拖拽兜底共用出口，先到者生效）
    var clickEmitted by remember { mutableStateOf(false) }
    // 按键坐标日志：记录本次按下的局部坐标（相邻键纠错数据采集，关闭时零开销）
    var lastPressOffset by remember { mutableStateOf(Offset.Zero) }
    
    val currentText by rememberUpdatedState(text)
    val currentSwipeText by rememberUpdatedState(swipeText)
    val currentSwipeDownText by rememberUpdatedState(swipeDownText)
    val currentOnSwipe by rememberUpdatedState(onSwipe)
    val currentOnSwipeDown by rememberUpdatedState(onSwipeDown)
    val currentOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val currentOnSwipeRight by rememberUpdatedState(onSwipeRight)
    val currentOnSwipeStateChange by rememberUpdatedState(onSwipeStateChange)
    val currentPressText by rememberUpdatedState(pressText)
    // 字母键（单字符字母）的按压气泡画成圆形；功能键/标点保持胶囊。
    val pressBubbleCircular = pressText?.let { it.length == 1 && it[0].isLetter() } == true
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPressSelect by rememberUpdatedState(onLongPressSelect)
    val currentLongPressItems by rememberUpdatedState(longPressItems)
    val currentLongPressDrawableIds by rememberUpdatedState(longPressDrawableIds)
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val longPressBubbleDelayMs = SettingsPreferences.getLongPressBubbleDelayMs(LocalContext.current)
    
    val density = LocalDensity.current
    val verticalThreshold = GestureThresholds.vertical(buttonBounds.height, density.density)
    val horizontalThreshold = GestureThresholds.horizontal(buttonBounds.width, density.density)
    val swipeUpThreshold = -verticalThreshold
    val swipeDownThreshold = verticalThreshold
    val bubbleShowThresholdUp = swipeUpThreshold
    val bubbleShowThresholdDown = swipeDownThreshold
    // 水平位移超过该值视为横向手势（如键盘区滑动移动光标），不再触发点击。
    // 与 KeyboardView 光标手势激活阈值（activationThresholdPx = 60dp）对齐，
    // 消除 30~60dp 位移区间"点击被取消但光标手势未激活"的死区（打字吃键）。
    val horizontalClickCancelThreshold = with(density) { 60.dp.toPx() }
    // 左/右滑触发阈值
    val swipeLeftThreshold = -horizontalThreshold
    val swipeRightThreshold = horizontalThreshold
    // 横向接管阈值：低于父层光标手势激活阈值（60dp），使配置了左右滑的键优先接管横向滑动
    val horizontalSwipeSuppressThreshold = with(density) { 30.dp.toPx() }
    val suppressCursorMove = LocalSuppressCursorMove.current
    val glideCtxLocal = com.kingzcheung.xime.glide.LocalGlideContext.current

    /**
     * 本次手势的唯一点击出口：点击分支与拖拽兜底共用，先到者生效。
     * 只有被判成滑动（含 `action: none`）或横向光标手势时才不点击。
     */
    fun emitClick(atX: Float, atY: Float) {
        if (clickEmitted) return
        // 已升级为滑动的本次手势不得补点击；普通点按（未升级）照常上屏
        if (glideCtxLocal.enabled && glideCtxLocal.controller?.isGliding == true) return
        // 被判成滑动（含 action: none）或横向光标手势时本就不该上屏
        val swiped = hasTriggeredSwipeUp || hasTriggeredSwipeDown ||
            hasTriggeredSwipeLeft || hasTriggeredSwipeRight
        if (swiped || gesturePeakDx >= horizontalClickCancelThreshold) return
        clickEmitted = true
        KeyTapLogger.recordTap(currentText, atX, atY, buttonBounds, density.density)
        currentOnClick()
    }

    // Gboard 键面是扁平的（不描边、无底部阴影层）；经典样式沿用用户的 shadow 设置。
    val shadowModifier = remember(shadowEnabled, shadowShapeRadius, backgroundColor) {
        Modifier.keyOutline(
            enabled = false, // Gboard 键面扁平：不描边
            cornerRadius = shadowShapeRadius,
            color = keyOutlineColor(backgroundColor),
        )
    }
    val keyCornerRadius = LocalKeyCornerRadius.current
    val keyClipShape = remember(keyCornerRadius) { RoundedCornerShape(keyCornerRadius) }
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    val keyFontFamily = AppFonts.keyFontFamily

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .pointerInput(glideCtxLocal.enabled) {
                detectDragGestures(
                    onDragStart = {
                        dragActivated = true
                        isPressed = true
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        gesturePeakDx = 0f
                        clickEmitted = false
                        hasTriggeredSwipeUp = false
                        hasTriggeredSwipeDown = false
                        hasTriggeredSwipeLeft = false
                        hasTriggeredSwipeRight = false
                        isSwiping = false
                        isSwipeDown = false
                    },
                    onDragEnd = {
                        // 兜底点击（点击分支也会调用同一出口，重复调用无副作用）
                        emitClick(lastPressOffset.x, lastPressOffset.y)
                        isPressed = false
                        currentOnRelease?.invoke()
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        hasTriggeredSwipeUp = false
                        hasTriggeredSwipeDown = false
                        hasTriggeredSwipeLeft = false
                        hasTriggeredSwipeRight = false
                        isSwiping = false
                        isSwipeDown = false
                        dragActivated = false
                        currentOnSwipeStateChange?.invoke(SwipeState(false, null, false, emptyList(), false, null), buttonBounds)
                    },
                    onDragCancel = {
                        // 拖拽被取消也要兜底点击，否则"轻微位移触发拖拽 → 被父层/系统取消"会静默丢键；
                        // 已触发滑动或横向光标手势时由 emitClick 否决
                        emitClick(lastPressOffset.x, lastPressOffset.y)
                        isPressed = false
                        currentOnRelease?.invoke()
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        hasTriggeredSwipeUp = false
                        hasTriggeredSwipeDown = false
                        hasTriggeredSwipeLeft = false
                        hasTriggeredSwipeRight = false
                        isSwiping = false
                        isSwipeDown = false
                        dragActivated = false
                        currentOnSwipeStateChange?.invoke(SwipeState(false, null, false, emptyList(), false, null), buttonBounds)
                    },
                    onDrag = { change, dragAmount ->
                        // 滑动输入期间不执行方向动作/气泡/长按，也不累积点击判定
                        if (glideCtxLocal.enabled && glideCtxLocal.controller?.isCapturing == true) return@detectDragGestures
                        dragOffsetX += dragAmount.x
                        dragOffsetY += dragAmount.y
                        // 横向净位移峰值（横向分量占优时），与父层光标手势同口径
                        val peakDx = change.position.x - lastPressOffset.x
                        val peakDy = change.position.y - lastPressOffset.y
                        if (abs(peakDx) > abs(peakDy) * 4f) {
                            gesturePeakDx = maxOf(gesturePeakDx, abs(peakDx))
                        }

                        // 配置了左/右滑的键：横向滑动即接管，抑制父层光标手势
                        val onSwipeLeftAction = currentOnSwipeLeft
                        val onSwipeRightAction = currentOnSwipeRight
                        if (shouldSuppressCursorMove(
                                onSwipeLeftAction != null || onSwipeRightAction != null,
                                dragOffsetX, dragOffsetY, horizontalSwipeSuppressThreshold
                            )
                        ) {
                            suppressCursorMove.value = true
                        }
                        if (dragOffsetX < swipeLeftThreshold && !hasTriggeredSwipeLeft && onSwipeLeftAction != null) {
                            hasTriggeredSwipeLeft = true
                            onSwipeLeftAction()
                        }
                        if (dragOffsetX > swipeRightThreshold && !hasTriggeredSwipeRight && onSwipeRightAction != null) {
                            hasTriggeredSwipeRight = true
                            onSwipeRightAction()
                        }

                        if (dragOffsetY < 0) {
                            if (abs(dragOffsetY) > abs(dragOffsetX) * 1.1f) {
                                val shouldShowBubble = dragOffsetY < bubbleShowThresholdUp && currentSwipeText != null
                                if (shouldShowBubble != isSwiping) {
                                    isSwiping = shouldShowBubble
                                    isSwipeDown = false
                                    currentOnSwipeStateChange?.invoke(SwipeState(shouldShowBubble, currentSwipeText, false, emptyList(), false, null), buttonBounds)
                                }
                                
                                // 上滑触发只看回调绑定，不依赖提示文本（swipeText 仅控制气泡/键面提示）：
                                // 提示与手势相互独立，提示是否绘制由按键配置的 display/bubble 决定，
                                // 手势只取决于回调是否绑定，与下滑触发语义一致。
                                val onSwipeValue = currentOnSwipe
                                if (dragOffsetY < swipeUpThreshold && !hasTriggeredSwipeUp && onSwipeValue != null) {
                                    hasTriggeredSwipeUp = true
                                    onSwipeValue(currentSwipeText ?: "")
                                }
                            }
                        } else if (dragOffsetY > 0) {
                            if (dragOffsetY > abs(dragOffsetX) * 1.1f) {
                                val shouldShowBubble = dragOffsetY > bubbleShowThresholdDown && currentSwipeDownText != null
                                if (shouldShowBubble != isSwipeDown) {
                                    isSwipeDown = shouldShowBubble
                                    isSwiping = shouldShowBubble
                                    currentOnSwipeStateChange?.invoke(SwipeState(shouldShowBubble, currentSwipeDownText, true, emptyList(), false, null), buttonBounds)
                                }
                                
                                val swipeDownTextValue = currentSwipeDownText
                                val onSwipeDownValue = currentOnSwipeDown
                                if (dragOffsetY > swipeDownThreshold && !hasTriggeredSwipeDown && onSwipeDownValue != null) {
                                    hasTriggeredSwipeDown = true
                                    onSwipeDownValue(swipeDownTextValue ?: "")
                                }
                            }
                        }
                    }
                )
            }
            .pointerInput(text, currentLongPressItems.isNullOrEmpty()) {
                if (currentLongPressItems.isNullOrEmpty()) {
                    // 容差点击：不因指针漂出键格（isOutOfBounds）而取消，见 detectTolerantTapGestures
                    detectTolerantTapGestures(
                        onPress = { offset ->
                            lastPressOffset = offset
                            isPressed = true
                            // 新手势：重置出口与横向峰值
                            clickEmitted = false
                            gesturePeakDx = 0f
                            currentOnSwipeStateChange?.invoke(SwipeState(isPressed = true, pressedText = currentPressText, isLetterPress = pressBubbleCircular), buttonBounds)
                            currentOnPress?.invoke()
                        },
                        onPressEnd = { released ->
                            if (released || !dragActivated) {
                                isPressed = false
                                currentOnRelease?.invoke()
                                currentOnSwipeStateChange?.invoke(SwipeState(false, null, false, emptyList(), false, null), buttonBounds)
                            }
                            // 取消时不能在松手时立刻补点击：容差点击一旦净位移超过 touch slop 就会取消，
                            // 此时滑动阈值（50dp）还没到，hasTriggeredSwipe* 仍为 false；提前上屏 tap 值后
                            // 还会再执行上滑/下滑动作，表现为「下滑数字键上屏 1!」（issue #1133）。
                            // 点击判定交给拖拽的 onDragEnd/onDragCancel：滑动触发则否决，未触发才补点击。
                        },
                        onTap = { emitClick(lastPressOffset.x, lastPressOffset.y) }
                    )
                    return@pointerInput
                }
                
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 滑动已接管本次手势时不触发长按（保留纯长按功能）
                    if (glideCtxLocal.enabled && glideCtxLocal.controller?.isGliding == true) return@awaitEachGesture
                    isPressed = true
                    // 新手势：重置出口与横向峰值
                    clickEmitted = false
                    gesturePeakDx = 0f
                    lastPressOffset = down.position
                    var localLongPressTriggered = false
                    val downX = down.position.x
                    val items = currentLongPressItems ?: return@awaitEachGesture
                    val columns = longPressColumns(items.size)
                    val bubbleScale = adaptiveBubbleScale(
                        adaptiveKeyContentScale(buttonBounds.height / density.density)
                    )
                    val rowHeightPx = with(density) { KeyboardDimensions.BubbleHeightDown.toPx() } * bubbleScale
                    val marginPx = with(density) { 4.dp.toPx() }
                    val bubbleGapPx = with(density) { 4.dp.toPx() }
                    val keyboardWidthPx = KeyTapLogger.keyboardBounds.width.takeIf { it > 0f }
                        ?: view.width.toFloat()
                    val cellWidthPx = longPressCellWidthPx(
                        items = items,
                        keyWidthPx = buttonBounds.width,
                        textSizePx = with(density) { 16.sp.toPx() } * bubbleScale,
                        paddingPx = with(density) { 6.dp.toPx() } * bubbleScale,
                        measureText = currentLongPressDrawableIds.isNullOrEmpty(),
                    )
                    // 气泡按手指位置摆：右侧按键的长按高亮不再固定在最左格。
                    val anchorX = buttonBounds.left + downX
                    val defaultIndex = longPressDefaultIndex?.coerceIn(0, items.lastIndex)
                    val defaultRow = defaultIndex?.div(columns)
                    var selectedIdx = defaultIndex ?: longPressIndexAt(
                        touchXInRoot = anchorX,
                        anchorX = anchorX,
                        deltaY = 0f,
                        cellWidthPx = cellWidthPx,
                        rowHeightPx = rowHeightPx,
                        itemCount = items.size,
                        keyboardWidthPx = keyboardWidthPx,
                        marginPx = marginPx,
                        bubbleGapPx = bubbleGapPx,
                        initialRow = null,
                    )
                    
                    currentOnSwipeStateChange?.invoke(
                        SwipeState(isPressed = true, pressedText = currentPressText, isLetterPress = pressBubbleCircular), buttonBounds
                    )
                    currentOnPress?.invoke()
                    
                    val longPressJob = scope.launch {
                        delay(longPressBubbleDelayMs.toLong())
                        // 滑动已升级时跳过长按气泡：保留纯长按（手指静止），只抑制滑动过程中的误触发
                        if (glideCtxLocal.enabled && glideCtxLocal.controller?.isGliding == true) return@launch
                        localLongPressTriggered = true
                        // 长按气泡已激活：取消 glide，防止后续横划滑选符号被误解码为滑动输入
                        if (glideCtxLocal.enabled) glideCtxLocal.controller?.onCancel()
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                        currentOnSwipeStateChange?.invoke(
                            SwipeState(
                                isPressed = true,
                                isLongPress = true,
                                longPressItems = items,
                                selectedLongPressIndex = selectedIdx,
                                longPressDrawableIds = currentLongPressDrawableIds ?: emptyList(),
                                longPressColumns = columns,
                                longPressAnchorX = anchorX,
                            ),
                            buttonBounds
                        )
                    }
                    
                    val cancelThresholdPx = with(density) { 5.dp.toPx() }
                    val downY = down.position.y
                    var completed = false
                    // 长按后手指未移动时保持初始选中项（defaultIndex / 手指落点），
                    // 避免英文 k/l 的气泡一出现就被手指列覆盖，长按上屏字母而非括号。
                    var selectionMoved = false
                    
                    try {
                        var lastReportedIdx = -1
                        while (!completed) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            // 抬手只认本指针（也覆盖 ACTION_CANCEL），别的手指抬起不算
                            val isUp = change.changedToUpIgnoreConsumed()
                            val dxFromDown = change.position.x - downX
                            val dyFromDown = change.position.y - downY
                            if (kotlin.math.abs(dxFromDown) > kotlin.math.abs(dyFromDown) * 4f) {
                                gesturePeakDx = maxOf(gesturePeakDx, kotlin.math.abs(dxFromDown))
                            }
                            if (!isUp && change.isConsumed) continue
                            
                            if (!localLongPressTriggered) {
                                val deltaX = change.position.x - downX
                                val deltaY = change.position.y - downY
                                // 5dp 只用于取消长按，不参与点击判定
                                if (kotlin.math.abs(deltaX) > cancelThresholdPx || kotlin.math.abs(deltaY) > cancelThresholdPx) {
                                    longPressJob.cancel()
                                }
                            }
                            
                            if (localLongPressTriggered) {
                                if (!selectionMoved) {
                                    selectionMoved = kotlin.math.abs(dxFromDown) > cancelThresholdPx ||
                                        kotlin.math.abs(dyFromDown) > cancelThresholdPx
                                }
                                if (selectionMoved) {
                                    selectedIdx = longPressIndexAt(
                                        touchXInRoot = buttonBounds.left + change.position.x,
                                        anchorX = anchorX,
                                        deltaY = dyFromDown,
                                        cellWidthPx = cellWidthPx,
                                        rowHeightPx = rowHeightPx,
                                        itemCount = items.size,
                                        keyboardWidthPx = keyboardWidthPx,
                                        marginPx = marginPx,
                                        bubbleGapPx = bubbleGapPx,
                                        initialRow = defaultRow,
                                    )
                                }
                                
                                if (selectedIdx != lastReportedIdx) {
                                    lastReportedIdx = selectedIdx
                                    currentOnSwipeStateChange?.invoke(
                                        SwipeState(
                                            isPressed = true,
                                            isLongPress = true,
                                            longPressItems = items,
                                            selectedLongPressIndex = selectedIdx,
                                            longPressDrawableIds = currentLongPressDrawableIds ?: emptyList(),
                                            longPressColumns = columns,
                                            longPressAnchorX = anchorX,
                                        ),
                                        buttonBounds
                                    )
                                }
                                change.consume()
                            }
                            
                            if (isUp) {
                                completed = true
                                if (localLongPressTriggered) {
                                    val selected = items.getOrNull(selectedIdx)
                                    if (selected != null) {
                                        // 长按已产出选择：本次手势不再补点击
                                        clickEmitted = true
                                        KeyTapLogger.recordTap(selected, downX, downY, buttonBounds, density.density)
                                        currentOnLongPressSelect?.invoke(selected)
                                    }
                                } else {
                                    emitClick(downX, downY)
                                }
                            }
                        }
                    } finally {
                        longPressJob.cancel()
                        isPressed = false
                        currentOnRelease?.invoke()
                        currentOnSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                        // 没等到抬手就结束（协程被重挂/事件缺失）时兜底点击
                        if (!completed) emitClick(lastPressOffset.x, lastPressOffset.y)
                    }
                }
            }
            .onGloballyPositioned { coordinates ->
                buttonBounds = coordinates.boundsInRoot()
                KeyTapLogger.recordKeyGeometry(currentText, buttonBounds)
                // 阶段B：上报物理键矩形（root 坐标）供滑动输入几何快照
                if (glideCtxLocal.enabled && currentText.length == 1 && currentText[0].lowercaseChar() in 'a'..'z') {
                    glideCtxLocal.registry?.register(
                        com.kingzcheung.xime.glide.GlideKey(
                            id = "k_" + buttonBounds.left.toInt() + "_" + buttonBounds.top.toInt(),
                            code = currentText.lowercase(),
                            rect = com.kingzcheung.xime.glide.GlideKeyRect(
                                buttonBounds.left, buttonBounds.top, buttonBounds.right, buttonBounds.bottom),
                        )
                    )
                }
            }
            .padding(LocalKeyVisualPadding.current)
            .then(shadowModifier)
            .clip(keyClipShape)
            .keyFaceBackground(
                color = glassFill(if (isPressed) LocalKeyPressedBackgroundColor.current
                    ?: pressedKeyColor(backgroundColor, LocalKeyPressHighlightColor.current)
                else if (isHighlighted) backgroundColor.copy(alpha = 0.8f)
                else backgroundColor),
                isPressed = isPressed,
                isHighlighted = isHighlighted,
            )
            .glassRim(keyClipShape)
            .keySemantics(a11yDescription, a11yState) { currentOnClick() },
        contentAlignment = if (layoutMode == ButtonLayout.COMPACT) Alignment.TopStart else Alignment.Center
    ) {
        val contentScale = adaptiveKeyContentScale(maxHeight.value)
        val hintScale = adaptiveHintScale(contentScale)
        val hintOffset = adaptiveHintOffsetDp(contentScale).dp
        val hintExtraScale = LocalHintExtraScale.current
        val effectiveSwipeFontSize = (swipeFontSize.value * hintScale * hintExtraScale).sp
        // 平板大键（hintExtraScale > 1）时上标同步加深，对齐 Gboard 数字上标的醒目程度
        val hintAlpha = if (hintExtraScale > 1f) 0.72f else 0.5f

        if (layoutMode == ButtonLayout.COMPACT) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (icon != null) {
                    Icon(
                        painter = icon,
                        contentDescription = text,
                        tint = textColor,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 2.dp, start = 4.dp)
                            .size(iconSize)
                    )
                } else {
                    Text(
                        text = text,
                        color = textColor,
                        fontSize = ((if (fontSize != androidx.compose.ui.unit.TextUnit.Unspecified) fontSize.value else if (text.length > 2) 13f else 16f) * contentScale * LocalKeyFontScale.current).sp,
                        fontWeight = if (text.length > 2) FontWeight.Medium else FontWeight.Normal,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                        lineHeight = 1.sp,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 2.dp, start = 4.dp),
                        fontFamily = keyFontFamily
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .fillMaxHeight()
                        .padding(top = 4.dp, end = 4.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    val swipeUpHint = swipeUpKeyLabel ?: swipeText
                    if (!swipeUpHint.isNullOrEmpty()) {
                        val displayText = if (swipeUpHint.length <= 2) swipeUpHint else swipeUpHint.take(2)
                        Text(
                            text = displayText,
                            color = textColor.copy(alpha = 0.6f),
                            fontSize = effectiveSwipeFontSize,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            lineHeight = 1.sp
                        )
                    }

                    val swipeDownHint = swipeDownKeyLabel
                    if (!swipeDownHint.isNullOrEmpty()) {
                        val hasChinese = swipeDownHint.any { it in '\u4e00'..'\u9fff' || it in '\u3400'..'\u4dbf' || it in '\uf900'..'\ufaff' }
                        val adjustedFontSize = if (hasChinese && effectiveSwipeFontSize > 6.sp) (effectiveSwipeFontSize.value * 0.85f).sp else effectiveSwipeFontSize
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            val displayText = if (swipeDownHint.length <= 12) swipeDownHint else swipeDownHint.take(12)
                            Text(
                                text = displayText,
                                color = textColor.copy(alpha = 0.7f),
                                fontSize = adjustedFontSize,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Right,
                                maxLines = 3,
                                lineHeight = adjustedFontSize,
                                fontFamily = keyLabelFontFamily
                            )
                        }
                    }
                }
            }
        } else {
            // 主字符保持居中；左右滑提示放在「键边缘」与「主字符」之间的空档正中。
            // 用等权重行实现：左空档(weight 1) / 主字符(wrap) / 右空档(weight 1)，
            // 两侧权重相等 → 主字符仍被顶到正中，提示则各自居中于左右空档。
            val hasHorizontalHint =
                !swipeLeftKeyLabel.isNullOrEmpty() || !swipeRightKeyLabel.isNullOrEmpty()
            val mainContent: @Composable () -> Unit = {
                if (icon != null) {
                    Icon(
                        painter = icon,
                        contentDescription = text,
                        tint = textColor,
                        modifier = Modifier.size(iconSize)
                    )
                } else {
                    Text(
                        text = text,
                        color = textColor,
                        fontSize = ((if (fontSize != androidx.compose.ui.unit.TextUnit.Unspecified) fontSize.value else if (text.length > 2) 14f else 18f) * contentScale * LocalKeyFontScale.current).sp,
                        // 平板大键（hintExtraScale > 1）单字母也用 Medium，避免大键面上 Normal 显细
                        fontWeight = if (text.length > 2 || hintExtraScale > 1f) FontWeight.Medium else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        fontFamily = keyFontFamily
                    )
                }
            }
            if (hasHorizontalHint) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (!swipeLeftKeyLabel.isNullOrEmpty()) {
                            SwipeSideHint(
                                text = swipeLeftKeyLabel,
                                textColor = textColor,
                                fontSize = effectiveSwipeFontSize,
                                fontFamily = keyLabelFontFamily,
                            )
                        }
                    }
                    mainContent()
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (!swipeRightKeyLabel.isNullOrEmpty()) {
                            SwipeSideHint(
                                text = swipeRightKeyLabel,
                                textColor = textColor,
                                fontSize = effectiveSwipeFontSize,
                                fontFamily = keyLabelFontFamily,
                            )
                        }
                    }
                }
            } else {
                mainContent()
            }

            // 上滑提示与角标文字相同（如九键/笔画上滑输入键面数字）时不再重复渲染提示，
            // 角标已表达该信息；swipeText 状态保持非空，上滑触发与气泡不受影响。
            // 键矮场景（LocalSwipeHintCorner，手机横屏）：提示画角标（上=右上角、下=底部），
            // 与 SwipeableKeyButtonLandscape 同款，避免 offset 提示被键盘顶部裁掉。
            val swipeHintCorner = LocalSwipeHintCorner.current
            if (!(swipeUpKeyLabel ?: swipeText).isNullOrEmpty() && (swipeUpKeyLabel ?: swipeText) != badgeText) {
                val keyLabel = (swipeUpKeyLabel ?: swipeText)!!
                // 含换行的多行键面提示（如双拼韵母助记 "ue\nve"）：完整按行渲染；
                // 单行沿用 ≤4 字符截断，行为不变。角标模式的 1.sp 行高会把多行叠死，仅单行适用。
                val hintLineCount = keyLabel.count { it == '\n' } + 1
                val displayText = if (hintLineCount > 1) keyLabel
                    else if (keyLabel.length <= 4) keyLabel else keyLabel.take(4)
                val hintModifier = if (swipeHintCorner) Modifier
                    .align(Alignment.TopEnd)
                    // 平板大键上标离角更远（贴角顶点太局促），手机横屏维持紧凑 2/4dp
                    .padding(
                        top = if (hintExtraScale > 1f) 5.dp else 2.dp,
                        end = if (hintExtraScale > 1f) 10.dp else 4.dp,
                    )
                else Modifier.offset(y = -hintOffset)
                if (hintLineCount > 1) {
                    // 多个韵母固定在同一列中逐行绘制，避免 Text 的多行基线和字宽造成视觉错位。
                    Column(
                        modifier = hintModifier.width(30.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        displayText.lineSequence().forEach { line ->
                            Text(
                                text = line,
                                color = textColor.copy(alpha = if (hintExtraScale > 1f) hintAlpha else 0.6f),
                                fontSize = effectiveSwipeFontSize,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                lineHeight = effectiveSwipeFontSize,
                                fontFamily = keyLabelFontFamily,
                            )
                        }
                    }
                } else {
                    Text(
                        text = displayText,
                        color = textColor.copy(alpha = if (hintExtraScale > 1f) hintAlpha else 0.6f),
                        fontSize = effectiveSwipeFontSize,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        lineHeight = if (swipeHintCorner) 1.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                        modifier = hintModifier,
                        fontFamily = keyLabelFontFamily,
                    )
                }
            }

            if (!swipeDownKeyLabel.isNullOrEmpty()) {
                // 多行处理与上滑提示同款（含 \n 完整渲染，单行 ≤4 字符截断）
                val hintLineCount = swipeDownKeyLabel.count { it == '\n' } + 1
                val displayText = if (hintLineCount > 1) swipeDownKeyLabel
                    else if (swipeDownKeyLabel.length <= 4) swipeDownKeyLabel else swipeDownKeyLabel.take(4)
                Text(
                    text = displayText,
                    color = textColor.copy(alpha = 0.5f),
                    fontSize = effectiveSwipeFontSize,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = hintLineCount,
                    lineHeight = if (swipeHintCorner && hintLineCount == 1) 1.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                    modifier = if (swipeHintCorner) Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 4.dp, bottom = 2.dp)
                    else Modifier.offset(y = hintOffset),
                    fontFamily = keyLabelFontFamily
                )
            }

            // 左右滑键面提示已随主字符以等权重行渲染（见上），此处不再单独绘制。

            if (badgeText != null) {
                Text(
                    text = badgeText,
                    color = textColor.copy(alpha = 0.5f),
                    fontSize = (10f * hintScale).sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    lineHeight = 1.sp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                )
            }
        }
    }
}

/**
 * 左右滑的键面提示（单行小字）。
 *
 * 九键键窄，过长截断为前 3 个字符，避免在空档内挤到主字符。
 */
@Composable
private fun SwipeSideHint(
    text: String,
    textColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontFamily: androidx.compose.ui.text.font.FontFamily?,
) {
    Text(
        text = if (text.length <= 3) text else text.take(3),
        color = textColor.copy(alpha = 0.5f),
        fontSize = fontSize,
        fontWeight = FontWeight.Normal,
        textAlign = TextAlign.Center,
        maxLines = 1,
        lineHeight = 1.sp,
        fontFamily = fontFamily,
    )
}

@Composable
fun KeyboardRow(
    keys: List<String>,
    onKeyPress: (String) -> Unit,
    keyBackgroundColor: Color,
    keyTextColor: Color,
    isShifted: Boolean,
    modifier: Modifier = Modifier,
    swipeKeys: List<String>? = null,
    swipeDownKeys: List<String>? = null,
    onSwipeKey: ((String) -> Unit)? = null,
    onSwipeDownKey: ((String) -> Unit)? = null,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    onKeyPressDown: ((String) -> Unit)? = null,
    onKeyRelease: ((String) -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
    ) {
        keys.forEachIndexed { index, key ->
            val swipeText = swipeKeys?.getOrNull(index)
            val swipeDownText = swipeDownKeys?.getOrNull(index)
            val rowOnClick = remember(key, onKeyPress) { { onKeyPress(key) } }
            val rowOnPress: (() -> Unit)? = remember(key, onKeyPressDown) { { onKeyPressDown?.invoke(key); Unit } }
            val rowOnRelease: (() -> Unit)? = remember(key, onKeyRelease) { { onKeyRelease?.invoke(key); Unit } }
            SwipeableKeyButton(
                text = applyLetterDisplayCase(
                    text = key,
                    isLetterKey = key.length in 1..2 && key.all { it.isLetter() },
                    isShifted = isShifted,
                    setting = LocalLetterCaseSetting.current,
                ),
                onClick = rowOnClick,
                backgroundColor = keyBackgroundColor,
                textColor = keyTextColor,
                modifier = Modifier.weight(1f),
                swipeText = swipeText,
                swipeDownText = swipeDownText,
                onSwipe = onSwipeKey,
                onSwipeDown = onSwipeDownKey,
                onSwipeStateChange = onSwipeStateChange,
                onPress = rowOnPress,
                onRelease = rowOnRelease
            )
        }
    }
}

@Composable
fun IconKeyButton(
    icon: Painter,
    onClick: () -> Unit,
    backgroundColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** TalkBack 朗读描述（图标键必传，否则读屏读"未标记"） */
    a11yDescription: String? = null,
    /** TalkBack 状态播报 */
    a11yState: String? = null,
) {
    var isPressed by remember { mutableStateOf(false) }
    // 按下时键帽缩放（与字母/功能键共用统一常量）
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !com.kingzcheung.xime.ui.theme.MinimalPowerMode.enabled) KEY_PRESS_SCALE else 1f,
        animationSpec = tween(
            durationMillis = if (isPressed) KEY_PRESS_IN_MS else KEY_PRESS_OUT_MS,
            easing = FastOutSlowInEasing,
        ),
        label = "swipeKeyPressScale",
    )
    val density = LocalDensity.current
    val currentOnClick by rememberUpdatedState(onClick)

    // Gboard 键面是扁平的（不描边、无底部阴影层）；经典样式沿用用户的 shadow 设置。
    val shadowModifier = remember(shadowEnabled, shadowShapeRadius, backgroundColor) {
        Modifier.keyOutline(
            enabled = false, // Gboard 键面扁平：不描边
            cornerRadius = shadowShapeRadius,
            color = keyOutlineColor(backgroundColor),
        )
    }
    val keyCornerRadius = LocalKeyCornerRadius.current
    val keyClipShape = remember(keyCornerRadius) { RoundedCornerShape(keyCornerRadius) }
    
    // 辅助函数：生成更深的颜色（混合黑色）
    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }
    
    Box(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTolerantTapGestures(
                    onPress = {
                        isPressed = true
                        onPress?.invoke()
                    },
                    onPressEnd = {
                        isPressed = false
                        onRelease?.invoke()
                    },
                    onTap = {
                        onClick()
                    }
                )
            }
            .padding(LocalKeyVisualPadding.current)
            .then(shadowModifier)
            .clip(keyClipShape)
            .keyFaceBackground(
                color = glassFill(if (isPressed) darkenColor(backgroundColor, 0.1f)
                else if (isHighlighted) darkenColor(backgroundColor, 0.2f)
                else backgroundColor),
                isPressed = isPressed,
                isHighlighted = isHighlighted,
            )
            .glassRim(keyClipShape)
            .keySemantics(a11yDescription, a11yState) { currentOnClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(iconSize)
        )

        // 右上角小圆点指示 — 仅在 isHighlighted 时显示
        if (isHighlighted) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(iconColor)
            )
        }
    }
}

@Composable
fun SwipeableIconKeyButton(
    icon: Painter,
    onClick: () -> Unit,
    backgroundColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    swipeText: String? = null,
    onSwipe: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /**
     * 长按滑动接管（退格滑动删除）：长按超时后先询问本回调，返回 true 则进入长按拖拽态，
     * 由 [onLongPressSlideMove] 接收相对按下点的累计位移、[onLongPressSlideEnd] 结算，
     * 且不再触发 [onLongClick] 连发；返回 false / 为 null 时保留旧长按行为。
     */
    onLongPressSlideStart: (() -> Boolean)? = null,
    onLongPressSlideMove: ((Offset) -> Unit)? = null,
    onLongPressSlideEnd: ((Boolean) -> Unit)? = null,
    /** 长按气泡项；非空时接管长按（气泡滑动选择），[onLongClick] / [repeatLongPress] 不再生效。 */
    longPressItems: List<String>? = null,
    longPressDrawableIds: List<Int> = emptyList(),
    onLongPressSelect: ((String) -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    // 上滑/下滑/左滑增强
    swipeUpLabel: String? = null,
    swipeDownLabel: String? = null,
    onSwipeUp: (() -> Unit)? = null,
    onSwipeDown: (() -> Unit)? = null,
    onSwipeLeft: (() -> Unit)? = null,
    /** 右滑动作；与 [onSwipeLeft] 任一配置后，该键横向滑动即接管，自动放弃父层光标手势。 */
    onSwipeRight: (() -> Unit)? = null,
    /**
     * 长按是否连发（每 30ms 重复）。删除键为 true（长按连删）；
     * 普通功能键传 false（长按只触发一次，避免重复打开面板/切换状态）。
     */
    repeatLongPress: Boolean = true,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
    /** TalkBack 朗读描述（图标键必传，否则读屏读"未标记"） */
    a11yDescription: String? = null,
    /** TalkBack 状态播报 */
    a11yState: String? = null,
) {
    var isPressed by remember { mutableStateOf(false) }
    // 按下时键帽缩放（图标键，与文字键共用统一常量）
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !com.kingzcheung.xime.ui.theme.MinimalPowerMode.enabled) KEY_PRESS_SCALE else 1f,
        animationSpec = tween(
            durationMillis = if (isPressed) KEY_PRESS_IN_MS else KEY_PRESS_OUT_MS,
            easing = FastOutSlowInEasing,
        ),
        label = "iconKeyPressScale",
    )
    var dragOffsetY by remember { mutableStateOf(0f) }
    var dragOffsetX by remember { mutableStateOf(0f) }
    var hasTriggeredSwipe by remember { mutableStateOf(false) }
    var hasTriggeredSwipeDown by remember { mutableStateOf(false) }
    var hasTriggeredSwipeLeft by remember { mutableStateOf(false) }
    var hasTriggeredSwipeRight by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var isSwipingUp by remember { mutableStateOf(false) }
    var isSwipingDown by remember { mutableStateOf(false) }
    var isDangerZone by remember { mutableStateOf(false) }
    var hasReachedClearThreshold by remember { mutableStateOf(false) }
    var hasReachedUndoThreshold by remember { mutableStateOf(false) }
    var isLongPress by remember { mutableStateOf(false) }
    var hasTriggeredLongPress by remember { mutableStateOf(false) }
    var buttonBounds by remember { mutableStateOf(Rect(0f, 0f, 0f, 0f)) }
    var dragActivated by remember { mutableStateOf(false) }
    // 本次手势的横向净位移峰值（父层光标手势同口径）
    var gesturePeakDx by remember { mutableStateOf(0f) }
    // 本次手势按下点（局部坐标）
    var lastPressOffset by remember { mutableStateOf(Offset.Zero) }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val currentOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val currentOnSwipeRight by rememberUpdatedState(onSwipeRight)
    val currentOnLongPressSelect by rememberUpdatedState(onLongPressSelect)
    val currentLongPressItems by rememberUpdatedState(longPressItems)
    val currentLongPressDrawableIds by rememberUpdatedState(longPressDrawableIds)
    val currentOnLongPressSlideStart by rememberUpdatedState(onLongPressSlideStart)
    val currentOnLongPressSlideMove by rememberUpdatedState(onLongPressSlideMove)
    val currentOnLongPressSlideEnd by rememberUpdatedState(onLongPressSlideEnd)
    // 本次手势是否已被长按滑动接管：拖拽手势整程让路（不触发上/下滑动作与兜底点击）。
    // 松手后保留到下一次按下才复位，避免同一抬手事件里拖拽 onDragEnd/Cancel 后到而误发点击。
    var longPressSlideActive by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val longPressBubbleDelayMs = SettingsPreferences.getLongPressBubbleDelayMs(LocalContext.current)
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    
    val density = LocalDensity.current
    val verticalThreshold = GestureThresholds.vertical(buttonBounds.height, density.density)
    val horizontalThreshold = GestureThresholds.horizontal(buttonBounds.width, density.density)
    val swipeUpThreshold = -verticalThreshold
    val swipeDownThreshold = verticalThreshold
    val swipeLeftThreshold = -horizontalThreshold
    val swipeRightThreshold = horizontalThreshold
    // 横向接管阈值：低于父层光标手势激活阈值（60dp），使配置了左右滑的键优先接管横向滑动
    val horizontalSwipeSuppressThreshold = with(density) { 30.dp.toPx() }
    val suppressCursorMove = LocalSuppressCursorMove.current
    val glideCtxLocal = com.kingzcheung.xime.glide.LocalGlideContext.current
    val bubbleShowThresholdUp = swipeUpThreshold
    val bubbleShowThresholdDown = swipeDownThreshold
    
    // 上滑清空/下滑撤回需要更大的滑动距离，防止误触
    val clearActionThreshold = -verticalThreshold
    val undoActionThreshold = verticalThreshold
    // 水平位移超过该值视为横向手势（如键盘区滑动移动光标），不再触发点击。
    // 与 KeyboardView 光标手势激活阈值（activationThresholdPx = 60dp）对齐，
    // 消除 30~60dp 位移区间"点击被取消但光标手势未激活"的死区（打字吃键）。
    val horizontalClickCancelThreshold = with(density) { 60.dp.toPx() }
    
    LaunchedEffect(isLongPress, repeatLongPress) {
        if (isLongPress && onLongClick != null) {
            hasTriggeredLongPress = true
            onLongClick()
            if (repeatLongPress) {
                while (isLongPress) {
                    // 长按重复间隔 30ms：80ms 时退格删除以 12.5Hz 离散更新
                    // 候选栏，低于视觉融合阈值，看起来像"一闪一闪"；30ms 时更新更密集更顺滑。
                    delay(30)
                    onLongClick()
                }
            }
        }
    }

    // Gboard 键面是扁平的（不描边、无底部阴影层）；经典样式沿用用户的 shadow 设置。
    val shadowModifier = remember(shadowEnabled, shadowShapeRadius, backgroundColor) {
        Modifier.keyOutline(
            enabled = false, // Gboard 键面扁平：不描边
            cornerRadius = shadowShapeRadius,
            color = keyOutlineColor(backgroundColor),
        )
    }
    val keyCornerRadius = LocalKeyCornerRadius.current
    val keyClipShape = remember(keyCornerRadius) { RoundedCornerShape(keyCornerRadius) }
    
    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }
    
    Box(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .pointerInput(Unit) {
                // 容差点击：不因指针漂出键格（isOutOfBounds）而取消，见 detectTolerantTapGestures
                detectTolerantTapGestures(
                    onPress = { offset ->
                        isPressed = true
                        // 新手势：重置横向峰值
                        lastPressOffset = offset
                        gesturePeakDx = 0f
                        longPressSlideActive = false
                        onPress?.invoke()
                    },
                    onPressEnd = { released ->
                        if (released || !dragActivated) {
                            isPressed = false
                            currentOnRelease?.invoke()
                            isLongPress = false
                            // 长按结束后必须重置：onTap 不会在长按后触发，
                            // 若残留 true 会吞掉下一次点击（退格键吃键）。
                            // onDragEnd/onDragCancel 虽也重置，但仅 drag 激活时触发，
                            // 长按无位移（drag 未激活）时走不到那里。
                            hasTriggeredLongPress = false
                        }
                    },
                    onTap = {
                        if (!dragActivated && !isDragging && !hasTriggeredLongPress) {
                            onClick()
                        }
                        hasTriggeredLongPress = false
                    },
                    onLongPress = {
                        // 配了长按气泡项时由下方的气泡选择手势接管，避免连发长按
                        if (currentLongPressItems.isNullOrEmpty()) isLongPress = true
                    },
                    onLongPressStart = {
                        // 只有当前键配置了长按滑动且接管成功才进入拖拽态；否则回退旧长按连发
                        val started = currentLongPressItems.isNullOrEmpty() &&
                            currentOnLongPressSlideStart?.invoke() == true
                        longPressSlideActive = started
                        started
                    },
                    onLongPressMove = { offset -> currentOnLongPressSlideMove?.invoke(offset) },
                    onLongPressEnd = { cancelled ->
                        currentOnLongPressSlideEnd?.invoke(cancelled)
                    }
                )
            }
            .pointerInput(Unit) {
                // 图标键（退格等）不受滑动输入影响：上滑清空/下滑撤回等功能手势照常保留
                detectDragGestures(
                    onDragStart = {
                        // 长按滑动接管期间拖拽让路，避免上/下滑动作与滑动删除竞争
                        if (longPressSlideActive) return@detectDragGestures
                        dragActivated = true
                        isDragging = true
                        isPressed = true
                        dragOffsetY = 0f
                        dragOffsetX = 0f
                        hasTriggeredSwipe = false
                        hasTriggeredSwipeDown = false
                        hasTriggeredSwipeLeft = false
                        hasTriggeredSwipeRight = false
                        isSwipingUp = false
                        isSwipingDown = false
                        isDangerZone = false
                        hasReachedClearThreshold = false
                        hasReachedUndoThreshold = false
                        onSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                        onPress?.invoke()
                    },
                    onDragEnd = {
                        if (longPressSlideActive) return@detectDragGestures
                        if (hasReachedClearThreshold && onSwipeUp != null) {
                            onSwipeUp()
                        } else if (hasReachedUndoThreshold && onSwipeDown != null) {
                            onSwipeDown()
                        } else if (isSwipingUp && !hasTriggeredSwipe && onSwipe != null) {
                            hasTriggeredSwipe = true
                            onSwipe()
                        } else if (dragOffsetY < swipeUpThreshold && !hasTriggeredSwipe && onSwipe != null) {
                            hasTriggeredSwipe = true
                            onSwipe()
                        } else if (
                            gesturePeakDx < horizontalClickCancelThreshold &&
                            !hasTriggeredLongPress &&
                            !hasTriggeredSwipeLeft && !hasTriggeredSwipeRight
                        ) {
                            currentOnClick()
                        }
                        dragActivated = false
                        isPressed = false
                        currentOnRelease?.invoke()
                        dragOffsetY = 0f
                        dragOffsetX = 0f
                        hasTriggeredSwipe = false
                        hasTriggeredSwipeDown = false
                        hasTriggeredSwipeLeft = false
                        hasTriggeredSwipeRight = false
                        isDragging = false
                        isSwipingUp = false
                        isSwipingDown = false
                        isDangerZone = false
                        hasReachedClearThreshold = false
                        hasReachedUndoThreshold = false
                        isLongPress = false
                        // 手势结束（含位移场景 tap 取消）必须重置，否则残留 true 会吞掉后续点击
                        hasTriggeredLongPress = false
                        onSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                    },
                    onDragCancel = {
                        if (longPressSlideActive) return@detectDragGestures
                        // 拖拽被取消且没被判成滑动/长按：兜底点击，避免静默丢键
                        if (gesturePeakDx < horizontalClickCancelThreshold &&
                            !hasTriggeredLongPress &&
                            !hasTriggeredSwipe && !hasTriggeredSwipeDown &&
                            !hasTriggeredSwipeLeft && !hasTriggeredSwipeRight &&
                            !hasReachedClearThreshold && !hasReachedUndoThreshold &&
                            !isSwipingUp
                        ) {
                            currentOnClick()
                        }
                        dragActivated = false
                        isPressed = false
                        currentOnRelease?.invoke()
                        dragOffsetY = 0f
                        dragOffsetX = 0f
                        hasTriggeredSwipe = false
                        hasTriggeredSwipeDown = false
                        hasTriggeredSwipeLeft = false
                        hasTriggeredSwipeRight = false
                        isDragging = false
                        isSwipingUp = false
                        isSwipingDown = false
                        isDangerZone = false
                        hasReachedClearThreshold = false
                        hasReachedUndoThreshold = false
                        isLongPress = false
                        hasTriggeredLongPress = false
                        onSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                    },
                    onDrag = { change, dragAmount ->
                        if (longPressSlideActive) {
                            change.consume()
                            return@detectDragGestures
                        }
                        dragOffsetY += dragAmount.y
                        dragOffsetX += dragAmount.x
                        // 横向净位移峰值（横向分量占优时），与父层光标手势同口径
                        val peakDx = change.position.x - lastPressOffset.x
                        val peakDy = change.position.y - lastPressOffset.y
                        if (abs(peakDx) > abs(peakDy) * 4f) {
                            gesturePeakDx = maxOf(gesturePeakDx, abs(peakDx))
                        }

                        // 配置了左/右滑的键：横向滑动即接管，抑制父层光标手势
                        val onSwipeLeftAction = currentOnSwipeLeft
                        val onSwipeRightAction = currentOnSwipeRight
                        if (shouldSuppressCursorMove(
                                onSwipeLeftAction != null || onSwipeRightAction != null,
                                dragOffsetX, dragOffsetY, horizontalSwipeSuppressThreshold
                            )
                        ) {
                            suppressCursorMove.value = true
                        }

                        // 位移超过手势阈值才打断长按（轻微抖动不中断重复删除），
                        // 阈值与各手势触发阈值一致（左滑 -50dp / 上滑 -50dp / 下滑 50dp / 右滑 60dp）
                        if (isLongPress && (dragOffsetY < swipeUpThreshold || dragOffsetY > swipeDownThreshold || dragOffsetX < swipeLeftThreshold || dragOffsetX > horizontalClickCancelThreshold)) {
                            isLongPress = false
                        }
                        
                        if (dragOffsetX < swipeLeftThreshold && !hasTriggeredSwipeLeft && onSwipeLeftAction != null) {
                            hasTriggeredSwipeLeft = true
                            onSwipeLeftAction()
                        }

                        if (dragOffsetX > swipeRightThreshold && !hasTriggeredSwipeRight && onSwipeRightAction != null) {
                            hasTriggeredSwipeRight = true
                            onSwipeRightAction()
                        }
                        
                        if (dragOffsetY < 0 && dragOffsetX >= swipeLeftThreshold) {
                            val showUp = dragOffsetY < bubbleShowThresholdUp && swipeUpLabel != null
                            if (showUp != isSwipingUp) {
                                isSwipingUp = showUp
                                isSwipingDown = false
                                onSwipeStateChange?.invoke(
                                    SwipeState(isSwiping = showUp, swipeText = swipeUpLabel, isSwipeDown = false),
                                    buttonBounds
                                )
                            }
                            
                            val inDanger = dragOffsetY < clearActionThreshold
                            if (inDanger != isDangerZone) {
                                isDangerZone = inDanger
                                onSwipeStateChange?.invoke(
                                    SwipeState(isSwiping = true, swipeText = swipeUpLabel, isSwipeDown = false, isDanger = inDanger),
                                    buttonBounds
                                )
                            }
                            
                            hasReachedClearThreshold = inDanger
                        }
                        
                        if (dragOffsetY > 0 && dragOffsetX >= swipeLeftThreshold) {
                            val showDown = dragOffsetY > bubbleShowThresholdDown && swipeDownLabel != null
                            if (showDown != isSwipingDown) {
                                isSwipingDown = showDown
                                isSwipingUp = false
                                onSwipeStateChange?.invoke(
                                    SwipeState(isSwiping = showDown, swipeText = swipeDownLabel, isSwipeDown = true),
                                    buttonBounds
                                )
                            }
                            
                            val inDanger = dragOffsetY > undoActionThreshold
                            if (inDanger != isDangerZone) {
                                isDangerZone = inDanger
                                onSwipeStateChange?.invoke(
                                    SwipeState(isSwiping = true, swipeText = swipeDownLabel, isSwipeDown = true, isDanger = inDanger),
                                    buttonBounds
                                )
                            }
                            
                            hasReachedUndoThreshold = inDanger
                        }
                    }
                )
            }
            // 长按气泡滑动选择（配置了 longPressItems 时生效）。必须放在拖拽手势之后（更内层）：
            // Main pass 内层先收，长按期间消费掉位移，滑动/点击不会再被激活。
            // 短按不消费事件，仍由点击/拖拽块处理，避免重复触发。
            .pointerInput(currentLongPressItems.isNullOrEmpty()) {
                if (currentLongPressItems.isNullOrEmpty()) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var localLongPressTriggered = false
                    val downX = down.position.x
                    val downY = down.position.y
                    val items = currentLongPressItems ?: return@awaitEachGesture
                    val columns = longPressColumns(items.size)
                    val bubbleScale = adaptiveBubbleScale(
                        adaptiveKeyContentScale(buttonBounds.height / density.density)
                    )
                    val rowHeightPx = with(density) { KeyboardDimensions.BubbleHeightDown.toPx() } * bubbleScale
                    val marginPx = with(density) { 4.dp.toPx() }
                    val bubbleGapPx = with(density) { 4.dp.toPx() }
                    val keyboardWidthPx = KeyTapLogger.keyboardBounds.width.takeIf { it > 0f }
                        ?: view.width.toFloat()
                    val cellWidthPx = longPressCellWidthPx(
                        items = items,
                        keyWidthPx = buttonBounds.width,
                        textSizePx = with(density) { 16.sp.toPx() } * bubbleScale,
                        paddingPx = with(density) { 6.dp.toPx() } * bubbleScale,
                        measureText = currentLongPressDrawableIds.isNullOrEmpty(),
                    )
                    val anchorX = buttonBounds.left + downX
                    var selectedIdx = longPressIndexAt(
                        touchXInRoot = anchorX,
                        anchorX = anchorX,
                        deltaY = 0f,
                        cellWidthPx = cellWidthPx,
                        rowHeightPx = rowHeightPx,
                        itemCount = items.size,
                        keyboardWidthPx = keyboardWidthPx,
                        marginPx = marginPx,
                        bubbleGapPx = bubbleGapPx,
                    )

                    val longPressJob = scope.launch {
                        delay(longPressBubbleDelayMs.toLong())
                        // 滑动已升级时跳过长按气泡：保留纯长按（手指静止），只抑制滑动过程中的误触发
                        if (glideCtxLocal.enabled && glideCtxLocal.controller?.isGliding == true) return@launch
                        localLongPressTriggered = true
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                        onSwipeStateChange?.invoke(
                            SwipeState(
                                isPressed = true,
                                isLongPress = true,
                                longPressItems = items,
                                selectedLongPressIndex = selectedIdx,
                                longPressDrawableIds = currentLongPressDrawableIds,
                                longPressColumns = columns,
                                longPressAnchorX = anchorX,
                            ),
                            buttonBounds,
                        )
                    }

                    val cancelThresholdPx = with(density) { 5.dp.toPx() }
                    try {
                        var lastReportedIdx = -1
                        var completed = false
                        while (!completed) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            // 抬手只认本指针（覆盖 ACTION_POINTER_UP 与 ACTION_CANCEL）
                            val isRelease = change.changedToUpIgnoreConsumed()

                            if (!localLongPressTriggered) {
                                val deltaX = change.position.x - downX
                                val deltaY = change.position.y - downY
                                if (kotlin.math.abs(deltaX) > cancelThresholdPx ||
                                    kotlin.math.abs(deltaY) > cancelThresholdPx
                                ) {
                                    longPressJob.cancel()
                                }
                                if (isRelease) completed = true
                                continue
                            }

                            val deltaY = change.position.y - downY
                            selectedIdx = longPressIndexAt(
                                touchXInRoot = buttonBounds.left + change.position.x,
                                anchorX = anchorX,
                                deltaY = deltaY,
                                cellWidthPx = cellWidthPx,
                                rowHeightPx = rowHeightPx,
                                itemCount = items.size,
                                keyboardWidthPx = keyboardWidthPx,
                                marginPx = marginPx,
                                bubbleGapPx = bubbleGapPx,
                            )
                            if (!isRelease && selectedIdx != lastReportedIdx) {
                                lastReportedIdx = selectedIdx
                                onSwipeStateChange?.invoke(
                                    SwipeState(
                                        isPressed = true,
                                        isLongPress = true,
                                        longPressItems = items,
                                        selectedLongPressIndex = selectedIdx,
                                        longPressDrawableIds = currentLongPressDrawableIds,
                                        longPressColumns = columns,
                                        longPressAnchorX = anchorX,
                                    ),
                                    buttonBounds,
                                )
                            }
                            change.consume()
                            if (isRelease) {
                                completed = true
                                items.getOrNull(selectedIdx)?.let { currentOnLongPressSelect?.invoke(it) }
                            }
                        }
                    } finally {
                        longPressJob.cancel()
                        onSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                    }
                }
            }
            .onGloballyPositioned { coordinates ->
                buttonBounds = coordinates.boundsInRoot()
            }
            .padding(LocalKeyVisualPadding.current)
            .then(shadowModifier)
            // Gboard 风格按下反馈：键帽轻微缩小 + 加深，形成「按下去」的物理感。
            // 只靠 10%~20% 变暗在浅色主题下几乎看不出来，容易误触而不自知。
            .graphicsLayer {
                val s = pressScale
                scaleX = s
                scaleY = s
            }
            .clip(keyClipShape)
            .keyFaceBackground(
                color = glassFill(when {
                    isPressed -> LocalKeyPressedBackgroundColor.current ?: pressOverlay(backgroundColor)
                    isHighlighted -> backgroundColor.copy(alpha = 0.8f)
                    else -> backgroundColor
                }),
                isPressed = isPressed,
                isHighlighted = isHighlighted,
            )
            .glassRim(keyClipShape)
            // 按下描边：Gboard 只有键面提亮、不描边；经典样式保留高对比描边，
            // 让浅色主题白键也能一眼看出「确实按到了」。
            .then(
                if (false) { // Gboard 按下不描边
                    Modifier.border(
                        width = 1.5.dp,
                        color = pressBorderColor(backgroundColor),
                        shape = keyClipShape,
                    )
                } else Modifier
            )
            .keySemantics(a11yDescription, a11yState) { currentOnClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(iconSize)
        )
        
        if (!swipeText.isNullOrEmpty()) {
            // 键矮场景（LocalSwipeHintCorner，手机横屏）：提示画右上角，避免 offset 提示被键盘顶部裁掉
            val hintCorner = LocalSwipeHintCorner.current
            // 平板（LocalHintExtraScale > 1）提示加大加深、离角更远，与字母键上标同规则
            val hintExtraScale = LocalHintExtraScale.current
            Text(
                text = swipeText,
                color = iconColor.copy(alpha = if (hintExtraScale > 1f) 0.72f else 0.5f),
                fontSize = (9f * hintExtraScale).sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
                lineHeight = if (hintCorner) 1.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                modifier = if (hintCorner) Modifier
                    .align(Alignment.TopEnd)
                    .padding(
                        top = if (hintExtraScale > 1f) 5.dp else 2.dp,
                        end = if (hintExtraScale > 1f) 10.dp else 4.dp,
                    )
                else Modifier.offset(y = (-14).dp),
                fontFamily = keyLabelFontFamily
            )
        }
    }
}

/**
 * 横屏键点击出口判定：本次手势已产出点击，或已触发任一滑动时不点击。
 * 与 [SwipeableKeyButton.emitClick] 同口径，供横屏键的点击分支/拖拽兜底共用。
 */
internal fun shouldEmitLandscapeClick(
    clickEmitted: Boolean,
    hasTriggeredSwipeUp: Boolean,
    hasTriggeredSwipeDown: Boolean,
    hasTriggeredSwipeLeft: Boolean,
    hasTriggeredSwipeRight: Boolean,
): Boolean = !clickEmitted && !hasTriggeredSwipeUp && !hasTriggeredSwipeDown &&
    !hasTriggeredSwipeLeft && !hasTriggeredSwipeRight

/**
 * 横屏紧凑版按键 — 主字符和上滑字符垂直堆叠居中
 */
@Composable
fun SwipeableKeyButtonLandscape(
    text: String,
    onClick: () -> Unit,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    /** 按下键帽气泡文本；null = 不弹按压气泡（键配置 `tap.bubble: false`）。缺省跟随键面文本。 */
    pressText: String? = text,
    swipeText: String? = null,
    swipeDownText: String? = null,
    swipeUpKeyLabel: String? = null,
    swipeDownKeyLabel: String? = null,
    onSwipe: ((String) -> Unit)? = null,
    onSwipeDown: ((String) -> Unit)? = null,
    /** 左/右滑动作；配置任一后该键横向滑动即接管，自动放弃父层光标手势。 */
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    onLongPressSelect: ((String) -> Unit)? = null,
    longPressItems: List<String>? = null,
    /** 长按气泡默认选中下标；null = 按手指位置。 */
    longPressDefaultIndex: Int? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    swipeFontSize: androidx.compose.ui.unit.TextUnit = 8.sp,
    onSwipeStateChange: ((SwipeState, Rect) -> Unit)? = null,
    shadowEnabled: Boolean = true,
    shadowElevation: Dp = 1.dp,
    shadowShapeRadius: Dp = 8.dp,
) {
    var isPressed by remember { mutableStateOf(false) }
    // 按下时键帽缩放（横屏紧凑键盘，与竖屏共用统一常量）
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !com.kingzcheung.xime.ui.theme.MinimalPowerMode.enabled) KEY_PRESS_SCALE else 1f,
        animationSpec = tween(
            durationMillis = if (isPressed) KEY_PRESS_IN_MS else KEY_PRESS_OUT_MS,
            easing = FastOutSlowInEasing,
        ),
        label = "landscapeKeyPressScale",
    )
    var dragOffsetY by remember { mutableStateOf(0f) }
    var dragOffsetX by remember { mutableStateOf(0f) }
    var hasTriggeredSwipeUp by remember { mutableStateOf(false) }
    var hasTriggeredSwipeDown by remember { mutableStateOf(false) }
    var hasTriggeredSwipeLeft by remember { mutableStateOf(false) }
    var hasTriggeredSwipeRight by remember { mutableStateOf(false) }
    var isSwiping by remember { mutableStateOf(false) }
    var isSwipeDown by remember { mutableStateOf(false) }
    var buttonBounds by remember { mutableStateOf(Rect(0f, 0f, 0f, 0f)) }
    var dragActivated by remember { mutableStateOf(false) }
    // 本次手势是否已产出点击/已被滑动否决：点击分支与拖拽兜底共用，先到者生效
    var clickEmitted by remember { mutableStateOf(false) }

    val currentText by rememberUpdatedState(text)
    val currentSwipeText by rememberUpdatedState(swipeText)
    val currentSwipeDownText by rememberUpdatedState(swipeDownText)
    val currentOnSwipe by rememberUpdatedState(onSwipe)
    val currentOnSwipeDown by rememberUpdatedState(onSwipeDown)
    val currentOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val currentOnSwipeRight by rememberUpdatedState(onSwipeRight)
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val currentOnLongPressSelect by rememberUpdatedState(onLongPressSelect)
    val currentLongPressItems by rememberUpdatedState(longPressItems)
    val currentOnSwipeStateChange by rememberUpdatedState(onSwipeStateChange)
    val currentPressText by rememberUpdatedState(pressText)
    // 字母键（单字符字母）的按压气泡画成圆形；功能键/标点保持胶囊。
    val pressBubbleCircular = pressText?.let { it.length == 1 && it[0].isLetter() } == true
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val longPressBubbleDelayMs = SettingsPreferences.getLongPressBubbleDelayMs(LocalContext.current)
    val keyLabelFontFamily = AppFonts.keyLabelFontFamily
    val keyFontFamily = AppFonts.keyFontFamily

    val density = LocalDensity.current
    val swipeUpThreshold = with(density) { (-15).dp.toPx() }
    val swipeDownThreshold = with(density) { 15.dp.toPx() }
    val swipeLeftThreshold = with(density) { (-30).dp.toPx() }
    val swipeRightThreshold = with(density) { 30.dp.toPx() }
    // 横向接管阈值：低于父层光标手势激活阈值（60dp），使配置了左右滑的键优先接管横向滑动
    val horizontalSwipeSuppressThreshold = with(density) { 18.dp.toPx() }
    val suppressCursorMove = LocalSuppressCursorMove.current
    val glideCtxLocal = com.kingzcheung.xime.glide.LocalGlideContext.current
    val bubbleShowThresholdUp = swipeUpThreshold * 0.3f
    val bubbleShowThresholdDown = swipeDownThreshold * 0.3f

    /**
     * 本次手势的唯一点击出口：点击分支、拖拽兜底共用，先到者生效。
     * 已判为滑动（任一方向）时不点击，避免「上滑后又补一个 tap」。
     */
    fun emitClick() {
        if (clickEmitted) return
        val shouldClick = shouldEmitLandscapeClick(
            clickEmitted, hasTriggeredSwipeUp, hasTriggeredSwipeDown,
            hasTriggeredSwipeLeft, hasTriggeredSwipeRight
        )
        // 无论是否上屏都封口：一次手势最多一次点击，滑过之后不再补点
        clickEmitted = true
        if (shouldClick) currentOnClick()
    }

    // Gboard 键面是扁平的（不描边、无底部阴影层）；经典样式沿用用户的 shadow 设置。
    val shadowModifier = remember(shadowEnabled, shadowShapeRadius, backgroundColor) {
        Modifier.keyOutline(
            enabled = false, // Gboard 键面扁平：不描边
            cornerRadius = shadowShapeRadius,
            color = keyOutlineColor(backgroundColor),
        )
    }
    val keyCornerRadius = LocalKeyCornerRadius.current
    val keyClipShape = remember(keyCornerRadius) { RoundedCornerShape(keyCornerRadius) }

    fun darkenColor(color: Color, factor: Float = 0.15f): Color {
        return Color(
            red = (color.red * (1 - factor)).coerceIn(0f, 1f),
            green = (color.green * (1 - factor)).coerceIn(0f, 1f),
            blue = (color.blue * (1 - factor)).coerceIn(0f, 1f),
            alpha = color.alpha
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            // 拖拽检测必须放在点击/长按检测之前（外层）：指针 Main pass 由内层先收到事件，
            // 这样抬手先交给点击/长按分支（此时 dragActivated 仍为 true，不会误判成 tap），
            // 再由 onDragEnd 决定是否兜底点击。顺序反过来时 onDragEnd 会先重置 dragActivated
            // 与 hasTriggeredSwipe*，点击分支随后把同一个抬手当成 tap（issue #1130：
            // 横屏分体上滑后又上屏一次 tap）。
            .then(
                if (onSwipe != null || onSwipeDown != null ||
                    onSwipeLeft != null || onSwipeRight != null
                ) {
                    Modifier.pointerInput(glideCtxLocal.enabled) {
                        detectDragGestures(
                            onDragStart = {
                                dragActivated = true
                                isPressed = true
                                // 新手势：重置点击出口
                                clickEmitted = false
                                dragOffsetY = 0f
                                dragOffsetX = 0f
                                hasTriggeredSwipeUp = false
                                hasTriggeredSwipeDown = false
                                hasTriggeredSwipeLeft = false
                                hasTriggeredSwipeRight = false
                                isSwiping = false
                                isSwipeDown = false
                                currentOnSwipeStateChange?.invoke(SwipeState(isPressed = true, pressedText = currentPressText, isLetterPress = pressBubbleCircular), buttonBounds)
                            },
                            onDragEnd = {
                                // 兜底点击：落在上下滑阈值之间（未判为滑动）才点；
                                // emitClick 再按本次手势的滑动标记否决并去重
                                if (dragOffsetY > swipeUpThreshold && dragOffsetY < swipeDownThreshold) {
                                    emitClick()
                                }
                                dragActivated = false
                                isPressed = false
                                dragOffsetY = 0f
                                dragOffsetX = 0f
                                hasTriggeredSwipeUp = false
                                hasTriggeredSwipeDown = false
                                hasTriggeredSwipeLeft = false
                                hasTriggeredSwipeRight = false
                                isSwiping = false
                                isSwipeDown = false
                                currentOnSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                            },
                            onDragCancel = {
                                // 拖拽被取消：已判为滑动就封口，避免抬手时点击分支再补一次 tap；
                                // 未判滑动则留给点击分支兜底，避免静默丢键
                                if (hasTriggeredSwipeUp || hasTriggeredSwipeDown ||
                                    hasTriggeredSwipeLeft || hasTriggeredSwipeRight
                                ) {
                                    clickEmitted = true
                                }
                                dragActivated = false
                                isPressed = false
                                dragOffsetY = 0f
                                dragOffsetX = 0f
                                hasTriggeredSwipeUp = false
                                hasTriggeredSwipeDown = false
                                hasTriggeredSwipeLeft = false
                                hasTriggeredSwipeRight = false
                                isSwiping = false
                                isSwipeDown = false
                                currentOnSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                            },
                            onDrag = { _: androidx.compose.ui.input.pointer.PointerInputChange, dragAmount: Offset ->
                                if (glideCtxLocal.enabled && glideCtxLocal.controller?.isCapturing == true) return@detectDragGestures
                                dragOffsetX += dragAmount.x
                                dragOffsetY += dragAmount.y

                                val swipeTextValue = currentSwipeText
                                val swipeDownTextValue = currentSwipeDownText
                                val onSwipeAction = currentOnSwipe
                                val onSwipeDownAction = currentOnSwipeDown
                                val onSwipeLeftAction = currentOnSwipeLeft
                                val onSwipeRightAction = currentOnSwipeRight
                                val onSwipeStateChangeAction = currentOnSwipeStateChange

                                // 配置了左/右滑的键：横向滑动即接管，抑制父层光标手势
                                if (shouldSuppressCursorMove(
                                        onSwipeLeftAction != null || onSwipeRightAction != null,
                                        dragOffsetX, dragOffsetY, horizontalSwipeSuppressThreshold
                                    )
                                ) {
                                    suppressCursorMove.value = true
                                }
                                if (dragOffsetX < swipeLeftThreshold && !hasTriggeredSwipeLeft && onSwipeLeftAction != null) {
                                    hasTriggeredSwipeLeft = true
                                    onSwipeLeftAction()
                                }
                                if (dragOffsetX > swipeRightThreshold && !hasTriggeredSwipeRight && onSwipeRightAction != null) {
                                    hasTriggeredSwipeRight = true
                                    onSwipeRightAction()
                                }

                                if (dragOffsetY < 0) {
                                    val shouldShowBubble = swipeTextValue != null && dragOffsetY < bubbleShowThresholdUp
                                    if (shouldShowBubble != isSwiping) {
                                        isSwiping = shouldShowBubble
                                        isSwipeDown = false
                                        onSwipeStateChangeAction?.invoke(
                                            SwipeState(isSwiping = shouldShowBubble, swipeText = swipeTextValue, isSwipeDown = false),
                                            buttonBounds
                                        )
                                    }
                                } else if (dragOffsetY > 0) {
                                    val shouldShowBubble = swipeDownTextValue != null && dragOffsetY > bubbleShowThresholdDown
                                    if (shouldShowBubble != isSwipeDown) {
                                        isSwipeDown = shouldShowBubble
                                        isSwiping = shouldShowBubble
                                        onSwipeStateChangeAction?.invoke(
                                            SwipeState(isSwiping = shouldShowBubble, swipeText = swipeDownTextValue, isSwipeDown = true),
                                            buttonBounds
                                        )
                                    }
                                }

                                if (dragOffsetY < 0 && !hasTriggeredSwipeUp && swipeTextValue != null && onSwipeAction != null) {
                                    if (dragOffsetY < swipeUpThreshold) {
                                        hasTriggeredSwipeUp = true
                                        onSwipeAction(swipeTextValue)
                                    }
                                } else if (dragOffsetY > 0 && !hasTriggeredSwipeDown && swipeDownTextValue != null && onSwipeDownAction != null) {
                                    if (dragOffsetY > swipeDownThreshold) {
                                        hasTriggeredSwipeDown = true
                                        onSwipeDownAction(swipeDownTextValue)
                                    }
                                }
                            }
                        )
                    }
                } else Modifier
            )
            .pointerInput(currentText, currentLongPressItems.isNullOrEmpty(), currentOnLongPressSelect != null) {
                if (currentLongPressItems.isNullOrEmpty() || currentOnLongPressSelect == null) {
                    // 容差点击：不因指针漂出键格（isOutOfBounds）而取消，见 detectTolerantTapGestures
                    detectTolerantTapGestures(
                        onPress = {
                            isPressed = true
                            // 新手势：重置点击出口
                            clickEmitted = false
                            currentOnSwipeStateChange?.invoke(SwipeState(isPressed = true, pressedText = currentPressText, isLetterPress = pressBubbleCircular), buttonBounds)
                            currentOnPress?.invoke()
                        },
                        onPressEnd = {
                            isPressed = false
                            currentOnRelease?.invoke()
                            currentOnSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                        },
                        onTap = { emitClick() }
                    )
                } else {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        isPressed = true
                        // 新手势：重置点击出口
                        clickEmitted = false
                        var localLongPressTriggered = false
                        val items = currentLongPressItems ?: return@awaitEachGesture
                        var selectedIdx = longPressDefaultIndex?.coerceIn(0, items.lastIndex) ?: 0
                        val downX = down.position.x

                        currentOnSwipeStateChange?.invoke(SwipeState(isPressed = true, pressedText = currentPressText, isLetterPress = pressBubbleCircular), buttonBounds)
                        currentOnPress?.invoke()

                        val longPressJob = scope.launch {
                            delay(longPressBubbleDelayMs.toLong())
                            // 滑动已升级时跳过长按气泡：保留纯长按（手指静止），只抑制滑动过程中的误触发
                            if (glideCtxLocal.enabled && glideCtxLocal.controller?.isGliding == true) return@launch
                            localLongPressTriggered = true
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                            currentOnSwipeStateChange?.invoke(
                                SwipeState(
                                    isPressed = true,
                                    isLongPress = true,
                                    longPressItems = items,
                                    selectedLongPressIndex = selectedIdx
                                ),
                                buttonBounds
                            )
                        }

                        val cancelThresholdPx = with(density) { 5.dp.toPx() }
                        val downY = down.position.y
                        var swipeDetected = false
                        // 同上：手指未移动时保持默认选中项。
                        var selectionMoved = false

                        try {
                            var lastReportedIdx = -1
                            var completed = false
                            while (!completed) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break

                                if (change.isConsumed) continue

                                if (!localLongPressTriggered) {
                                    val deltaX = change.position.x - downX
                                    val deltaY = change.position.y - downY
                                    if (kotlin.math.abs(deltaX) > cancelThresholdPx || kotlin.math.abs(deltaY) > cancelThresholdPx) {
                                        swipeDetected = true
                                        longPressJob.cancel()
                                    }
                                }

                                if (localLongPressTriggered) {
                                    val deltaX = change.position.x - downX
                                    val deltaY = change.position.y - downY
                                    if (!selectionMoved) {
                                        selectionMoved = kotlin.math.abs(deltaX) > cancelThresholdPx ||
                                            kotlin.math.abs(deltaY) > cancelThresholdPx
                                    }
                                    if (selectionMoved) {
                                        val itemWidth = buttonBounds.width / items.size
                                        selectedIdx = ((deltaX / itemWidth) + if (items.size > 1) 0.5f else 0f).toInt()
                                            .coerceIn(0, items.size - 1)
                                    }

                                    if (selectedIdx != lastReportedIdx) {
                                        lastReportedIdx = selectedIdx
                                        currentOnSwipeStateChange?.invoke(
                                            SwipeState(
                                                isPressed = true,
                                                isLongPress = true,
                                                longPressItems = items,
                                                selectedLongPressIndex = selectedIdx
                                            ),
                                            buttonBounds
                                        )
                                    }
                                    change.consume()
                                }

                                if (change.changedToUpIgnoreConsumed()) {
                                    completed = true
                                    if (localLongPressTriggered) {
                                        val selected = items.getOrNull(selectedIdx)
                                        if (selected != null) {
                                            // 长按已产出选择：本次手势不再补点击
                                            clickEmitted = true
                                            currentOnLongPressSelect?.invoke(selected)
                                        }
                                    } else if (!dragActivated) {
                                        // 未判为滑动才点击（滑动已在拖拽里触发，由 emitClick 否决）；
                                        // 不能用 swipeDetected 抑制点击：它由 5dp 位移触发，而 dragActivated
                                        // 由 touch slop（更大）触发，5dp~touchSlop 区间吞掉点击会漏键。
                                        emitClick()
                                    }
                                }
                            }
                        } finally {
                            longPressJob.cancel()
                            isPressed = false
                            currentOnRelease?.invoke()
                            currentOnSwipeStateChange?.invoke(SwipeState(), buttonBounds)
                        }
                    }
                }
            }
            .onGloballyPositioned { coordinates ->
                buttonBounds = coordinates.boundsInRoot()
                KeyTapLogger.recordKeyGeometry(currentText, buttonBounds)
                // 阶段B：上报物理键矩形（root 坐标）供滑动输入几何快照
                if (glideCtxLocal.enabled && currentText.length == 1 && currentText[0].lowercaseChar() in 'a'..'z') {
                    glideCtxLocal.registry?.register(
                        com.kingzcheung.xime.glide.GlideKey(
                            id = "k_" + buttonBounds.left.toInt() + "_" + buttonBounds.top.toInt(),
                            code = currentText.lowercase(),
                            rect = com.kingzcheung.xime.glide.GlideKeyRect(
                                buttonBounds.left, buttonBounds.top, buttonBounds.right, buttonBounds.bottom),
                        )
                    )
                }
            }
            .padding(LocalKeyVisualPadding.current)
            .then(shadowModifier)
            .clip(keyClipShape)
            .keyFaceBackground(
                color = glassFill(if (isPressed) darkenColor(backgroundColor) else backgroundColor),
                isPressed = isPressed,
            )
            .glassRim(keyClipShape),
        contentAlignment = Alignment.TopStart
    ) {
        val contentScale = adaptiveKeyContentScale(
            keyHeightDp = maxHeight.value,
            referenceHeightDp = 44f,
        )
        val hintScale = adaptiveHintScale(contentScale)
        val effectiveFontSize = (
            if (fontSize != androidx.compose.ui.unit.TextUnit.Unspecified) fontSize.value else 14f
        ) * contentScale * LocalKeyFontScale.current
        val effectiveSwipeFontSize = swipeFontSize.value * hintScale

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = textColor,
                fontSize = effectiveFontSize.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                lineHeight = TextUnit.Unspecified,
                fontFamily = keyFontFamily
            )
        }

        val keyLabel = swipeUpKeyLabel ?: swipeText
        if (keyLabel != null) {
            Text(
                text = keyLabel,
                color = textColor.copy(alpha = 0.5f),
                fontSize = effectiveSwipeFontSize.sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.End,
                maxLines = 1,
                lineHeight = (8f * hintScale).sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 4.dp)
            )
        }
        if (swipeDownKeyLabel != null) {
            Text(
                text = swipeDownKeyLabel,
                color = textColor.copy(alpha = 0.5f),
                fontSize = effectiveSwipeFontSize.sp,
                fontWeight = FontWeight.Normal,
                fontFamily = keyLabelFontFamily,
                textAlign = TextAlign.Start,
                maxLines = 1,
                lineHeight = (8f * hintScale).sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 4.dp, bottom = 2.dp)
            )
        }
    }
}
