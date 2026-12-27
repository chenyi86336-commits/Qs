package com.qishui.watch.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * 1:1 复刻 WearRipple 极坐标余弦波 Path 公式（AbstractC6195$.m10318$）：
 * - 10 瓣花瓣波峰 (* 10.0f)
 * - 0.05f 波幅（半径在 0.95R ~ 1.05R 间平滑起伏）
 * - 每 3° 采样一个顶点
 */
fun buildWearRipplePolarWavePath(
    radius: Float,
    morph: Float,
    rotationDeg: Float,
    startAngleRad: Float,
    sweepRad: Float,
    center: Offset,
): Path {
    val path = Path()
    val sweepDeg = Math.toDegrees(sweepRad.toDouble())
    val steps = max(2, (sweepDeg / 3.0).toInt())
    val rotRad = 0.017453292f * rotationDeg
    for (i in 0..steps) {
        val angle = (i.toFloat() / steps.toFloat()) * sweepRad + startAngleRad
        val waveRadius = radius * (1.0f + 0.05f * cos((angle - rotRad) * 10.0f))
        val r = lerp(radius, waveRadius, morph)
        val x = center.x + r * cos(angle)
        val y = center.y + r * sin(angle)
        if (i == 0) {
            path.moveTo(x, y)
        } else {
            path.lineTo(x, y)
        }
    }
    if (sweepRad >= 6.2731853f) {
        path.close()
    }
    return path
}

/**
 * 1:1 复刻 WearRipple 10 瓣花瓣波浪主按钮 + 紧贴外圈 10 波浪进度环 + 直立双四边形形变 Play/Pause 图标：
 * - 播放态 morph = 1f（10 瓣花瓣），暂停态 morph = 0f（正圆），无回弹 spring(1f, 200f)
 * - 播放时以 -6°/秒（60 秒一圈）逆时针慢转，息屏自动停转
 * - 内嵌双四边形形变图标始终保持绝对直立
 */
@Composable
fun WearRipplePetalPlayButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    progress: Float,
    buttonColor: Color,
    iconColor: Color,
    ringColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
) {
    val morph by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.0f,
        animationSpec = spring(dampingRatio = 1.0f, stiffness = 200.0f),
        label = "petal_morph",
    )

    val clampedProgress = if (progress >= 0.99f) 1.0f else progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedProgress,
        animationSpec = if (clampedProgress >= 1.0f) {
            tween(durationMillis = 100)
        } else {
            spring(dampingRatio = 1.0f, stiffness = 50.0f)
        },
        label = "wavy_progress",
    )

    var rotationDeg by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // 播放态且亮屏时逆时针 6°/秒 缓慢旋转，息屏/暂停立即停止零耗电
    LaunchedEffect(lifecycleOwner, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastNanos > 0L) {
                        val dtSec = ((frameNanos - lastNanos) / 1_000_000_000.0f).coerceIn(0f, 0.1f)
                        rotationDeg = (rotationDeg - dtSec * 6.0f) % 360.0f
                    }
                    lastNanos = frameNanos
                }
            }
        }
    }

    val fullCircleRad = (2.0 * PI).toFloat()
    val startTopRad = (-PI / 2.0).toFloat()

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val strokePx = 4.6.dp.toPx()

            // 对齐 WearRipple：buttonRadius ≈ 0.365 * minDim，外圈贴身波浪环在其外侧留出呼吸间距
            val buttonRadius = minDim * 0.355f
            val ringRadius = (buttonRadius + strokePx * 1.45f).coerceAtMost((minDim / 2f) - strokePx * 0.8f)

            // 1. 外圈未播波浪底轨 (alpha = 0.22f)
            val trackPath = buildWearRipplePolarWavePath(
                radius = ringRadius,
                morph = morph,
                rotationDeg = rotationDeg,
                startAngleRad = startTopRad,
                sweepRad = fullCircleRad,
                center = center,
            )
            drawPath(
                path = trackPath,
                color = ringColor.copy(alpha = 0.22f),
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // 2. 外圈已播波浪进度弧（从 12 点 -90° 顺时针展开）
            if (animatedProgress > 0.004f) {
                val sweepRad = fullCircleRad * animatedProgress.coerceIn(0.004f, 1.0f)
                val progressPath = buildWearRipplePolarWavePath(
                    radius = ringRadius,
                    morph = morph,
                    rotationDeg = rotationDeg,
                    startAngleRad = startTopRad,
                    sweepRad = sweepRad,
                    center = center,
                )
                drawPath(
                    path = progressPath,
                    color = ringColor,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            } else {
                // 0 进度时在 12 点位置点亮 WearRipple 同款起始光点
                val rotRad = 0.017453292f * rotationDeg
                val r0 = lerp(ringRadius, ringRadius * (1.0f + 0.05f * cos((startTopRad - rotRad) * 10.0f)), morph)
                drawCircle(
                    color = ringColor.copy(alpha = 0.9f),
                    radius = strokePx * 0.52f,
                    center = Offset(center.x, center.y - r0),
                )
            }

            // 3. 中央 10 瓣花瓣波浪主按钮本体
            val bodyPath = buildWearRipplePolarWavePath(
                radius = buttonRadius,
                morph = morph,
                rotationDeg = rotationDeg,
                startAngleRad = 0f,
                sweepRad = fullCircleRad,
                center = center,
            )
            drawPath(
                path = bodyPath,
                color = buttonColor,
                style = Fill,
            )
        }

        // 4. 中央直立双四边形形变 Play/Pause 图标（或加载环）
        if (isLoading) {
            QishuiLoadingRing(
                size = 28.dp,
                strokeWidth = 3.dp,
                color = iconColor,
                trackColor = iconColor.copy(alpha = 0.22f),
            )
        } else {
            MorphingPlayPauseIcon(
                progress = morph,
                color = iconColor,
                size = 34.dp,
                modifier = Modifier.graphicsLayer { rotationZ = 0f },
            )
        }
    }
}

/**
 * 1:1 复刻 WearRipple 双四边形顶点插值形变 Play/Pause 图标（AbstractC1529$.m4011$）：
 * - progress = 0f：播放三角形（x: 0.32..0.85, y: 0.18..0.82）拆为上下两半四边形
 * - progress = 1f：暂停双竖条（barW: 0.22, gap: 0.16, barH: 0.65）
 */
@Composable
fun MorphingPlayPauseIcon(
    progress: Float,
    color: Color,
    size: Dp = 34.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val t = progress.coerceIn(0f, 1f)

        // 左条 / 三角形上半边
        val pauseLeftX0 = 0.20f
        val pauseLeftX1 = 0.42f
        val pauseRightX0 = 0.58f
        val pauseRightX1 = 0.80f
        val pauseTop = 0.175f
        val pauseBottom = 0.825f

        val playLeft = 0.32f
        val playMidX = 0.585f
        val playTipX = 0.85f
        val playTop = 0.18f
        val playMidY = 0.50f
        val playBottom = 0.82f

        val leftQuad = Path().apply {
            moveTo(w * lerp(playLeft, pauseLeftX0, t), h * lerp(playTop, pauseTop, t))
            lineTo(w * lerp(playMidX, pauseLeftX1, t), h * lerp(0.34f, pauseTop, t))
            lineTo(w * lerp(playMidX, pauseLeftX1, t), h * lerp(0.66f, pauseBottom, t))
            lineTo(w * lerp(playLeft, pauseLeftX0, t), h * lerp(playBottom, pauseBottom, t))
            close()
        }

        val rightQuad = Path().apply {
            moveTo(w * lerp(playMidX, pauseRightX0, t), h * lerp(0.34f, pauseTop, t))
            lineTo(w * lerp(playTipX, pauseRightX1, t), h * lerp(playMidY, pauseTop, t))
            lineTo(w * lerp(playTipX, pauseRightX1, t), h * lerp(playMidY, pauseBottom, t))
            lineTo(w * lerp(playMidX, pauseRightX0, t), h * lerp(0.66f, pauseBottom, t))
            close()
        }

        drawPath(path = leftQuad, color = color, style = Fill)
        drawPath(path = rightQuad, color = color, style = Fill)
    }
}
