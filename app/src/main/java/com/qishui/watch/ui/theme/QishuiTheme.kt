package com.qishui.watch.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Typography
import androidx.wear.compose.material3.dynamicColorScheme
import com.qishui.watch.ui.components.MotionTokens

enum class ThemePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val previewPrimary: Color,
    val previewSecondary: Color,
) {
    LX_PERWINKLE("lx_periwinkle", "星夜雾蓝", "纯黑 OLED · 雾蓝高亮", Color(0xFF9FB8FF), Color(0xFF8EA7E8)),
    DYNAMIC_COVER("dynamic_cover", "封面动态取色", "随专辑封面实时流转配色", Color(0xFF9FB8FF), Color(0xFF7BE3C4)),
    SYSTEM_DYNAMIC("system_dynamic", "跟随系统", "读取 Wear OS 动态色", Color(0xFF9EC0FF), Color(0xFFB5A8E8)),
    MINT_SODA("mint_soda", "薄荷汽水", "清透薄荷绿 · 纯黑 OLED", Color(0xFF7BE3C4), Color(0xFF7DD2EA)),
    NETEASE_CRIMSON("netease_crimson", "绯红黑胶", "复古玫瑰绯红 · 深夜模式", Color(0xFFFF8896), Color(0xFFF0A294)),
    AMBER_VINYL("amber_vinyl", "暖金黑胶", "温润琥珀金 · 复古质感", Color(0xFFFFC978), Color(0xFFE5A482));

    companion object {
        fun fromId(id: String?): ThemePreset = entries.firstOrNull { it.id == id } ?: LX_PERWINKLE
    }
}

val LxWatchDefaultColors = ColorScheme(
    primary = Color(0xFF9FB8FF),
    primaryDim = Color(0xFF839EEB),
    primaryContainer = Color(0xFF23304D),
    onPrimary = Color(0xFF10192B),
    onPrimaryContainer = Color(0xFFE2EAFF),
    secondary = Color(0xFFAAB8D4),
    secondaryDim = Color(0xFF8E9DBB),
    secondaryContainer = Color(0xFF2D3546),
    onSecondary = Color(0xFF161E2E),
    onSecondaryContainer = Color(0xFFE0E7F7),
    surfaceContainerLow = Color(0xFF14171D),
    surfaceContainer = Color(0xFF1E222B),
    surfaceContainerHigh = Color(0xFF2A2F3B),
    onSurface = Color(0xFFE9EDF5),
    onSurfaceVariant = Color(0xFFA5AEBE),
    outline = Color(0xFF7A8496),
    outlineVariant = Color(0xFF3E4656),
    background = Color.Black,
    onBackground = Color(0xFFF2F5FC),
    error = Color(0xFFFF8A96),
    errorDim = Color(0xFFE66B78),
    errorContainer = Color(0xFF5A1D26),
    onError = Color(0xFF28060A),
    onErrorContainer = Color(0xFFFFD9DE),
)

private fun buildWearExpressiveScheme(seed: Color): ColorScheme {
    val primary = DynamicColorExtractor.normalizeAmoledAccent(seed)
    val primaryDim = DynamicColorExtractor.shiftHue(primary, 0f, 0.44f, 0.78f)
    val primaryContainer = DynamicColorExtractor.shiftHue(primary, -4f, 0.48f, 0.30f)
    val onPrimary = Color(0xFF101622)
    val onPrimaryContainer = DynamicColorExtractor.shiftHue(primary, 0f, 0.18f, 0.96f)
    val secondary = DynamicColorExtractor.shiftHue(primary, 16f, 0.30f, 0.84f)
    val secondaryDim = DynamicColorExtractor.shiftHue(primary, 16f, 0.28f, 0.72f)
    val secondaryContainer = DynamicColorExtractor.shiftHue(primary, 12f, 0.30f, 0.26f)
    val onSecondary = Color(0xFF141B28)
    val onSecondaryContainer = DynamicColorExtractor.shiftHue(primary, 14f, 0.16f, 0.94f)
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
        surfaceContainerLow = Color(0xFF14171D),
        surfaceContainer = Color(0xFF1E222B),
        surfaceContainerHigh = Color(0xFF2A2F3B),
        onSurface = Color(0xFFE9EDF5),
        onSurfaceVariant = Color(0xFFA5AEBE),
        outline = Color(0xFF7A8496),
        outlineVariant = Color(0xFF3E4656),
        background = Color.Black,
        onBackground = Color(0xFFF2F5FC),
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
    customFontFamily: FontFamily? = null,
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
                preset == ThemePreset.SYSTEM_DYNAMIC -> DynamicColorExtractor.readSystemAccentSeed(context) ?: Color(0xFF9FB8FF)
                else -> preset.previewPrimary
            }
            val animSeed by animateColorAsState(
                targetValue = targetSeed,
                animationSpec = tween(durationMillis = MotionTokens.THEME_COLOR_MS),
                label = "wear_theme_seed",
            )
            remember(animSeed) { buildWearExpressiveScheme(animSeed) }
        }
    }
    val typography = remember(customFontFamily) {
        if (customFontFamily != null) Typography(defaultFontFamily = customFontFamily) else Typography()
    }
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
