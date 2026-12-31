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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.launch

/**
 * 1:1 复刻 lx-music-compose / Horologist `AnimatedMediaControlButtons`（196×70dp 横向弹性挤压三键组）
 */
@Composable
fun LxExpressiveMediaControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    progress: Float,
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

    val prevWeight by animateFloatAsState(
        targetValue = when {
            prevPressed -> 1.24f
            midPressed -> 0.88f
            else -> 1.0f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 560f),
        label = "lx_prev_w",
    )
    val midWeight by animateFloatAsState(
        targetValue = when {
            midPressed -> 1.38f
            prevPressed || nextPressed -> 1.12f
            else -> 1.24f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 560f),
        label = "lx_mid_w",
    )
    val nextWeight by animateFloatAsState(
        targetValue = when {
            nextPressed -> 1.24f
            midPressed -> 0.88f
            else -> 1.0f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 560f),
        label = "lx_next_w",
    )

    val morph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
        label = "lx_play_morph",
    )
    val smoothProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 180, easing = LinearEasing),
        label = "lx_play_progress",
    )
    val spinTransition = rememberInfiniteTransition(label = "lx_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart),
        label = "lx_spin_deg",
    )

    Row(
        modifier = modifier.size(width = 196.dp, height = 70.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(prevWeight)
                .fillMaxHeight()
                .padding(vertical = 8.dp)
                .clip(RoundedCornerShape(50))
                .background(if (prevPressed) scheme.surfaceContainerHigh else scheme.surfaceContainer.copy(alpha = 0.85f))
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
                color = if (canSkipPrev) scheme.onSurface else scheme.onSurface.copy(alpha = 0.35f),
                size = 20.dp,
            )
        }

        Box(
            modifier = Modifier
                .weight(midWeight)
                .fillMaxHeight()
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
            Canvas(modifier = Modifier.fillMaxSize()) {
                val minSide = size.minDimension
                val center = Offset(size.width / 2f, size.height / 2f)
                val ringStroke = 3.dp.toPx()
                val ringInset = 2.dp.toPx()
                val ringDia = minSide - ringInset * 2f
                val ringTopLeft = Offset(center.x - ringDia / 2f, center.y - ringDia / 2f)
                val ringSize = Size(ringDia, ringDia)

                drawArc(
                    color = scheme.onSurface.copy(alpha = 0.16f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = ringTopLeft,
                    size = ringSize,
                    style = Stroke(width = ringStroke, cap = StrokeCap.Round),
                )
                if (isLoading) {
                    drawArc(
                        color = scheme.primary,
                        startAngle = spinAngle - 90f,
                        sweepAngle = 95f,
                        useCenter = false,
                        topLeft = ringTopLeft,
                        size = ringSize,
                        style = Stroke(width = ringStroke, cap = StrokeCap.Round),
                    )
                } else if (smoothProgress > 0.002f) {
                    drawArc(
                        color = scheme.primary,
                        startAngle = -90f,
                        sweepAngle = (smoothProgress * 360f).coerceIn(2f, 360f),
                        useCenter = false,
                        topLeft = ringTopLeft,
                        size = ringSize,
                        style = Stroke(width = ringStroke, cap = StrokeCap.Round),
                    )
                }

                val pad = 6.dp.toPx()
                val btnW = (size.width - pad * 2f).coerceAtLeast(minSide * 0.70f)
                val btnH = (minSide - pad * 2f).coerceAtLeast(minSide * 0.70f)
                val btnTopLeft = Offset(center.x - btnW / 2f, center.y - btnH / 2f)
                val cornerRatio = lerp(0.50f, 0.30f, morph)
                val cr = minOf(btnW, btnH) * cornerRatio
                val fill = if (centerEnabled) {
                    if (midPressed) scheme.primaryDim else scheme.primary
                } else {
                    scheme.surfaceContainerHigh
                }
                drawRoundRect(
                    color = fill,
                    topLeft = btnTopLeft,
                    size = Size(btnW, btnH),
                    cornerRadius = CornerRadius(cr, cr),
                )
            }

            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.6.dp,
                )
            } else {
                MorphingPlayPauseIcon(
                    morph = morph,
                    color = if (centerEnabled) scheme.onPrimary else scheme.onSurfaceVariant,
                    size = 24.dp,
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(nextWeight)
                .fillMaxHeight()
                .padding(vertical = 8.dp)
                .clip(RoundedCornerShape(50))
                .background(if (nextPressed) scheme.surfaceContainerHigh else scheme.surfaceContainer.copy(alpha = 0.85f))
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
                color = if (canSkipNext) scheme.onSurface else scheme.onSurface.copy(alpha = 0.35f),
                size = 20.dp,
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
        val progressX = (offsetX.value / widthPx).coerceIn(0f, 1f)
        val progressY = (offsetY.value / heightPx).coerceIn(0f, 1f)
        val dragProgress = max(progressX, progressY)
        val scale = 1f - dragProgress * 0.14f
        val contentAlpha = 1f - dragProgress * 0.32f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = (1f - dragProgress * 0.85f).coerceIn(0f, 1f)))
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
                                            offsetX.animateTo(widthPx, tween(160))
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
                                            offsetY.animateTo(heightPx, tween(160))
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
                                if (canHorizontal && dx > touchSlop && dx > abs(dy) * 1.15f) {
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
                    .graphicsLayer {
                        translationX = offsetX.value
                        translationY = offsetY.value
                        scaleX = scale
                        scaleY = scale
                        alpha = contentAlpha
                    },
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
    size: Dp = 24.dp,
) {
    val t = morph.coerceIn(0f, 1f)
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        if (t <= 0.03f) {
            val path = Path().apply {
                moveTo(w * 0.28f, h * 0.17f)
                quadraticTo(w * 0.28f, h * 0.11f, w * 0.34f, h * 0.15f)
                lineTo(w * 0.82f, h * 0.46f)
                quadraticTo(w * 0.88f, h * 0.50f, w * 0.82f, h * 0.54f)
                lineTo(w * 0.34f, h * 0.85f)
                quadraticTo(w * 0.28f, h * 0.89f, w * 0.28f, h * 0.83f)
                close()
            }
            drawPath(path = path, color = color)
        } else if (t >= 0.97f) {
            val barW = w * 0.23f
            val barH = h * 0.66f
            val top = h * 0.17f
            val r = CornerRadius(barW * 0.46f, barW * 0.46f)
            drawRoundRect(color = color, topLeft = Offset(w * 0.20f, top), size = Size(barW, barH), cornerRadius = r)
            drawRoundRect(color = color, topLeft = Offset(w * 0.57f, top), size = Size(barW, barH), cornerRadius = r)
        } else {
            val overlap = 0.015f * (1f - t)
            val leftPath = Path().apply {
                moveTo(w * lerp(0.28f, 0.20f, t), h * lerp(0.16f, 0.17f, t))
                lineTo(w * (lerp(0.55f, 0.43f, t) + overlap), h * lerp(0.32f, 0.17f, t))
                lineTo(w * (lerp(0.55f, 0.43f, t) + overlap), h * lerp(0.68f, 0.83f, t))
                lineTo(w * lerp(0.28f, 0.20f, t), h * lerp(0.84f, 0.83f, t))
                close()
            }
            val rightPath = Path().apply {
                moveTo(w * (lerp(0.55f, 0.57f, t) - overlap), h * lerp(0.32f, 0.17f, t))
                lineTo(w * lerp(0.84f, 0.80f, t), h * lerp(0.50f, 0.17f, t))
                lineTo(w * lerp(0.84f, 0.80f, t), h * lerp(0.50f, 0.83f, t))
                lineTo(w * (lerp(0.55f, 0.57f, t) - overlap), h * lerp(0.68f, 0.83f, t))
                close()
            }
            drawPath(path = leftPath, color = color)
            drawPath(path = rightPath, color = color)
        }
    }
}
