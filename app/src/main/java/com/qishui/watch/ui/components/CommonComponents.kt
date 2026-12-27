package com.qishui.watch.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// ============================================================
// v8.1 Studio 高定视觉组件体系（Liquid Obsidian + Wear OS 6 Expressive）
// ============================================================

/**
 * 全站动态环境光晕背景：
 * 彻底告别死黑平面，在纯黑 AMOLED 底层上方铺设一层随当前封面/主题主色柔和弥散的顶部星云极光，
 * 让列表页与播放页的 6 色流体背景形成统一的高定空间纵深感。
 */
@Composable
fun AmbientBackdropCanvas(
    accentColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.secondary,
    intensity: Float = 1.0f,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(Color.Black)
        val w = size.width
        val h = size.height
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = (0.30f * intensity).coerceIn(0f, 0.55f)),
                    accentColor.copy(alpha = (0.11f * intensity).coerceIn(0f, 0.25f)),
                    Color.Transparent,
                ),
                center = Offset(w * 0.30f, h * 0.06f),
                radius = w * 0.82f,
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    secondaryColor.copy(alpha = (0.20f * intensity).coerceIn(0f, 0.45f)),
                    secondaryColor.copy(alpha = (0.06f * intensity).coerceIn(0f, 0.16f)),
                    Color.Transparent,
                ),
                center = Offset(w * 0.80f, h * 0.22f),
                radius = w * 0.72f,
            )
        )
        drawRect(
            brush = Brush.verticalGradient(
                0.00f to Color.Transparent,
                0.55f to Color(0x66000000),
                1.00f to Color(0xE8000000),
            )
        )
    }
}

/**
 * 旗舰液态黑曜石玻璃卡片：
 * - 上亮下暗渐变蓝宝石玻璃高光描边（0.9dp）
 * - 多层半透微磨砂质感渐变底色
 * - 0.96x 弹簧按压回缩 + 线性马达轻震动
 */
@Composable
fun ObsidianGlassCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    highlighted: Boolean = false,
    accentGlow: Color = MaterialTheme.colorScheme.primary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 11.dp, vertical = 9.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 700f),
        label = "glass_card_scale",
    )
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = if (highlighted) {
        Brush.linearGradient(
            colors = listOf(
                accentGlow.copy(alpha = 0.28f),
                Color(0xD6181D29),
            ),
            start = Offset(0f, 0f),
            end = Offset(400f, 180f),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                if (isPressed) Color(0xE6252B3B) else Color(0xD91B202C),
                if (isPressed) Color(0xE61B202C) else Color(0xCC12151E),
            ),
        )
    }
    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            if (highlighted) accentGlow.copy(alpha = 0.65f) else Color(0x36FFFFFF),
            if (highlighted) accentGlow.copy(alpha = 0.16f) else Color(0x0DFFFFFF),
        ),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bgBrush)
            .border(width = 0.9.dp, brush = borderBrush, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun SectionLabelRow(
    title: String,
    trailing: String = "",
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 3.dp, height = 10.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Text(
                text = title,
                color = Color(0xFFE6EEF8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.3.sp,
                maxLines = 1,
            )
        }
        if (trailing.isNotBlank()) {
            Text(
                text = trailing,
                color = Color(0xFF8C97A8),
                fontSize = 9.sp,
                maxLines = 1,
            )
        }
    }
}

fun platformBrandColor(platformCode: String): Color {
    return when (platformCode.trim().lowercase()) {
        "tx" -> Color(0xFF31D684)
        "wy" -> Color(0xFFFF5C6C)
        "kw" -> Color(0xFFFFC14D)
        "kg" -> Color(0xFF47B2FF)
        "mg" -> Color(0xFFDF7BFF)
        "soda" -> Color(0xFF47FFB8)
        else -> Color(0xFF8EC5FF)
    }
}

@Composable
fun PlatformColorBadge(platformCode: String, label: String) {
    val tint = platformBrandColor(platformCode)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.20f))
            .border(0.6.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 5.5.dp, vertical = 1.dp),
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
fun QishuiLoadingRing(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    strokeWidth: Dp = 3.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    val transition = rememberInfiniteTransition(label = "loading_ring")
    val startAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring_angle",
    )
    Canvas(modifier = modifier.size(size)) {
        val strokePx = strokeWidth.toPx()
        drawCircle(
            color = trackColor,
            style = Stroke(width = strokePx),
        )
        drawArc(
            color = color,
            startAngle = startAngle,
            sweepAngle = 115f,
            useCenter = false,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
    }
}

@Composable
fun AccentBadge(
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 1.5.dp),
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
fun CoverThumbnail(
    bitmap: Bitmap?,
    fallbackText: String = "♪",
    size: Dp = 38.dp,
    cornerRadius: Dp = 11.dp,
    isPlayingOverlay: Boolean = false,
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF283042), Color(0xFF171C26)),
                )
            )
            .border(0.7.dp, Color(0x2AFFFFFF), RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        } else {
            Text(
                text = fallbackText,
                color = accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (isPlayingOverlay) {
            Box(
                modifier = Modifier
                    .size(size)
                    .background(Color(0x88000000)),
                contentAlignment = Alignment.Center,
            ) {
                MiniEqualizerBars(isPlaying = true, color = accent, width = 14.dp, height = 12.dp)
            }
        }
    }
}

@Composable
fun MiniEqualizerBars(
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    width: Dp = 14.dp,
    height: Dp = 12.dp,
) {
    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "mini_eq")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "mini_eq_phase",
        )
        value
    } else {
        0f
    }

    Canvas(modifier = Modifier.size(width = width, height = height)) {
        val barCount = 3
        val gap = size.width * 0.14f
        val barW = (size.width - gap * (barCount - 1)) / barCount
        val phases = floatArrayOf(0f, 1.9f, 3.6f)
        for (i in 0 until barCount) {
            val amp = if (isPlaying) {
                0.28f + 0.72f * abs(sin(phase + phases[i]))
            } else {
                0.28f + 0.14f * i
            }
            val barH = size.height * amp
            val x = i * (barW + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - barH),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

/**
 * 旗舰级封面背景虚化「正在播放」海报卡片：
 * 底层直接铺设封面图 + 电影暗角渐变 + 顶部微亮高光描边，高级感远超普通纯色胶囊。
 */
@Composable
fun NowPlayingMiniCard(
    track: TrackItem,
    isPlaying: Boolean,
    isPreparing: Boolean,
    isRoaming: Boolean,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val coverBmp = rememberCoverBitmap(track.cover, maxSizePx = 96)
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(shape)
            .background(Color(0xFF171C26))
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(primary.copy(alpha = 0.65f), Color(0x18FFFFFF)),
                ),
                shape = shape,
            )
            .clickable(onClick = onOpenPlayer),
    ) {
        if (coverBmp != null) {
            Image(
                bitmap = coverBmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.36f),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xCC0D1119),
                            Color(0x99121722),
                            primary.copy(alpha = 0.22f),
                        ),
                    )
                ),
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverThumbnail(
                bitmap = coverBmp,
                fallbackText = "♪",
                size = 38.dp,
                cornerRadius = 11.dp,
                isPlayingOverlay = isPlaying,
            )
            Spacer(modifier = Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = track.name,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isRoaming) {
                        AccentBadge(label = "漫游")
                    } else if (track.isLxTrack()) {
                        PlatformColorBadge(track.sourcePlatform, track.sourcePlatform.uppercase())
                    }
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = if (isPreparing) "极速加载中..." else track.artist,
                    color = Color(0xCCDAE4F2),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            TactileGlassButton(
                onClick = onTogglePlayPause,
                shape = CircleShape,
                containerColor = primary,
                pressedColor = primary.copy(alpha = 0.80f),
                borderColor = Color.White.copy(alpha = 0.30f),
                modifier = Modifier.size(34.dp),
            ) {
                if (isPreparing) {
                    QishuiLoadingRing(
                        size = 15.dp,
                        strokeWidth = 2.dp,
                        color = onPrimary,
                        trackColor = onPrimary.copy(alpha = 0.25f),
                    )
                } else if (isPlaying) {
                    VectorPauseIcon(color = onPrimary, size = 14.dp)
                } else {
                    VectorPlayIcon(color = onPrimary, size = 14.dp)
                }
            }
        }
    }
}

fun formatMillis(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

fun formatTrackDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    return formatMillis(durationMs)
}

// ============================================================
// 精致统一线宽矢量图标库
// ============================================================

@Composable
fun VectorChevronRightIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.36f, h * 0.22f)
            lineTo(w * 0.66f, h * 0.50f)
            lineTo(w * 0.36f, h * 0.78f)
        }
        drawPath(path, color = color, style = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun VectorCloseIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.13f
        drawLine(color, Offset(w * 0.26f, h * 0.26f), Offset(w * 0.74f, h * 0.74f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.74f, h * 0.26f), Offset(w * 0.26f, h * 0.74f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorPaletteIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.38f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(width = w * 0.10f))
        drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.36f, h * 0.40f))
        drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.56f, h * 0.34f))
        drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.66f, h * 0.54f))
    }
}

@Composable
fun VectorHeartIcon(color: Color, filled: Boolean, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.86f)
            cubicTo(w * 0.14f, h * 0.62f, w * 0.08f, h * 0.34f, w * 0.24f, h * 0.20f)
            cubicTo(w * 0.35f, h * 0.11f, w * 0.46f, h * 0.18f, w * 0.50f, h * 0.29f)
            cubicTo(w * 0.54f, h * 0.18f, w * 0.65f, h * 0.11f, w * 0.76f, h * 0.20f)
            cubicTo(w * 0.92f, h * 0.34f, w * 0.86f, h * 0.62f, w * 0.50f, h * 0.86f)
            close()
        }
        if (filled) {
            drawPath(path = path, color = color, style = Fill)
        } else {
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
fun VectorRadioIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawCircle(color = color, radius = w * 0.12f, center = Offset(w * 0.50f, h * 0.54f))
        drawArc(
            color = color,
            startAngle = -150f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(w * 0.26f, h * 0.30f),
            size = Size(w * 0.48f, h * 0.48f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawArc(
            color = color.copy(alpha = 0.72f),
            startAngle = -150f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(w * 0.10f, h * 0.14f),
            size = Size(w * 0.80f, h * 0.80f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
fun VectorDownloadIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.66f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.28f, h * 0.46f), Offset(w * 0.50f, h * 0.68f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.72f, h * 0.46f), Offset(w * 0.50f, h * 0.68f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.20f, h * 0.84f), Offset(w * 0.80f, h * 0.84f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorCheckIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.20f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.74f)
            lineTo(w * 0.82f, h * 0.28f)
        }
        drawPath(path, color = color, style = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun VectorSearchIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawCircle(
            color = color,
            radius = w * 0.28f,
            center = Offset(w * 0.44f, h * 0.44f),
            style = Stroke(width = stroke),
        )
        drawLine(color, Offset(w * 0.65f, h * 0.65f), Offset(w * 0.84f, h * 0.84f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorTuneIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawLine(color, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), stroke, StrokeCap.Round)
        drawCircle(color, w * 0.10f, Offset(w * 0.36f, h * 0.30f))
        drawLine(color, Offset(w * 0.16f, h * 0.70f), Offset(w * 0.84f, h * 0.70f), stroke, StrokeCap.Round)
        drawCircle(color, w * 0.10f, Offset(w * 0.64f, h * 0.70f))
    }
}

@Composable
fun VectorTrashIcon(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawLine(color, Offset(w * 0.20f, h * 0.26f), Offset(w * 0.80f, h * 0.26f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.38f, h * 0.16f), Offset(w * 0.62f, h * 0.16f), stroke, StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.26f, h * 0.26f),
            size = Size(w * 0.48f, h * 0.58f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            style = Stroke(width = stroke),
        )
        drawLine(color, Offset(w * 0.42f, h * 0.42f), Offset(w * 0.42f, h * 0.68f), stroke * 0.85f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.58f, h * 0.42f), Offset(w * 0.58f, h * 0.68f), stroke * 0.85f, StrokeCap.Round)
    }
}

@Composable
fun VectorFolderIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.26f)
            lineTo(w * 0.42f, h * 0.26f)
            lineTo(w * 0.52f, h * 0.36f)
            lineTo(w * 0.88f, h * 0.36f)
            lineTo(w * 0.88f, h * 0.78f)
            lineTo(w * 0.12f, h * 0.78f)
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = w * 0.10f, join = StrokeJoin.Round, cap = StrokeCap.Round),
        )
    }
}

@Composable
fun VectorFileJsIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.10f
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.18f, h * 0.12f),
            size = Size(w * 0.64f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = stroke),
        )
        drawLine(color, Offset(w * 0.34f, h * 0.42f), Offset(w * 0.66f, h * 0.42f), stroke * 0.9f, StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.62f), Offset(w * 0.58f, h * 0.62f), stroke * 0.9f, StrokeCap.Round)
    }
}

@Composable
fun VectorPluginIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.36f, h * 0.16f), Offset(w * 0.36f, h * 0.38f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.64f, h * 0.16f), Offset(w * 0.64f, h * 0.38f), stroke, StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.24f, h * 0.38f),
            size = Size(w * 0.52f, h * 0.30f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = Stroke(width = stroke),
        )
        drawLine(color, Offset(w * 0.50f, h * 0.68f), Offset(w * 0.50f, h * 0.86f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorQrIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.09f
        drawRoundRect(color, Offset(w * 0.14f, h * 0.14f), Size(w * 0.28f, h * 0.28f), CornerRadius(2f, 2f), Stroke(stroke))
        drawRoundRect(color, Offset(w * 0.58f, h * 0.14f), Size(w * 0.28f, h * 0.28f), CornerRadius(2f, 2f), Stroke(stroke))
        drawRoundRect(color, Offset(w * 0.14f, h * 0.58f), Size(w * 0.28f, h * 0.28f), CornerRadius(2f, 2f), Stroke(stroke))
        drawCircle(color, w * 0.06f, Offset(w * 0.64f, h * 0.64f))
        drawCircle(color, w * 0.06f, Offset(w * 0.80f, h * 0.80f))
        drawCircle(color, w * 0.05f, Offset(w * 0.80f, h * 0.62f))
    }
}

@Composable
fun VectorPlayIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.28f, h * 0.20f)
            quadraticTo(w * 0.28f, h * 0.14f, w * 0.34f, h * 0.18f)
            lineTo(w * 0.80f, h * 0.46f)
            quadraticTo(w * 0.86f, h * 0.50f, w * 0.80f, h * 0.54f)
            lineTo(w * 0.34f, h * 0.82f)
            quadraticTo(w * 0.28f, h * 0.86f, w * 0.28f, h * 0.80f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
fun VectorPauseIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.23f
        val barH = h * 0.64f
        val top = h * 0.18f
        val radius = CornerRadius(barW * 0.45f, barW * 0.45f)
        drawRoundRect(color = color, topLeft = Offset(w * 0.20f, top), size = Size(barW, barH), cornerRadius = radius)
        drawRoundRect(color = color, topLeft = Offset(w * 0.57f, top), size = Size(barW, barH), cornerRadius = radius)
    }
}

@Composable
fun VectorPrevOutlineIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawLine(color, Offset(w * 0.20f, h * 0.22f), Offset(w * 0.20f, h * 0.78f), stroke, StrokeCap.Round)
        val path = Path().apply {
            moveTo(w * 0.78f, h * 0.22f)
            lineTo(w * 0.36f, h * 0.50f)
            lineTo(w * 0.78f, h * 0.78f)
            close()
        }
        drawPath(path = path, color = color, style = Stroke(width = stroke, join = StrokeJoin.Round))
    }
}

@Composable
fun VectorNextOutlineIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.22f)
            lineTo(w * 0.64f, h * 0.50f)
            lineTo(w * 0.22f, h * 0.78f)
            close()
        }
        drawPath(path = path, color = color, style = Stroke(width = stroke, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.80f, h * 0.22f), Offset(w * 0.80f, h * 0.78f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorMoreDotsIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.10f
        drawCircle(color, r, Offset(w * 0.22f, h * 0.50f))
        drawCircle(color, r, Offset(w * 0.50f, h * 0.50f))
        drawCircle(color, r, Offset(w * 0.78f, h * 0.50f))
    }
}

@Composable
fun VectorLoopIcon(color: Color, isSingle: Boolean = false, isShuffle: Boolean = false, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = h * 0.10f
        if (isShuffle) {
            drawLine(color, Offset(w * 0.16f, h * 0.72f), Offset(w * 0.84f, h * 0.28f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.16f, h * 0.28f), Offset(w * 0.84f, h * 0.72f), stroke, StrokeCap.Round)
        } else {
            drawLine(color, Offset(w * 0.20f, h * 0.34f), Offset(w * 0.78f, h * 0.34f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.65f, h * 0.22f), Offset(w * 0.78f, h * 0.34f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.65f, h * 0.46f), Offset(w * 0.78f, h * 0.34f), stroke, StrokeCap.Round)

            drawLine(color, Offset(w * 0.80f, h * 0.66f), Offset(w * 0.22f, h * 0.66f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.35f, h * 0.54f), Offset(w * 0.22f, h * 0.66f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.35f, h * 0.78f), Offset(w * 0.22f, h * 0.66f), stroke, StrokeCap.Round)

            if (isSingle) {
                drawCircle(color = color, radius = w * 0.08f, center = Offset(w * 0.50f, h * 0.50f))
            }
        }
    }
}

@Composable
fun VectorVolumeIcon(color: Color, loud: Boolean, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val speaker = Path().apply {
            moveTo(w * 0.16f, h * 0.38f)
            lineTo(w * 0.34f, h * 0.38f)
            lineTo(w * 0.54f, h * 0.20f)
            lineTo(w * 0.54f, h * 0.80f)
            lineTo(w * 0.34f, h * 0.62f)
            lineTo(w * 0.16f, h * 0.62f)
            close()
        }
        drawPath(speaker, color = color, style = Fill)
        val stroke = w * 0.08f
        drawArc(
            color = color,
            startAngle = -45f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(w * 0.52f, h * 0.34f),
            size = Size(w * 0.22f, h * 0.32f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        if (loud) {
            drawArc(
                color = color,
                startAngle = -50f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(w * 0.56f, h * 0.22f),
                size = Size(w * 0.32f, h * 0.56f),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
fun VectorWatchDeviceIcon(color: Color, isBluetooth: Boolean, size: Dp = 22.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.09f
        if (isBluetooth) {
            drawArc(
                color = color,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.18f),
                size = Size(w * 0.64f, h * 0.58f),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawRoundRect(color, Offset(w * 0.14f, h * 0.50f), Size(w * 0.18f, h * 0.32f), CornerRadius(w * 0.08f, w * 0.08f))
            drawRoundRect(color, Offset(w * 0.68f, h * 0.50f), Size(w * 0.18f, h * 0.32f), CornerRadius(w * 0.08f, w * 0.08f))
        } else {
            drawRoundRect(color, Offset(w * 0.34f, h * 0.10f), Size(w * 0.32f, h * 0.18f), CornerRadius(w * 0.06f, w * 0.06f))
            drawRoundRect(color, Offset(w * 0.34f, h * 0.72f), Size(w * 0.32f, h * 0.18f), CornerRadius(w * 0.06f, w * 0.06f))
            drawCircle(color = color, radius = w * 0.27f, center = Offset(w * 0.50f, h * 0.50f))
        }
    }
}

@Composable
fun VectorVerifiedBadgeIcon(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.44f, center = Offset(w * 0.50f, h * 0.50f))
        val check = Path().apply {
            moveTo(w * 0.30f, h * 0.51f)
            lineTo(w * 0.45f, h * 0.65f)
            lineTo(w * 0.72f, h * 0.36f)
        }
        drawPath(check, color = Color(0xFF0A141C), style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun VectorDiscIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.40f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(width = w * 0.14f))
        drawCircle(color = color, radius = w * 0.12f, center = Offset(w * 0.50f, h * 0.50f))
    }
}

@Composable
fun VectorPersonIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(color = color, radius = w * 0.19f, center = Offset(w * 0.50f, h * 0.32f))
        val body = Path().apply {
            moveTo(w * 0.18f, h * 0.84f)
            cubicTo(w * 0.18f, h * 0.60f, w * 0.82f, h * 0.60f, w * 0.82f, h * 0.84f)
            close()
        }
        drawPath(body, color = color, style = Fill)
    }
}

@Composable
fun VectorDecoderIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.22f, h * 0.12f),
            size = Size(w * 0.56f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = w * 0.10f),
        )
        drawCircle(color = color, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.32f))
        drawCircle(color = color, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.62f), style = Stroke(width = w * 0.09f))
    }
}
