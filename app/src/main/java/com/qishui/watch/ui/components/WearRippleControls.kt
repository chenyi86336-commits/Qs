package com.qishui.watch.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import com.qishui.watch.player.PlaybackManager
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.launch

/**
 * 精致黄金比例 Wear OS 播控三键组（彻底修复中心播放键变形与顶边）：
 * - 左右切歌：42.dp 纯净圆形按钮（半透暗底 + 极细白边），干练不挤边缘
 * - 居中播放/暂停：64.dp 外圈纤细进度环 + 48.dp 严格同心正圆实心主控键（四周恒定 8dp 呼吸留白，绝不顶破圆环）
 * - 仅中心进度环局部订阅 PlaybackManager.positionMs，零整屏重组！
 */
@Composable
fun LxExpressiveMediaControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    durationMs: Long,
    canSkipPrev: Boolean,
    canSkipNext: Boolean,
    centerEnabled: Boolean,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    val prevSource = remember { MutableInteractionSource() }
    val midSource = remember { MutableInteractionSource() }
    val nextSource = remember { MutableInteractionSource() }

    val prevPressed by prevSource.collectIsPressedAsState()
    val midPressed by midSource.collectIsPressedAsState()
    val nextPressed by nextSource.collectIsPressedAsState()

    val prevScale by animateFloatAsState(
        targetValue = if (prevPressed) 0.88f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 700f),
        label = "prev_scale",
    )
    val midScale by animateFloatAsState(
        targetValue = if (midPressed) 0.91f else 1.0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 680f),
        label = "mid_scale",
    )
    val nextScale by animateFloatAsState(
        targetValue = if (nextPressed) 0.88f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 700f),
        label = "next_scale",
    )

    val iconMorph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "play_icon_morph",
    )

    val sideFill = Color(0x78151923)
    val sideFillPressed = Color(0xB0252C3D)
    val sideBorder = Color(0x1EFFFFFF)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Previous
        Box(
            modifier = Modifier
                .size(42.dp)
                .graphicsLayer {
                    scaleX = prevScale
                    scaleY = prevScale
                }
                .clip(CircleShape)
                .background(if (prevPressed) sideFillPressed else sideFill)
                .border(0.6.dp, sideBorder, CircleShape)
                .clickable(
                    interactionSource = prevSource,
                    indication = null,
                    enabled = canSkipPrev,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPrevious()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            VectorPrevOutlineIcon(
                color = if (canSkipPrev) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.30f),
                size = 18.dp,
            )
        }

        // Middle: Concentric Progress Ring (64dp) + Pure Circle Play/Pause Button (48dp)
        Box(
            modifier = Modifier
                .size(64.dp)
                .graphicsLayer {
                    scaleX = midScale
                    scaleY = midScale
                }
                .clickable(
                    interactionSource = midSource,
                    indication = null,
                    enabled = centerEnabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // 仅此叶节点订阅 positionMs，切帧零开销
            ConcentricProgressRing(
                isLoading = isLoading,
                durationMs = durationMs,
                ringColor = scheme.primary,
                trackColor = Color.White.copy(alpha = 0.16f),
            )

            // 严格 48.dp 正圆实心按钮，与 64.dp 外圈保持 8dp 优雅同心间距，永不变形！
            val btnFill = when {
                !centerEnabled -> scheme.surfaceContainerHigh
                midPressed -> scheme.primaryDim
                else -> scheme.primary
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(btnFill),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.4.dp,
                    )
                } else {
                    MorphingPlayPauseIcon(
                        morph = iconMorph,
                        color = if (centerEnabled) scheme.onPrimary else scheme.onSurfaceVariant,
                        size = 21.dp,
                    )
                }
            }
        }

        // Right: Next
        Box(
            modifier = Modifier
                .size(42.dp)
                .graphicsLayer {
                    scaleX = nextScale
                    scaleY = nextScale
                }
                .clip(CircleShape)
                .background(if (nextPressed) sideFillPressed else sideFill)
                .border(0.6.dp, sideBorder, CircleShape)
                .clickable(
                    interactionSource = nextSource,
                    indication = null,
                    enabled = canSkipNext,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNext()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            VectorNextOutlineIcon(
                color = if (canSkipNext) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.30f),
                size = 18.dp,
            )
        }
    }
}

@Composable
private fun ConcentricProgressRing(
    isLoading: Boolean,
    durationMs: Long,
    ringColor: Color,
    trackColor: Color,
) {
    val posMs by PlaybackManager.positionMs.collectAsState()
    val rawProgress = if (durationMs > 0L) (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val smoothProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 220, easing = LinearEasing),
        label = "ring_prog",
    )

    val spinAngle = if (isLoading) {
        val spinTransition = rememberInfiniteTransition(label = "ring_spin")
        val deg by spinTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart),
            label = "ring_spin_deg",
        )
        deg
    } else {
        0f
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val strokePx = 2.6.dp.toPx()
        val inset = 2.dp.toPx()
        val dia = size.minDimension - inset * 2f
        val tl = Offset((size.width - dia) / 2f, (size.height - dia) / 2f)
        val arcSize = Size(dia, dia)

        drawArc(
            color = trackColor,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = tl,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
        if (isLoading) {
            drawArc(
                color = ringColor,
                startAngle = spinAngle - 90f,
                sweepAngle = 88f,
                useCenter = false,
                topLeft = tl,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        } else if (smoothProgress > 0.002f) {
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = (smoothProgress * 360f).coerceIn(2f, 360f),
                useCenter = false,
                topLeft = tl,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
fun WatchSwipeDismissContainer(
    edgeOnly: Boolean,
    allowPullDown: Boolean = false,
    topPullDownZoneDp: Dp = 0.dp,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val edgeWidthPx = with(density) { 28.dp.toPx() }
    val topZonePx = with(density) { topPullDownZoneDp.toPx() }
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        dismissed = false
        offsetX.snapTo(0f)
        offsetY.snapTo(0f)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val heightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        val isDragging = offsetX.value > 0.5f || offsetY.value > 0.5f
        val dragProgress = if (isDragging) {
            max((offsetX.value / widthPx).coerceIn(0f, 1f), (offsetY.value / heightPx).coerceIn(0f, 1f))
        } else {
            0f
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isDragging) {
                        Modifier.background(Color.Black.copy(alpha = (1f - dragProgress * 0.85f).coerceIn(0f, 1f)))
                    } else {
                        Modifier
                    }
                )
                .pointerInput(edgeOnly, allowPullDown, topZonePx, widthPx, heightPx) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (dismissed) return@awaitEachGesture
                        val startX = down.position.x
                        val startY = down.position.y
                        val fromLeftEdge = startX <= edgeWidthPx
                        val canHorizontal = !edgeOnly || fromLeftEdge
                        val canVertical = allowPullDown || (topZonePx > 0f && startY <= topZonePx)
                        if (!canHorizontal && !canVertical) return@awaitEachGesture

                        val pass = if (edgeOnly && fromLeftEdge) PointerEventPass.Initial else PointerEventPass.Main
                        var lockMode = 0

                        while (true) {
                            val event = awaitPointerEvent(pass = pass)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (lockMode == 1) {
                                    if (offsetX.value > widthPx * 0.25f) {
                                        dismissed = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch {
                                            offsetX.animateTo(widthPx, tween(150))
                                            onDismiss()
                                        }
                                    } else {
                                        scope.launch {
                                            offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                    }
                                } else if (lockMode == 2) {
                                    if (offsetY.value > heightPx * 0.24f) {
                                        dismissed = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch {
                                            offsetY.animateTo(heightPx, tween(150))
                                            onDismiss()
                                        }
                                    } else {
                                        scope.launch {
                                            offsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                    }
                                }
                                break
                            }

                            val dx = change.position.x - startX
                            val dy = change.position.y - startY
                            if (lockMode == 0) {
                                if (canHorizontal && dx > touchSlop && dx > abs(dy) * 1.25f) {
                                    lockMode = 1
                                } else if (canVertical && dy > touchSlop * 1.35f && dy > abs(dx) * 1.35f) {
                                    lockMode = 2
                                } else if (abs(dx) > touchSlop * 1.8f || abs(dy) > touchSlop * 1.8f) {
                                    break
                                }
                            }
                            if (lockMode == 1) {
                                change.consume()
                                scope.launch { offsetX.snapTo(dx.coerceAtLeast(0f)) }
                            } else if (lockMode == 2) {
                                change.consume()
                                scope.launch { offsetY.snapTo(dy.coerceAtLeast(0f)) }
                            }
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isDragging) {
                            Modifier.graphicsLayer {
                                val s = 1f - dragProgress * 0.12f
                                translationX = offsetX.value
                                translationY = offsetY.value
                                scaleX = s
                                scaleY = s
                                alpha = 1f - dragProgress * 0.30f
                            }
                        } else {
                            Modifier
                        }
                    ),
                content = content,
            )
        }
    }
}

@Composable
fun TactileGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    pressedColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    borderColor: Color = Color.Transparent,
    pressedScale: Float = 0.90f,
    enableHaptic: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 720f),
        label = "tactile_solid_scale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (isPressed) pressedColor else containerColor)
            .then(if (borderColor != Color.Transparent) Modifier.border(0.6.dp, borderColor, shape) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (enableHaptic) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun MorphingPlayPauseIcon(
    morph: Float,
    color: Color,
    size: Dp = 22.dp,
) {
    val t = morph.coerceIn(0f, 1f)
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        if (t <= 0.03f) {
            val path = Path().apply {
                moveTo(w * 0.30f, h * 0.17f)
                quadraticTo(w * 0.30f, h * 0.11f, w * 0.36f, h * 0.15f)
                lineTo(w * 0.82f, h * 0.46f)
                quadraticTo(w * 0.88f, h * 0.50f, w * 0.82f, h * 0.54f)
                lineTo(w * 0.36f, h * 0.85f)
                quadraticTo(w * 0.30f, h * 0.89f, w * 0.30f, h * 0.83f)
                close()
            }
            drawPath(path = path, color = color)
        } else if (t >= 0.97f) {
            val barW = w * 0.22f
            val barH = h * 0.64f
            val top = h * 0.18f
            val r = CornerRadius(barW * 0.46f, barW * 0.46f)
            drawRoundRect(color = color, topLeft = Offset(w * 0.22f, top), size = Size(barW, barH), cornerRadius = r)
            drawRoundRect(color = color, topLeft = Offset(w * 0.56f, top), size = Size(barW, barH), cornerRadius = r)
        } else {
            val overlap = 0.015f * (1f - t)
            val leftPath = Path().apply {
                moveTo(w * lerp(0.30f, 0.22f, t), h * lerp(0.16f, 0.18f, t))
                lineTo(w * (lerp(0.56f, 0.44f, t) + overlap), h * lerp(0.32f, 0.18f, t))
                lineTo(w * (lerp(0.56f, 0.44f, t) + overlap), h * lerp(0.68f, 0.82f, t))
                lineTo(w * lerp(0.30f, 0.22f, t), h * lerp(0.84f, 0.82f, t))
                close()
            }
            val rightPath = Path().apply {
                moveTo(w * (lerp(0.56f, 0.56f, t) - overlap), h * lerp(0.32f, 0.18f, t))
                lineTo(w * lerp(0.84f, 0.78f, t), h * lerp(0.50f, 0.18f, t))
                lineTo(w * lerp(0.84f, 0.78f, t), h * lerp(0.50f, 0.82f, t))
                lineTo(w * (lerp(0.56f, 0.56f, t) - overlap), h * lerp(0.68f, 0.82f, t))
                close()
            }
            drawPath(path = leftPath, color = color)
            drawPath(path = rightPath, color = color)
        }
    }
}
