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
        subtitle = "随播放曲目封面平滑流转",
        previewPrimary = Color(0xFF47FFB8),
        previewSecondary = Color(0xFF8BB8FF),
    ),
    DYNAMIC_SYSTEM(
        id = "dynamic_system",
        title = "系统表盘取色",
        subtitle = "跟随手表系统主题主色",
        previewPrimary = Color(0xFF7EC8FF),
        previewSecondary = Color(0xFF96E6B3),
    ),
    MINT_SODA(
        id = "mint_soda",
        title = "汽水薄荷",
        subtitle = "清透薄荷青与冰蓝",
        previewPrimary = Color(0xFF47FFB8),
        previewSecondary = Color(0xFF5CE1FF),
    ),
    NEON_VIOLET(
        id = "neon_violet",
        title = "电音紫韵",
        subtitle = "深邃霓虹紫与微光粉",
        previewPrimary = Color(0xFFC792FF),
        previewSecondary = Color(0xFFFF8AD8),
    ),
    SUNSET_CITRUS(
        id = "sunset_citrus",
        title = "落日橘汽",
        subtitle = "柔和甜橙与珊瑚暖调",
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

/**
 * v7 高定 AMOLED 中性深炭灰配色体系：
 * - 彻底摒弃把列表卡片染成发脏灰绿/灰蓝的浑浊底色；
 * - 卡片统一回归精致深炭灰（#111318 / #171A21 / #222630），仅把动态主色聚焦于主按钮、高亮状态与流光氛围。
 */
private fun buildColorSchemeFromSeed(
    seedPrimary: Color,
    explicitSecondary: Color? = null,
): ColorScheme {
    val primary = DynamicColorExtractor.normalizeAmoledAccent(seedPrimary)
    val primaryDim = DynamicColorExtractor.shiftHue(primary, 0f, 0.90f, 0.74f)
    val primaryContainer = DynamicColorExtractor.shiftHue(primary, 0f, 0.62f, 0.23f)
    val onPrimary = Color(0xFF0A0D10)
    val onPrimaryContainer = Color(0xFFF4F7FA)

    val secondary = explicitSecondary?.let { DynamicColorExtractor.normalizeAmoledAccent(it) }
        ?: DynamicColorExtractor.shiftHue(primary, 32f, 0.84f, 0.90f)
    val secondaryDim = DynamicColorExtractor.shiftHue(secondary, 0f, 0.88f, 0.72f)
    val secondaryContainer = Color(0xFF1E222B)
    val onSecondary = Color(0xFF0A0D10)
    val onSecondaryContainer = Color(0xFFE8EEF5)

    val tertiary = DynamicColorExtractor.shiftHue(primary, -34f, 0.80f, 0.88f)
    val tertiaryDim = DynamicColorExtractor.shiftHue(tertiary, 0f, 0.85f, 0.68f)
    val tertiaryContainer = Color(0xFF1D2029)
    val onTertiary = Color(0xFF0A0D10)
    val onTertiaryContainer = Color(0xFFE8EEF5)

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
        surfaceContainerLow = Color(0xFF101217),
        surfaceContainer = Color(0xFF171A21),
        surfaceContainerHigh = Color(0xFF232732),
        onSurface = Color(0xFFF4F7FA),
        onSurfaceVariant = Color(0xFF9AA4B2),
        outline = Color(0xFF343B48),
        outlineVariant = Color(0xFF232833),
        background = Color.Black,
        onBackground = Color(0xFFF4F7FA),
        error = Color(0xFFFF6B7A),
        errorDim = Color(0xFFD64B5A),
        errorContainer = Color(0xFF3A131A),
        onError = Color(0xFF300009),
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

    val animSpec = tween<Color>(durationMillis = 360)
    val primary by animateColorAsState(targetScheme.primary, animSpec, label = "primary")
    val primaryDim by animateColorAsState(targetScheme.primaryDim, animSpec, label = "primaryDim")
    val primaryContainer by animateColorAsState(targetScheme.primaryContainer, animSpec, label = "primaryContainer")
    val secondary by animateColorAsState(targetScheme.secondary, animSpec, label = "secondary")

    val animatedScheme = ColorScheme(
        primary = primary,
        primaryDim = primaryDim,
        primaryContainer = primaryContainer,
        onPrimary = targetScheme.onPrimary,
        onPrimaryContainer = targetScheme.onPrimaryContainer,
        secondary = secondary,
        secondaryDim = targetScheme.secondaryDim,
        secondaryContainer = targetScheme.secondaryContainer,
        onSecondary = targetScheme.onSecondary,
        onSecondaryContainer = targetScheme.onSecondaryContainer,
        tertiary = targetScheme.tertiary,
        tertiaryDim = targetScheme.tertiaryDim,
        tertiaryContainer = targetScheme.tertiaryContainer,
        onTertiary = targetScheme.onTertiary,
        onTertiaryContainer = targetScheme.onTertiaryContainer,
        surfaceContainerLow = targetScheme.surfaceContainerLow,
        surfaceContainer = targetScheme.surfaceContainer,
        surfaceContainerHigh = targetScheme.surfaceContainerHigh,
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
