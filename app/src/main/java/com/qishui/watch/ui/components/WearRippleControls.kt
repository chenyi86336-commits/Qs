package com.qishui.watch.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * 数学参数化 12 瓣 Wear OS MD3 Expressive 波浪形（Scallop / Cookie）：
 * - morph = 0f（暂停态）：标准正圆（amplitude = 0）
 * - morph = 1f（播放态）：12 瓣柔和有机圆润花瓣形（与参考图 1:1 一致）
 * - 外圈进度轨道与内按钮共用完全相同的波浪相位与波幅，数学保证四周恒定均匀留白，绝不顶边变形！
 */
private fun buildScallopPath(
    center: Offset,
    baseRadius: Float,
    amplitude: Float,
    petals: Int = 12,
    startFraction: Float = 0f,
    endFraction: Float = 1f,
    closePath: Boolean = false,
): Path {
    val path = Path()
    val totalSteps = 144
    val sFrac = startFraction.coerceIn(0f, 1f)
    val eFrac = endFraction.coerceIn(sFrac, 1f)
    val startStep = (sFrac * totalSteps).toInt()
    val endStep = (eFrac * totalSteps).toInt().coerceAtLeast(startStep + 1)

    for (step in startStep..endStep) {
        val t = (step.toFloat() / totalSteps.toFloat()).coerceIn(sFrac, eFrac)
        val theta = (-PI / 2.0) + t * 2.0 * PI
        // 在 12 点钟位置（t = 0）对齐波峰，与参考图顶部进度起始点精准呼应
        val waveAngle = t * 2.0 * PI * petals
        val r = baseRadius + amplitude * cos(waveAngle).toFloat()
        val x = center.x + r * cos(theta).toFloat()
        val y = center.y + r * sin(theta).toFloat()
        if (step == startStep) {
            path.moveTo(x, y)
        } else {
            path.lineTo(x, y)
        }
    }
    if (closePath) path.close()
    return path
}

/**
 * 1:1 复刻参考图 Wear OS MD3 Expressive 播控三键组（自适应圆屏直径，不裁剪、零描边、绝不变形）：
 * - 左右切歌：饱满宽横向胶囊按钮（实心暗石板灰 + 柔和细线图标，按下微弹缩放）
 * - 居中主控：暂停态正圆 + 圆形细轨道，播放态平滑形变为 12 瓣波浪曲奇 + 同款 12 瓣波浪进度轨道！
 * - 仅中心波浪进度环局部订阅 PlaybackManager.positionMs，零整屏重组！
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
        targetValue = if (prevPressed) 0.90f else 1.0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 680f),
        label = "prev_scale",
    )
    val midScale by animateFloatAsState(
        targetValue = if (midPressed) 0.92f else 1.0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 640f),
        label = "mid_scale",
    )
    val nextScale by animateFloatAsState(
        targetValue = if (nextPressed) 0.90f else 1.0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 680f),
        label = "next_scale",
    )

    val morph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 360f),
        label = "scallop_morph",
    )

    val pillFill = scheme.surfaceContainerHigh.copy(alpha = 0.82f)
    val pillFillPressed = scheme.surfaceContainerHigh
    val iconColor = scheme.primary

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        // 严格按圆屏实际宽度自适应（192dp~235dp 全尺寸手表饱满不贴边）
        val compact = maxWidth < 205.dp
        val sideW = if (compact) 50.dp else 56.dp
        val sideH = if (compact) 42.dp else 46.dp
        val centerSize = if (compact) 70.dp else 76.dp
        val gap = if (compact) 5.dp else 6.dp

        Row(
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Wide Pill Previous Button (No border, pure MD3 tonal fill)
            Box(
                modifier = Modifier
                    .size(width = sideW, height = sideH)
                    .graphicsLayer {
                        scaleX = prevScale
                        scaleY = prevScale
                    }
                    .clip(RoundedCornerShape(50))
                    .background(if (prevPressed) pillFillPressed else pillFill)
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
                    color = if (canSkipPrev) iconColor else iconColor.copy(alpha = 0.30f),
                    size = 18.dp,
                )
            }

            // Middle: 12-Petal Expressive Scallop Play/Pause + Matching Concentric Scallop Progress Ring
            Box(
                modifier = Modifier
                    .size(centerSize)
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
                val fill = when {
                    !centerEnabled -> scheme.surfaceContainerHigh
                    midPressed -> scheme.primaryDim
                    else -> scheme.primary
                }

                // 仅此叶节点订阅 positionMs，保持 60fps 零卡顿
                ExpressiveScallopCanvas(
                    morph = morph,
                    isLoading = isLoading,
                    durationMs = durationMs,
                    buttonFill = fill,
                    ringColor = scheme.primary,
                    trackColor = scheme.surfaceContainerHigh.copy(alpha = 0.88f),
                )

                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(21.dp),
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    MorphingPlayPauseIcon(
                        morph = morph,
                        color = if (centerEnabled) scheme.onPrimary else scheme.onSurfaceVariant,
                        size = 22.dp,
                    )
                }
            }

            // Right: Wide Pill Next Button
            Box(
                modifier = Modifier
                    .size(width = sideW, height = sideH)
                    .graphicsLayer {
                        scaleX = nextScale
                        scaleY = nextScale
                    }
                    .clip(RoundedCornerShape(50))
                    .background(if (nextPressed) pillFillPressed else pillFill)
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
                    color = if (canSkipNext) iconColor else iconColor.copy(alpha = 0.30f),
                    size = 18.dp,
                )
            }
        }
    }
}

@Composable
private fun ExpressiveScallopCanvas(
    morph: Float,
    isLoading: Boolean,
    durationMs: Long,
    buttonFill: Color,
    ringColor: Color,
    trackColor: Color,
) {
    val posMs by PlaybackManager.positionMs.collectAsState()
    val rawProgress = if (durationMs > 0L) (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val smoothProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 220, easing = LinearEasing),
        label = "scallop_prog",
    )

    val spinFrac = if (isLoading) {
        val spinTransition = rememberInfiniteTransition(label = "scallop_spin")
        val f by spinTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart),
            label = "scallop_spin_f",
        )
        f
    } else {
        0f
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val minSide = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)
        val strokePx = 3.0.dp.toPx()

        // 外环基圆半径 0.445 * minSide，内按钮基圆半径 0.352 * minSide
        // 同心波幅均等：0.024 * minSide * morph，保证每一瓣峰谷之间恒定留白 ~5.2dp，永不顶破外环！
        val outerBaseR = minSide * 0.445f
        val innerBaseR = minSide * 0.352f
        val amp = minSide * 0.024f * morph.coerceIn(0f, 1f)

        // 1. 外圈 12 瓣（或正圆）底轨
        val trackPath = buildScallopPath(
            center = center,
            baseRadius = outerBaseR,
            amplitude = amp,
            petals = 12,
            startFraction = 0f,
            endFraction = 1f,
            closePath = true,
        )
        drawPath(
            path = trackPath,
            color = trackColor,
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // 2. 外圈进度高亮弧（参考图效果：起播时 12 点钟有柔和起始圆点，随播放沿波浪轨迹顺时针生长）
        if (isLoading) {
            val segEnd = spinFrac + 0.24f
            if (segEnd <= 1f) {
                val loadPath = buildScallopPath(center, outerBaseR, amp, 12, spinFrac, segEnd, false)
                drawPath(loadPath, color = ringColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                val p1 = buildScallopPath(center, outerBaseR, amp, 12, spinFrac, 1f, false)
                val p2 = buildScallopPath(center, outerBaseR, amp, 12, 0f, segEnd - 1f, false)
                drawPath(p1, color = ringColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(p2, color = ringColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        } else if (smoothProgress > 0.004f) {
            val progPath = buildScallopPath(
                center = center,
                baseRadius = outerBaseR,
                amplitude = amp,
                petals = 12,
                startFraction = 0f,
                endFraction = smoothProgress.coerceAtLeast(0.015f),
                closePath = false,
            )
            drawPath(
                path = progPath,
                color = ringColor,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        } else {
            // 参考图 12 点钟精致起点高光点
            drawCircle(
                color = ringColor.copy(alpha = 0.90f),
                radius = strokePx * 0.56f,
                center = Offset(center.x, center.y - (outerBaseR + amp)),
            )
        }

        // 3. 内部实心 12 瓣（或正圆）主控键
        val innerPath = buildScallopPath(
            center = center,
            baseRadius = innerBaseR,
            amplitude = amp,
            petals = 12,
            startFraction = 0f,
            endFraction = 1f,
            closePath = true,
        )
        drawPath(
            path = innerPath,
            color = buttonFill,
            style = Fill,
        )
    }
}

/**
 * 1:1 复刻 Spotify / Ripple 圆屏表冠旋转左侧贴边音量指示弧（旋转表冠时自动浮现，1.4s 无操作淡出）
 */
@Composable
fun WatchCurvedVolumeHud(
    visible: Boolean,
    volumeRatio: Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val animatedVol by animateFloatAsState(
        targetValue = volumeRatio.coerceIn(0f, 1f),
        animationSpec = tween(120),
        label = "hud_vol_arc",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(260)),
        modifier = modifier.fillMaxSize(),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 4.5.dp.toPx()
            val inset = 6.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            // 左缘弧线：从左下 (144°) 顺时针向上扫过 9 点钟 (180°) 至左上 (216°)
            drawArc(
                color = Color(0xFF2B303A),
                startAngle = 144f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            val sweep = 72f * animatedVol
            if (sweep > 0.5f) {
                drawArc(
                    color = scheme.primary,
                    startAngle = 144f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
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
                moveTo(w * 0.30f, h * 0.16f)
                quadraticTo(w * 0.30f, h * 0.10f, w * 0.36f, h * 0.14f)
                lineTo(w * 0.84f, h * 0.46f)
                quadraticTo(w * 0.90f, h * 0.50f, w * 0.84f, h * 0.54f)
                lineTo(w * 0.36f, h * 0.86f)
                quadraticTo(w * 0.30f, h * 0.90f, w * 0.30f, h * 0.84f)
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
