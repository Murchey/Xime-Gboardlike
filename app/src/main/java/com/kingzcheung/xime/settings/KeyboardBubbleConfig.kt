package com.kingzcheung.xime.settings

import com.charleskorn.kaml.YamlMap
import com.charleskorn.kaml.YamlNode
import com.charleskorn.kaml.YamlScalar

internal enum class PressBubbleShape(val value: String) {
    AUTO("auto"), CIRCLE("circle"), ROUNDED("rounded"), ATTACHED("attached"), NONE("none"),
}

internal data class KeyboardBubbleConfig(
    val shape: PressBubbleShape = PressBubbleShape.AUTO,
    val width: Float? = null,
    val height: Float? = null,
    val cornerRadius: Float? = null,
    val gap: Float = 4f,
    val tailRatio: Float = 0.62f,
    val shadow: Float = 3f,
    val textSize: Float = 20f,
    val bold: Boolean = true,
    val background: Long? = null,
    val backgroundDark: Long? = null,
    val textColor: Long? = null,
    val textColorDark: Long? = null,
)

internal fun parseKeyboardBubbleConfig(default: YamlMap?, custom: YamlMap?): KeyboardBubbleConfig {
    fun <T> field(name: String, read: (String) -> T?): T? = sequenceOf(custom, default)
        .mapNotNull { (it?.get<YamlNode>(name) as? YamlScalar)?.content }
        .firstNotNullOfOrNull(read)
    fun number(name: String, range: ClosedFloatingPointRange<Float>) =
        field(name) { it.toFloatOrNull()?.takeIf { n -> n in range } }
    fun color(name: String) = field(name) { text ->
        val isHex = text.startsWith("0x", ignoreCase = true)
        val digits = if (isHex) text.substring(2) else text
        val value = digits.toLongOrNull(if (isHex) 16 else 10)
            ?.takeIf { it in 0..0xFFFFFFFFL }
        value?.let {
            if ((isHex && digits.length <= 6) || (!isHex && it <= 0xFFFFFF)) it or 0xFF000000L else it
        }
    }
    return KeyboardBubbleConfig(
        shape = field("shape") { value -> PressBubbleShape.entries.firstOrNull { it.value == value } }
            ?: PressBubbleShape.AUTO,
        width = number("width", 24f..160f),
        height = number("height", 24f..100f),
        cornerRadius = number("corner_radius", 0f..50f),
        gap = number("gap", 0f..24f) ?: 4f,
        tailRatio = number("tail_ratio", 0f..1f) ?: 0.62f,
        shadow = number("shadow", 0f..12f) ?: 3f,
        textSize = number("text_size", 8f..48f) ?: 20f,
        bold = field("bold", String::toBooleanStrictOrNull) ?: true,
        background = color("background"),
        backgroundDark = color("background_dark"),
        textColor = color("text_color"),
        textColorDark = color("text_color_dark"),
    )
}

internal fun KeyBinding?.pressBubbleLabel(fallback: String): String? =
    if (this?.tap?.bubble == false || this?.pressBubbleText == "") null
    else (this?.pressBubbleText ?: fallback).takeIf { it.isNotEmpty() }
