package com.qishui.watch.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

private val QishuiColorScheme = ColorScheme(
    primary = Color(0xFF47FFB8),
    primaryDim = Color(0xFF22C98A),
    primaryContainer = Color(0xFF0E382C),
    onPrimary = Color(0xFF002116),
    onPrimaryContainer = Color(0xFFA6FFE0),
    secondary = Color(0xFF5CE1FF),
    secondaryDim = Color(0xFF25B3D6),
    secondaryContainer = Color(0xFF0C2E3A),
    onSecondary = Color(0xFF001F29),
    onSecondaryContainer = Color(0xFFC4F3FF),
    tertiary = Color(0xFF8BE9FD),
    tertiaryDim = Color(0xFF4EC2DB),
    tertiaryContainer = Color(0xFF14313D),
    onTertiary = Color(0xFF001F27),
    onTertiaryContainer = Color(0xFFD0F6FF),
    surfaceContainerLow = Color(0xFF10171B),
    surfaceContainer = Color(0xFF162026),
    surfaceContainerHigh = Color(0xFF1E2B33),
    onSurface = Color(0xFFF2FAF7),
    onSurfaceVariant = Color(0xFF9EB3B0),
    outline = Color(0xFF394E4B),
    outlineVariant = Color(0xFF233230),
    background = Color.Black,
    onBackground = Color(0xFFF2FAF7),
    error = Color(0xFFFF6B7A),
    errorDim = Color(0xFFD64B5A),
    errorContainer = Color(0xFF47121A),
    onError = Color(0xFF3B000B),
    onErrorContainer = Color(0xFFFFD9DC),
)

@Composable
fun QishuiWatchTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = QishuiColorScheme,
        content = content,
    )
}
