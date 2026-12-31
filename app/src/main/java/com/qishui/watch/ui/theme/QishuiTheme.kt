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
import androidx.wear.compose.material3.dynamicColorScheme

enum class ThemePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val previewPrimary: Color,
    val previewSecondary: Color,
) {
    LX_PERWINKLE("lx_periwinkle", "星夜靛蓝 (LX 默认)", "纯净 OLED 极黑 · 柔和靛蓝", Color(0xFFB9C6FF), Color(0xFFBFC6DF)),
    DYNAMIC_COVER("dynamic_cover", "封面动态取色", "随专辑封面实时流转配色", Color(0xFFB9C6FF), Color(0xFF47FFB8)),
    SYSTEM_DYNAMIC("system_dynamic", "跟随手表系统", "读取 Wear OS 系统动态色", Color(0xFF9AC7FF), Color(0xFFC792FF)),
    MINT_SODA("mint_soda", "薄荷汽水", "清爽薄荷绿 · AMOLED 纯黑", Color(0xFF47FFB8), Color(0xFF5CE1FF)),
    NETEASE_CRIMSON("netease_crimson", "绯红黑胶", "经典唱片红 · 深夜模式", Color(0xFFFF6B7A), Color(0xFFFF9E7A)),
    AMBER_VINYL("amber_vinyl", "暖金黑胶", "温润琥珀金 · 复古音色", Color(0xFFFFC86B), Color(0xFFFF8E6B));

    companion object {
        fun fromId(id: String?): ThemePreset {
            return entries.firstOrNull { it.id == id } ?: LX_PERWINKLE
        }
    }
}

/** 1:1 复刻 lx-music-compose WearMusicApp.kt 的 WatchColors 默认纯黑暗色盘 */
val LxWatchDefaultColors = ColorScheme(
    primary = Color(0xFFB9C6FF),
    primaryDim = Color(0xFFA2B3EF),
    primaryContainer = Color(0xFF27376B),
    onPrimary = Color(0xFF142657),
    onPrimaryContainer = Color(0xFFDEE3FF),
    secondary = Color(0xFFBFC6DF),
    secondaryDim = Color(0xFFA9B0C9),
    secondaryContainer = Color(0xFF333D54),
    onSecondary = Color(0xFF263046),
    onSecondaryContainer = Color(0xFFDDE4FF),
    surfaceContainerLow = Color(0xFF161920),
    surfaceContainer = Color(0xFF1F232E),
    surfaceContainerHigh = Color(0xFF2B303D),
    onSurface = Color(0xFFE5E8F3),
    onSurfaceVariant = Color(0xFFC0C7DC),
    outline = Color(0xFF8891A7),
    outlineVariant = Color(0xFF465066),
    background = Color.Black,
    onBackground = Color(0xFFF2F3FB),
    error = Color(0xFFFF8A96),
    errorDim = Color(0xFFE66B78),
    errorContainer = Color(0xFF5C1A24),
    onError = Color(0xFF28060A),
    onErrorContainer = Color(0xFFFFD9DE),
)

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

private fun buildWearExpressiveScheme(seed: Color): ColorScheme {
    val primary = DynamicColorExtractor.normalizeAmoledAccent(seed)
    val primaryDim = DynamicColorExtractor.shiftHue(primary, 0f, 0.56f, 0.80f)
    val primaryContainer = DynamicColorExtractor.shiftHue(primary, -4f, 0.56f, 0.34f)
    val onPrimary = Color(0xFF0E1422)
    val onPrimaryContainer = DynamicColorExtractor.shiftHue(primary, 0f, 0.22f, 0.96f)

    val secondary = DynamicColorExtractor.shiftHue(primary, 16f, 0.30f, 0.86f)
    val secondaryDim = DynamicColorExtractor.shiftHue(primary, 16f, 0.28f, 0.74f)
    val secondaryContainer = DynamicColorExtractor.shiftHue(primary, 12f, 0.34f, 0.30f)
    val onSecondary = Color(0xFF141B2B)
    val onSecondaryContainer = DynamicColorExtractor.shiftHue(primary, 14f, 0.18f, 0.94f)

    val surfaceLow = DynamicColorExtractor.shiftHue(primary, 0f, 0.18f, 0.11f)
    val surface = DynamicColorExtractor.shiftHue(primary, 0f, 0.18f, 0.16f)
    val surfaceHigh = DynamicColorExtractor.shiftHue(primary, 0f, 0.18f, 0.22f)
    val bgTint = DynamicColorExtractor.shiftHue(primary, 0f, 0.22f, 0.06f).limitDarkSurface()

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
        onSurface = Color(0xFFE5E8F3),
        onSurfaceVariant = Color(0xFFC0C7DC),
        outline = Color(0xFF8891A7),
        outlineVariant = Color(0xFF465066),
        background = bgTint,
        onBackground = Color(0xFFF2F3FB),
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
    coverColorsEnabled: Boolean = true,
    coverSeedColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemScheme = remember(context) { dynamicColorScheme(context) }

    val useDirectDefault = !coverColorsEnabled && preset == ThemePreset.LX_PERWINKLE
    val useDirectSystem = (!coverColorsEnabled || coverSeedColor == null) && preset == ThemePreset.SYSTEM_DYNAMIC && systemScheme != null

    val scheme = when {
        useDirectDefault -> LxWatchDefaultColors
        useDirectSystem -> systemScheme!!.copy(background = Color.Black)
        else -> {
            val targetSeed = when {
                coverColorsEnabled && coverSeedColor != null -> coverSeedColor
                preset == ThemePreset.SYSTEM_DYNAMIC -> DynamicColorExtractor.readSystemAccentSeed(context) ?: Color(0xFFB9C6FF)
                else -> preset.previewPrimary
            }
            val animSeed by animateColorAsState(
                targetValue = targetSeed,
                animationSpec = tween(durationMillis = 480),
                label = "wear_theme_seed",
            )
            remember(animSeed) { buildWearExpressiveScheme(animSeed) }
        }
    }

    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}
