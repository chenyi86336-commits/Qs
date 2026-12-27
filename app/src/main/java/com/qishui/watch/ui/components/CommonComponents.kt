package com.qishui.watch.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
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
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
fun CoverThumbnail(
    bitmap: Bitmap?,
    fallbackText: String = "♪",
    size: Dp = 36.dp,
    cornerRadius: Dp = 10.dp,
    isPlayingOverlay: Boolean = false,
) {
    val container = MaterialTheme.colorScheme.primaryContainer
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(container),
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

@Composable
fun RhythmVisualizerBar(
    isPlaying: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "rhythm_wave")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "rhythm_phase",
        )
        value
    } else {
        0f
    }

    Canvas(modifier = modifier) {
        val bars = 16
        val gap = size.width * 0.024f
        val barW = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1.5f)
        val center = (bars - 1) / 2f

        for (i in 0 until bars) {
            val normDist = abs(i - center) / center
            val envelope = 1f - 0.58f * normDist * normDist
            val wave = if (isPlaying) {
                val w1 = abs(sin(phase * 1.0f + i * 0.62f))
                val w2 = abs(sin(phase * 2.0f - i * 0.41f))
                (0.22f + 0.78f * (0.62f * w1 + 0.38f * w2)) * envelope
            } else {
                0.18f * envelope
            }

            val barH = (size.height * wave).coerceAtLeast(2.dp.toPx())
            val x = i * (barW + gap)
            val y = (size.height - barH) / 2f
            val col = if (i % 2 == 0) primaryColor else secondaryColor
            drawRoundRect(
                color = col.copy(alpha = if (isPlaying) 0.76f else 0.32f),
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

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
    val coverBmp = rememberCoverBitmap(track.cover, maxSizePx = 72)
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val container = MaterialTheme.colorScheme.primaryContainer
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(container)
            .border(0.8.dp, primary.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenPlayer)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverThumbnail(
            bitmap = coverBmp,
            fallbackText = "♪",
            size = 34.dp,
            cornerRadius = 9.dp,
            isPlayingOverlay = isPlaying,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = track.name,
                    color = onContainer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isRoaming) {
                    AccentBadge(label = "漫游")
                }
            }
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = if (isPreparing) "流式解密中..." else track.artist,
                color = onContainer.copy(alpha = 0.76f),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(primary)
                .clickable(onClick = onTogglePlayPause),
            contentAlignment = Alignment.Center,
        ) {
            if (isPreparing) {
                QishuiLoadingRing(
                    size = 14.dp,
                    strokeWidth = 2.dp,
                    color = onPrimary,
                    trackColor = onPrimary.copy(alpha = 0.25f),
                )
            } else if (isPlaying) {
                VectorPauseIcon(color = onPrimary, size = 13.dp)
            } else {
                VectorPlayIcon(color = onPrimary, size = 13.dp)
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

@Composable
fun VectorHeartIcon(
    color: Color,
    filled: Boolean,
    size: Dp = 15.dp,
) {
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
fun VectorRadioIcon(
    color: Color,
    size: Dp = 15.dp,
) {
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
fun VectorPlayIcon(color: Color, size: Dp = 22.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.28f, h * 0.16f)
            lineTo(w * 0.84f, h * 0.50f)
            lineTo(w * 0.28f, h * 0.84f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
fun VectorPauseIcon(color: Color, size: Dp = 22.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.24f
        val barH = h * 0.66f
        val top = h * 0.17f
        val radius = CornerRadius(w * 0.08f, w * 0.08f)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.20f, top),
            size = Size(barW, barH),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.56f, top),
            size = Size(barW, barH),
            cornerRadius = radius,
        )
    }
}

@Composable
fun VectorPrevIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.16f, h * 0.20f),
            size = Size(w * 0.13f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
        )
        val path = Path().apply {
            moveTo(w * 0.82f, h * 0.20f)
            lineTo(w * 0.34f, h * 0.50f)
            lineTo(w * 0.82f, h * 0.80f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

@Composable
fun VectorNextIcon(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.20f)
            lineTo(w * 0.66f, h * 0.50f)
            lineTo(w * 0.18f, h * 0.80f)
            close()
        }
        drawPath(path = path, color = color)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.71f, h * 0.20f),
            size = Size(w * 0.13f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
        )
    }
}

@Composable
fun VectorQueueIcon(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = h * 0.12f
        val yList = floatArrayOf(0.24f, 0.50f, 0.76f)
        for (i in yList.indices) {
            val y = h * yList[i]
            val endX = if (i == 2) w * 0.68f else w * 0.88f
            drawLine(
                color = color,
                start = Offset(w * 0.14f, y),
                end = Offset(endX, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun VectorEqIcon(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.14f
        drawLine(color, Offset(w * 0.20f, h * 0.82f), Offset(w * 0.20f, h * 0.42f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.50f, h * 0.82f), Offset(w * 0.50f, h * 0.18f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.80f, h * 0.82f), Offset(w * 0.80f, h * 0.52f), stroke, StrokeCap.Round)
    }
}

@Composable
fun VectorLoopIcon(color: Color, isSingle: Boolean = false, isShuffle: Boolean = false, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = h * 0.11f
        if (isShuffle) {
            drawLine(color, Offset(w * 0.15f, h * 0.72f), Offset(w * 0.85f, h * 0.28f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.15f, h * 0.28f), Offset(w * 0.85f, h * 0.72f), stroke, StrokeCap.Round)
        } else {
            drawArc(
                color = color,
                startAngle = -140f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = Offset(w * 0.16f, h * 0.16f),
                size = Size(w * 0.68f, h * 0.68f),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (isSingle) {
                drawCircle(color = color, radius = w * 0.10f, center = Offset(w * 0.50f, h * 0.50f))
            }
        }
    }
}
