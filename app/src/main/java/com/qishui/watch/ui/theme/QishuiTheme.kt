package com.qishui.watch.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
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
    DYNAMIC_COVER(
        id = "dynamic_cover",
        title = "封面动态取色",
        subtitle = "随歌单与曲目封面自动变色",
        previewPrimary = Color(0xFF47FFB8),
        previewSecondary = Color(0xFFC792FF),
    ),
    DYNAMIC_SYSTEM(
        id = "dynamic_system",
        title = "系统表盘取色",
        subtitle = "跟随手表系统动态主题色",
        previewPrimary = Color(0xFF6CC4FF),
        previewSecondary = Color(0xFF96E6B3),
    ),
    MINT_SODA(
        id = "mint_soda",
        title = "汽水薄荷",
        subtitle = "经典清透薄荷青与冰蓝",
        previewPrimary = Color(0xFF47FFB8),
        previewSecondary = Color(0xFF5CE1FF),
    ),
    NEON_VIOLET(
        id = "neon_violet",
        title = "电音紫韵",
        subtitle = "夜幕霓虹紫与微光樱粉",
        previewPrimary = Color(0xFFC792FF),
        previewSecondary = Color(0xFFFF8AD8),
    ),
    SUNSET_CITRUS(
        id = "sunset_citrus",
        title = "落日橘汽",
        subtitle = "元气甜橙与微醺珊瑚红",
        previewPrimary = Color(0xFFFFB169),
        previewSecondary = Color(0xFFFF7D7D),
    ),
    DEEP_OCEAN(
        id = "deep_ocean",
        title = "深海星蓝",
        subtitle = "静谧星海蓝与极光青",
        previewPrimary = Color(0xFF6CC4FF),
        previewSecondary = Color(0xFF54F0D8),
    ),
    SAKURA_ROSE(
        id = "sakura_rose",
        title = "樱花绯红",
        subtitle = "柔光蔷薇粉与蜜桃金",
        previewPrimary = Color(0xFFFF8FB1),
        previewSecondary = Color(0xFFFFC49B),
    ),
    AMBER_GOLD(
        id = "amber_gold",
        title = "琥珀黑金",
        subtitle = "黑胶质感香槟金与暖铜",
        previewPrimary = Color(0xFFFFD166),
        previewSecondary = Color(0xFFF4A261),
    );

    companion object {
        fun fromId(id: String?): ThemePreset {
            return entries.firstOrNull { it.id == id } ?: DYNAMIC_COVER
        }
    }
}

private fun buildColorSchemeFromSeed(
    seedPrimary: Color,
    explicitSecondary: Color? = null,
): ColorScheme {
    val primary = DynamicColorExtractor.normalizeAmoledAccent(seedPrimary)
    val primaryDim = DynamicColorExtractor.shiftHue(primary, 0f, 0.95f, 0.72f)
    val primaryContainer = DynamicColorExtractor.shiftHue(primary, 0f, 0.90f, 0.22f)
    val onPrimary = DynamicColorExtractor.shiftHue(primary, 0f, 1.0f, 0.11f)
    val onPrimaryContainer = DynamicColorExtractor.shiftHue(primary, 0f, 0.35f, 0.96f)

    val secondary = explicitSecondary?.let { DynamicColorExtractor.normalizeAmoledAccent(it) }
        ?: DynamicColorExtractor.shiftHue(primary, 36f, 0.92f, 0.92f)
    val secondaryDim = DynamicColorExtractor.shiftHue(secondary, 0f, 0.95f, 0.70f)
    val secondaryContainer = DynamicColorExtractor.shiftHue(secondary, 0f, 0.85f, 0.21f)
    val onSecondary = DynamicColorExtractor.shiftHue(secondary, 0f, 1.0f, 0.11f)
    val onSecondaryContainer = DynamicColorExtractor.shiftHue(secondary, 0f, 0.35f, 0.96f)

    val tertiary = DynamicColorExtractor.shiftHue(primary, -34f, 0.85f, 0.90f)
    val tertiaryDim = DynamicColorExtractor.shiftHue(tertiary, 0f, 0.90f, 0.68f)
    val tertiaryContainer = DynamicColorExtractor.shiftHue(tertiary, 0f, 0.80f, 0.20f)
    val onTertiary = DynamicColorExtractor.shiftHue(tertiary, 0f, 1.0f, 0.11f)
    val onTertiaryContainer = DynamicColorExtractor.shiftHue(tertiary, 0f, 0.35f, 0.96f)

    // 极低饱和度微染深色容器，保持 AMOLED 纯黑高级质感同时带出主题氛围
    val surfaceLow = DynamicColorExtractor.shiftHue(primary, 0f, 0.32f, 0.10f)
    val surfaceMid = DynamicColorExtractor.shiftHue(primary, 0f, 0.36f, 0.14f)
    val surfaceHigh = DynamicColorExtractor.shiftHue(primary, 0f, 0.40f, 0.19f)
    val onSurfaceVariant = DynamicColorExtractor.shiftHue(primary, 0f, 0.22f, 0.72f)
    val outline = DynamicColorExtractor.shiftHue(primary, 0f, 0.34f, 0.32f)
    val outlineVariant = DynamicColorExtractor.shiftHue(primary, 0f, 0.34f, 0.20f)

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
        tertiary = tertiary,
        tertiaryDim = tertiaryDim,
        tertiaryContainer = tertiaryContainer,
        onTertiary = onTertiary,
        onTertiaryContainer = onTertiaryContainer,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceMid,
        surfaceContainerHigh = surfaceHigh,
        onSurface = Color(0xFFF3F8F6),
        onSurfaceVariant = onSurfaceVariant,
        outline = outline,
        outlineVariant = outlineVariant,
        background = Color.Black,
        onBackground = Color(0xFFF3F8F6),
        error = Color(0xFFFF6B7A),
        errorDim = Color(0xFFD64B5A),
        errorContainer = Color(0xFF47121A),
        onError = Color(0xFF3B000B),
        onErrorContainer = Color(0xFFFFD9DC),
    )
}

@Composable
fun QishuiWatchTheme(
    preset: ThemePreset,
    coverSeedColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemSeed = DynamicColorExtractor.readSystemAccentSeed(context)

    val targetScheme = when (preset) {
        ThemePreset.DYNAMIC_COVER -> {
            val effectiveSeed = coverSeedColor ?: systemSeed ?: ThemePreset.MINT_SODA.previewPrimary
            buildColorSchemeFromSeed(effectiveSeed)
        }
        ThemePreset.DYNAMIC_SYSTEM -> {
            val effectiveSeed = systemSeed ?: ThemePreset.MINT_SODA.previewPrimary
            buildColorSchemeFromSeed(effectiveSeed)
        }
        else -> {
            buildColorSchemeFromSeed(
                seedPrimary = preset.previewPrimary,
                explicitSecondary = preset.previewSecondary,
            )
        }
    }

    val animSpec = tween<Color>(durationMillis = 380)
    val primary by animateColorAsState(targetScheme.primary, animSpec, label = "primary")
    val primaryDim by animateColorAsState(targetScheme.primaryDim, animSpec, label = "primaryDim")
    val primaryContainer by animateColorAsState(targetScheme.primaryContainer, animSpec, label = "primaryContainer")
    val onPrimary by animateColorAsState(targetScheme.onPrimary, animSpec, label = "onPrimary")
    val onPrimaryContainer by animateColorAsState(targetScheme.onPrimaryContainer, animSpec, label = "onPrimaryContainer")
    val secondary by animateColorAsState(targetScheme.secondary, animSpec, label = "secondary")
    val secondaryContainer by animateColorAsState(targetScheme.secondaryContainer, animSpec, label = "secondaryContainer")
    val surfaceLow by animateColorAsState(targetScheme.surfaceContainerLow, animSpec, label = "surfaceLow")
    val surfaceMid by animateColorAsState(targetScheme.surfaceContainer, animSpec, label = "surfaceMid")
    val surfaceHigh by animateColorAsState(targetScheme.surfaceContainerHigh, animSpec, label = "surfaceHigh")

    val animatedScheme = ColorScheme(
        primary = primary,
        primaryDim = primaryDim,
        primaryContainer = primaryContainer,
        onPrimary = onPrimary,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        secondaryDim = targetScheme.secondaryDim,
        secondaryContainer = secondaryContainer,
        onSecondary = targetScheme.onSecondary,
        onSecondaryContainer = targetScheme.onSecondaryContainer,
        tertiary = targetScheme.tertiary,
        tertiaryDim = targetScheme.tertiaryDim,
        tertiaryContainer = targetScheme.tertiaryContainer,
        onTertiary = targetScheme.onTertiary,
        onTertiaryContainer = targetScheme.onTertiaryContainer,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = surfaceMid,
        surfaceContainerHigh = surfaceHigh,
        onSurface = targetScheme.onSurface,
        onSurfaceVariant = targetScheme.onSurfaceVariant,
        outline = targetScheme.outline,
        outlineVariant = targetScheme.outlineVariant,
        background = targetScheme.background,
        onBackground = targetScheme.onBackground,
        error = targetScheme.error,
        errorDim = targetScheme.errorDim,
        errorContainer = targetScheme.errorContainer,
        onError = targetScheme.onError,
        onErrorContainer = targetScheme.onErrorContainer,
    )

    MaterialTheme(
        colorScheme = animatedScheme,
        content = content,
    )
}
