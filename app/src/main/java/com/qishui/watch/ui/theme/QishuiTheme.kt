package com.qishui.watch.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

enum class ThemePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val previewPrimary: Color,
    val previewSecondary: Color,
) {
    DYNAMIC_COVER("dynamic_cover", "封面动态取色", "随专辑封面实时流转全站配色", Color(0xFFB9C6FF), Color(0xFF47FFB8)),
    MINT_SODA("mint_soda", "薄荷汽水", "清爽薄荷绿 · AMOLED 纯黑", Color(0xFF47FFB8), Color(0xFF5CE1FF)),
    LX_PERWINKLE("lx_periwinkle", "星夜靛蓝", "LX Compose 原生手表质感", Color(0xFFB9C6FF), Color(0xFF8CA4FF)),
    NETEASE_CRIMSON("netease_crimson", "绯红黑胶", "经典唱片红 · 深夜模式", Color(0xFFFF6B7A), Color(0xFFFF9E7A)),
    AMBER_VINYL("amber_vinyl", "暖金黑胶", "温润琥珀金 · 复古音色", Color(0xFFFFC86B), Color(0xFFFF8E6B)),
    SYSTEM_DYNAMIC("system_dynamic", "跟随手表系统", "读取 Wear OS 系统强调色", Color(0xFF9AC7FF), Color(0xFFC792FF));

    companion object {
        fun fromId(id: String?): ThemePreset {
            return entries.firstOrNull { it.id == id } ?: DYNAMIC_COVER
        }
    }
}

private const val MAX_DARK_SURFACE_LUMINANCE = 0.016f

private fun Color.limitDarkSurface(): Color {
    val brightness = luminance()
    if (brightness <= MAX_DARK_SURFACE_LUMINANCE) return this
    val scale = MAX_DARK_SURFACE_LUMINANCE / brightness
    val linear = convert(ColorSpaces.LinearSrgb)
    return linear.copy(
        red = linear.red * scale,
        green = linear.green * scale,
        blue = linear.blue * scale,
    ).convert(ColorSpaces.Srgb)
}

/**
 * 对齐 lx-music-compose WearMusicApp.kt 的 WatchColors 默认色阶，
 * 并基于任意种子色自动生成克制、高对比度的 Wear OS Material 3 Expressive 暗色盘。
 */
private fun buildWearExpressiveScheme(seed: Color): ColorScheme {
    val primary = DynamicColorExtractor.normalizeAmoledAccent(seed)
    val primaryDim = DynamicColorExtractor.shiftHue(primary, 0f, 0.56f, 0.80f)
    val primaryContainer = DynamicColorExtractor.shiftHue(primary, -4f, 0.58f, 0.34f)
    val onPrimary = Color(0xFF0E1422)
    val onPrimaryContainer = DynamicColorExtractor.shiftHue(primary, 0f, 0.24f, 0.96f)

    val secondary = DynamicColorExtractor.shiftHue(primary, 18f, 0.34f, 0.86f)
    val secondaryDim = DynamicColorExtractor.shiftHue(primary, 18f, 0.32f, 0.74f)
    val secondaryContainer = DynamicColorExtractor.shiftHue(primary, 14f, 0.36f, 0.30f)
    val onSecondary = Color(0xFF141B2B)
    val onSecondaryContainer = DynamicColorExtractor.shiftHue(primary, 16f, 0.20f, 0.94f)

    val surfaceLow = DynamicColorExtractor.shiftHue(primary, 0f, 0.22f, 0.12f)
    val surface = DynamicColorExtractor.shiftHue(primary, 0f, 0.22f, 0.17f)
    val surfaceHigh = DynamicColorExtractor.shiftHue(primary, 0f, 0.22f, 0.23f)
    val bgTint = DynamicColorExtractor.shiftHue(primary, 0f, 0.26f, 0.08f).limitDarkSurface()

    return ColorScheme(
        primary = primary,
        primaryDim = primaryDim,
        primaryContainer = primaryContainer,
        onPrimary = onPrimary,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        secondaryDim = secondaryDim,
        secondaryContainer = secondaryContainer,
        onSecondary = onSecondary,
        onSecondaryContainer = onSecondaryContainer,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceHigh,
        onSurface = Color(0xFFE7EBF5),
        onSurfaceVariant = Color(0xFFBDC5D8),
        outline = Color(0xFF848DA3),
        outlineVariant = Color(0xFF424C61),
        background = bgTint,
        onBackground = Color(0xFFF3F5FC),
        error = Color(0xFFFF8A96),
        errorDim = Color(0xFFE66B78),
        errorContainer = Color(0xFF5C1A24),
        onError = Color(0xFF28060A),
        onErrorContainer = Color(0xFFFFD9DE),
    )
}

@Composable
fun QishuiWatchTheme(
    preset: ThemePreset,
    coverSeedColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemSeed = remember(context) { DynamicColorExtractor.readSystemAccentSeed(context) }

    val targetSeed = when (preset) {
        ThemePreset.DYNAMIC_COVER -> coverSeedColor ?: Color(0xFFB9C6FF)
        ThemePreset.SYSTEM_DYNAMIC -> systemSeed ?: Color(0xFFB9C6FF)
        else -> preset.previewPrimary
    }

    val animSeed by animateColorAsState(
        targetValue = targetSeed,
        animationSpec = tween(durationMillis = 480),
        label = "wear_theme_seed",
    )

    val colorScheme = remember(animSeed) { buildWearExpressiveScheme(animSeed) }
    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
