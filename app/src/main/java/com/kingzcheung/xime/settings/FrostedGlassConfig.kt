package com.kingzcheung.xime.settings

/**
 * 玻璃材质参数（键面/背景各自的不透明度 + 背景模糊半径）。
 *
 * 与键盘绘制共用：键面半透明按 [keyOpacity]；深色键帽在玻璃下按自己的提亮规则保持层次，
 * 详见 `ui/keyboard/FrostedKeyColors.kt`。
 */
data class FrostedGlassConfig(
    val enabled: Boolean = false,
    val blurRadiusDp: Float = 10f,
    val backgroundOpacity: Float = 0.8f,
    val keyOpacity: Float = 0.2f,
    /** 只对浅色外观：用户手动调过背景不透明度后，白色玻璃不再自动补厚。 */
    val lightPanelCustom: Boolean = false,
) {
    fun normalized(defaults: FrostedGlassConfig = defaults(true)): FrostedGlassConfig = copy(
        blurRadiusDp = (blurRadiusDp.takeIf { it.isFinite() } ?: defaults.blurRadiusDp).coerceIn(0f, 40f),
        backgroundOpacity = (backgroundOpacity.takeIf { it.isFinite() } ?: defaults.backgroundOpacity).coerceIn(0f, 1f),
        keyOpacity = (keyOpacity.takeIf { it.isFinite() } ?: defaults.keyOpacity).coerceIn(0f, 1f),
    )

    companion object {
        fun defaults(isDark: Boolean, enabled: Boolean = false) = FrostedGlassConfig(
            enabled = enabled,
            // 默认给足模糊，才像毛玻璃而不是一块透明板
            blurRadiusDp = 18f,
            backgroundOpacity = if (isDark) 0.8f else 0.4f,
            keyOpacity = if (isDark) 0.2f else 0.8f,
        )
    }
}

/** 玻璃开关与两档不透明度、模糊半径的读写（浅色/深色分开存）。 */
object FrostedGlassPreferences {
    const val KEY_ENABLED = "frosted_glass_enabled"
    const val KEY_BLUR_RADIUS = "frosted_glass_blur_radius_dp"
    const val KEY_BACKGROUND_OPACITY = "frosted_glass_background_opacity"
    const val KEY_KEY_OPACITY = "frosted_glass_key_opacity"

    private fun appearanceKey(key: String, dark: Boolean) = key + if (dark) "_dark" else "_light"

    fun read(context: android.content.Context, isDark: Boolean): FrostedGlassConfig {
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val defaults = FrostedGlassConfig.defaults(isDark, enabled)
        val base = FrostedGlassConfig(
            enabled = enabled,
            blurRadiusDp = prefs.getFloat(appearanceKey(KEY_BLUR_RADIUS, isDark), defaults.blurRadiusDp),
            backgroundOpacity = prefs.getFloat(appearanceKey(KEY_BACKGROUND_OPACITY, isDark), defaults.backgroundOpacity),
            keyOpacity = prefs.getFloat(appearanceKey(KEY_KEY_OPACITY, isDark), defaults.keyOpacity),
            lightPanelCustom = !isDark && prefs.getBoolean("frosted_glass_light_panel_custom", false),
        ).normalized(defaults)
        return base
    }

    fun writeEnabled(context: android.content.Context, enabled: Boolean) {
        SettingsPreferences.getPrefsPublic(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun writeOpacities(
        context: android.content.Context,
        isDark: Boolean,
        keyOpacity: Float? = null,
        backgroundOpacity: Float? = null,
        blurRadiusDp: Float? = null,
    ) {
        val editor = SettingsPreferences.getPrefsPublic(context).edit()
        keyOpacity?.let { editor.putFloat(appearanceKey(KEY_KEY_OPACITY, isDark), it) }
        backgroundOpacity?.let {
            editor.putFloat(appearanceKey(KEY_BACKGROUND_OPACITY, isDark), it)
            // 浅色手动调过背景不透明度后，白玻璃不再自动补到 0.88
            if (!isDark) editor.putBoolean("frosted_glass_light_panel_custom", true)
        }
        blurRadiusDp?.let { editor.putFloat(appearanceKey(KEY_BLUR_RADIUS, isDark), it) }
        editor.apply()
    }
}


/** 结合用户玻璃设置与布局/主题声明的 keyboard.background / key.alpha|rim 得到的有效玻璃参数。 */
data class EffectiveGlassConfig(
    val frosted: FrostedGlassConfig,
    /** 键帽高光边强度（布局声明优先，否则沿用旧版固定 0.6） */
    val rimStrength: Float,
    val topCornerRadius: Int,
    /** 是否由布局/主题配置驱动（true 时按配置值渲染，无需用户手动开启玻璃） */
    val layoutDriven: Boolean,
)

fun effectiveGlassConfig(context: android.content.Context, isDark: Boolean): EffectiveGlassConfig {
    val prefs = FrostedGlassPreferences.read(context, isDark)
    if (!KeysConfigHelper.isKeyboardGlassConfigured()) {
        return EffectiveGlassConfig(
            frosted = prefs,
            rimStrength = 0.6f,
            topCornerRadius = 0,
            layoutDriven = false,
        )
    }
    val glass = KeysConfigHelper.getKeyboardGlass()
    val bgAlpha = glass.background.alphaFor(isDark) / 100f
    val keyAlpha = glass.key.alphaFor(isDark) / 100f
    val density = context.resources?.displayMetrics?.density?.takeIf { it > 0f } ?: 1f
    val blurDp = if (glass.background.blurRadius > 0) glass.background.blurRadius / density else 0f
    val active = !com.kingzcheung.xime.ui.theme.MinimalPowerMode.enabled && (
        bgAlpha < 0.999f || keyAlpha < 0.999f ||
            glass.background.blurRadius > 0 || glass.key.rim > 0f
        )
    return EffectiveGlassConfig(
        frosted = prefs.copy(
            enabled = active,
            keyOpacity = keyAlpha,
            backgroundOpacity = bgAlpha,
            blurRadiusDp = blurDp,
        ),
        rimStrength = glass.key.rim,
        topCornerRadius = glass.background.cornerRadius,
        layoutDriven = true,
    )
}
