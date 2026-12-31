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
    LX_PERWINKLE("lx_periwinkle", "雾蓝石板 (MD3 默认)", "沉静莫兰迪灰蓝 · 纯黑 OLED", Color(0xFFA7B6CB), Color(0xFF9AA7BA)),
    DYNAMIC_COVER("dynamic_cover", "封面动态取色", "随专辑封面柔和流转莫兰迪色", Color(0xFFA7B6CB), Color(0xFF8FB8B2)),
    SYSTEM_DYNAMIC("system_dynamic", "跟随手表系统", "读取 Wear OS 系统动态色", Color(0xFF9EC0DF), Color(0xFFB5A8D6)),
    MINT_SODA("mint_soda", "薄荷汽水", "低饱和薄荷青 · 纯黑 OLED", Color(0xFF8FD6BE), Color(0xFF8EC5D6)),
    NETEASE_CRIMSON("netease_crimson", "绯红黑胶", "复古暗玫红 · 深夜模式", Color(0xFFD9949C), Color(0xFFD6A89E)),
    AMBER_VINYL("amber_vinyl", "暖沙黑胶", "温润香槟金 · 复古质感", Color(0xFFD6BE96), Color(0xFFC9A88F));

    companion object {
        fun fromId(id: String?): ThemePreset {
            return entries.firstOrNull { it.id == id } ?: LX_PERWINKLE
        }
    }
}

/** 1:1 对齐参考图（Wear OS MD3 Expressive）的雾蓝石板暗色盘 */
val LxWatchDefaultColors = ColorScheme(
    primary = Color(0xFFA7B6CB),
    primaryDim = Color(0xFF8E9FB7),
    primaryContainer = Color(0xFF2B3444),
    onPrimary = Color(0xFF151C28),
    onPrimaryContainer = Color(0xFFE3E9F4),
    secondary = Color(0xFFADB8C9),
    secondaryDim = Color(0xFF939FB2),
    secondaryContainer = Color(0xFF333B48),
    onSecondary = Color(0xFF18202C),
    onSecondaryContainer = Color(0xFFE1E7F2),
    surfaceContainerLow = Color(0xFF171A21),
    surfaceContainer = Color(0xFF232831),
    surfaceContainerHigh = Color(0xFF303642),
    onSurface = Color(0xFFE8ECF4),
    onSurfaceVariant = Color(0xFFA9B2C2),
    outline = Color(0xFF7D8799),
    outlineVariant = Color(0xFF3F4756),
    background = Color.Black,
    onBackground = Color(0xFFF0F3FA),
    error = Color(0xFFFF8A96),
    errorDim = Color(0xFFE66B78),
    errorContainer = Color(0xFF5A1D26),
    onError = Color(0xFF28060A),
    onErrorContainer = Color(0xFFFFD9DE),
)

private const val MAX_DARK_SURFACE_LUMINANCE = 0.012f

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
    val primaryDim = DynamicColorExtractor.shiftHue(primary, 0f, 0.30f, 0.72f)
    val primaryContainer = DynamicColorExtractor.shiftHue(primary, -3f, 0.34f, 0.28f)
    val onPrimary = Color(0xFF141A24)
    val onPrimaryContainer = DynamicColorExtractor.shiftHue(primary, 0f, 0.16f, 0.94f)

    val secondary = DynamicColorExtractor.shiftHue(primary, 12f, 0.22f, 0.80f)
    val secondaryDim = DynamicColorExtractor.shiftHue(primary, 12f, 0.20f, 0.68f)
    val secondaryContainer = DynamicColorExtractor.shiftHue(primary, 10f, 0.24f, 0.26f)
    val onSecondary = Color(0xFF161D28)
    val onSecondaryContainer = DynamicColorExtractor.shiftHue(primary, 10f, 0.14f, 0.92f)

    val surfaceLow = DynamicColorExtractor.shiftHue(primary, 0f, 0.16f, 0.12f)
    val surface = DynamicColorExtractor.shiftHue(primary, 0f, 0.16f, 0.18f)
    val surfaceHigh = DynamicColorExtractor.shiftHue(primary, 0f, 0.16f, 0.24f)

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
        onSurface = Color(0xFFE8ECF4),
        onSurfaceVariant = Color(0xFFA9B2C2),
        outline = Color(0xFF7D8799),
        outlineVariant = Color(0xFF3F4756),
        background = Color.Black,
        onBackground = Color(0xFFF0F3FA),
        error = Color(0xFFFF8A96),
        errorDim = Color(0xFFE66B78),
        errorContainer = Color(0xFF5A1D26),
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
                preset == ThemePreset.SYSTEM_DYNAMIC -> DynamicColorExtractor.readSystemAccentSeed(context) ?: Color(0xFFA7B6CB)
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
