package com.qishui.watch.ui.components

import android.graphics.Bitmap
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import com.qishui.watch.player.AudioVisualizerBus
import com.qishui.watch.player.PlaybackManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private fun buildScallopPath(
    center: Offset,
    baseRadius: Float,
    amplitude: Float,
    rotationRad: Float = 0f,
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
        val waveAngle = (theta - (-PI / 2.0) - rotationRad.toDouble()) * petals
        val r = baseRadius + amplitude * cos(waveAngle).toFloat()
        val x = center.x + r * cos(theta).toFloat()
        val y = center.y + r * sin(theta).toFloat()
        if (step == startStep) path.moveTo(x, y) else path.lineTo(x, y)
    }
    if (closePath) path.close()
    return path
}

/**
 * 方案 1A（已拍板）：封面融入 12 瓣花瓣主控键
 * - 封面本身保持正向不旋转；旋转的仅是花瓣轮廓与外圈同心波浪进度环。
 * - 暂停时花瓣平滑收回正圆，封面保持正向稳定。
 * - 有封面时叠加柔和径向暗角底衬，确保亮色/花哨封面上播放/暂停图标依然清晰醒目。
 * - 无封面时呈现主题色微光实心兜底造型，绝不留空洞。
 * - 全量接入 MotionTokens 与 WearHaptics 语义震动。
 */
@Composable
fun LxExpressiveMediaControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    durationMs: Long,
    canSkipPrev: Boolean,
    canSkipNext: Boolean,
    centerEnabled: Boolean,
    coverBitmap: Bitmap? = null,
    petalRotateEnabled: Boolean = true,
    powerSaverEnabled: Boolean = false,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current

    val prevSource = remember { MutableInteractionSource() }
    val midSource = remember { MutableInteractionSource() }
    val nextSource = remember { MutableInteractionSource() }

    val prevPressed by prevSource.collectIsPressedAsState()
    val midPressed by midSource.collectIsPressedAsState()
    val nextPressed by nextSource.collectIsPressedAsState()

    val prevScale by animateFloatAsState(if (prevPressed) 0.90f else 1.0f, MotionTokens.pressSpring(), label = "prev_scale")
    val midScale by animateFloatAsState(if (midPressed) 0.93f else 1.0f, MotionTokens.pressSpring(), label = "mid_scale")
    val nextScale by animateFloatAsState(if (nextPressed) 0.90f else 1.0f, MotionTokens.pressSpring(), label = "next_scale")
    val morph by animateFloatAsState(if (isPlaying) 1f else 0f, MotionTokens.petalSpring(), label = "scallop_morph")
    val iconMorph by animateFloatAsState(if (isPlaying) 1f else 0f, tween(MotionTokens.ICON_MORPH_MS, easing = MotionTokens.StandardDecel), label = "icon_morph")

    val coverImageBitmap: ImageBitmap? = remember(coverBitmap) {
        coverBitmap?.asImageBitmap()
    }
    val hasCover = coverImageBitmap != null

    val pillFill = scheme.surfaceContainerHigh.copy(alpha = 0.84f)
    val pillFillPressed = scheme.surfaceContainerHigh
    val iconColor = scheme.primary

    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val compact = maxWidth < 205.dp
        val sideW = if (compact) 48.dp else 54.dp
        val sideH = if (compact) 44.dp else 46.dp
        val centerSize = if (compact) 74.dp else 82.dp
        val gap = if (compact) 5.dp else 6.dp

        Row(
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = sideW, height = sideH)
                    .graphicsLayer { scaleX = prevScale; scaleY = prevScale }
                    .clip(RoundedCornerShape(50))
                    .background(if (prevPressed) pillFillPressed else pillFill)
                    .semantics { contentDescription = "上一首"; role = Role.Button }
                    .clickable(interactionSource = prevSource, indication = null, enabled = canSkipPrev) {
                        WearHaptics.click(view)
                        onPrevious()
                    },
                contentAlignment = Alignment.Center,
            ) {
                VectorPrevOutlineIcon(color = if (canSkipPrev) iconColor else iconColor.copy(alpha = 0.30f), size = 21.dp)
            }

            Box(
                modifier = Modifier
                    .size(centerSize)
                    .graphicsLayer { scaleX = midScale; scaleY = midScale }
                    .semantics { contentDescription = if (isPlaying) "暂停" else "播放"; role = Role.Button }
                    .clickable(interactionSource = midSource, indication = null, enabled = centerEnabled) {
                        if (isPlaying) WearHaptics.toggleOff(view) else WearHaptics.toggleOn(view)
                        onTogglePlayPause()
                    },
                contentAlignment = Alignment.Center,
            ) {
                val fill = when {
                    !centerEnabled -> scheme.surfaceContainerHigh
                    midPressed -> scheme.primaryDim
                    else -> scheme.primary
                }

                ExpressiveScallopCanvas(
                    morph = morph,
                    rotateActive = isPlaying && petalRotateEnabled && !powerSaverEnabled,
                    isLoading = isLoading,
                    durationMs = durationMs,
                    coverImage = coverImageBitmap,
                    buttonFill = fill,
                    ringColor = scheme.primary,
                    trackColor = scheme.surfaceContainerHigh.copy(alpha = 0.88f),
                )

                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                } else {
                    // 有封面时使用高对比亮白图标（配合内部径向暗角底衬），无封面时用 onPrimary 深墨图标
                    MorphingPlayPauseIcon(
                        morph = iconMorph,
                        color = when {
                            !centerEnabled -> scheme.onSurfaceVariant
                            hasCover -> Color.White
                            else -> scheme.onPrimary
                        },
                        size = 23.dp,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(width = sideW, height = sideH)
                    .graphicsLayer { scaleX = nextScale; scaleY = nextScale }
                    .clip(RoundedCornerShape(50))
                    .background(if (nextPressed) pillFillPressed else pillFill)
                    .semantics { contentDescription = "下一首"; role = Role.Button }
                    .clickable(interactionSource = nextSource, indication = null, enabled = canSkipNext) {
                        WearHaptics.click(view)
                        onNext()
                    },
                contentAlignment = Alignment.Center,
            ) {
                VectorNextOutlineIcon(color = if (canSkipNext) iconColor else iconColor.copy(alpha = 0.30f), size = 21.dp)
            }
        }
    }
}

@Composable
private fun ExpressiveScallopCanvas(
    morph: Float,
    rotateActive: Boolean,
    isLoading: Boolean,
    durationMs: Long,
    coverImage: ImageBitmap?,
    buttonFill: Color,
    ringColor: Color,
    trackColor: Color,
) {
    val posMs by PlaybackManager.positionMs.collectAsState()
    val rawProgress = if (durationMs > 0L) (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val smoothProgress by animateFloatAsState(rawProgress, tween(220, easing = LinearEasing), label = "scallop_prog")

    var rotationRad by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, rotateActive) {
        if (!rotateActive) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var prevNs = withFrameNanos { it }
            while (isActive) {
                delay(34L)
                withFrameNanos { now ->
                    val dtSec = ((now - prevNs).coerceIn(0L, 120_000_000L)) / 1_000_000_000f
                    rotationRad = (rotationRad + dtSec * (2f * PI.toFloat() / 22f)) % (2f * PI.toFloat())
                    prevNs = now
                }
            }
        }
    }

    val spinFrac = if (isLoading) {
        val spinTransition = rememberInfiniteTransition(label = "scallop_spin")
        val f by spinTransition.animateFloat(0f, 1f, infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Restart), label = "scallop_spin_f")
        f
    } else 0f

    Canvas(modifier = Modifier.fillMaxSize()) {
        val minSide = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)
        val strokePx = 3.0.dp.toPx()

        val outerBaseR = minSide * 0.450f
        val innerBaseR = minSide * 0.362f
        val amp = minSide * 0.024f * morph.coerceIn(0f, 1f)

        // 1. 外圈 12 瓣（或正圆）进度底轨
        val trackPath = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, 0f, 1f, true)
        drawPath(trackPath, color = trackColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // 2. 外圈进度高亮弧 + 12 点钟起点圆点
        if (isLoading) {
            val segEnd = spinFrac + 0.24f
            if (segEnd <= 1f) {
                val p = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, spinFrac, segEnd, false)
                drawPath(p, color = ringColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                val p1 = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, spinFrac, 1f, false)
                val p2 = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, 0f, segEnd - 1f, false)
                drawPath(p1, color = ringColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(p2, color = ringColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        } else if (smoothProgress > 0.004f) {
            val progPath = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, 0f, smoothProgress.coerceAtLeast(0.015f), false)
            drawPath(progPath, color = ringColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else {
            val topR = outerBaseR + amp * cos((-rotationRad * 12f).toDouble()).toFloat()
            drawCircle(color = ringColor.copy(alpha = 0.90f), radius = strokePx * 0.56f, center = Offset(center.x, center.y - topR))
        }

        // 3. 内部 12 瓣花瓣主体：有封面时裁切正向封面 + 中心对比暗角底衬；无封面时用实心主题色
        val innerPath = buildScallopPath(center, innerBaseR, amp, rotationRad, 12, 0f, 1f, true)
        if (coverImage != null) {
            clipPath(innerPath) {
                val maxR = (innerBaseR + amp).roundToInt()
                val dstSize = maxR * 2
                val dstLeft = (center.x - maxR).roundToInt()
                val dstTop = (center.y - maxR).roundToInt()
                val srcMin = min(coverImage.width, coverImage.height)
                val srcX = (coverImage.width - srcMin) / 2
                val srcY = (coverImage.height - srcMin) / 2
                drawImage(
                    image = coverImage,
                    srcOffset = IntOffset(srcX, srcY),
                    srcSize = IntSize(srcMin, srcMin),
                    dstOffset = IntOffset(dstLeft, dstTop),
                    dstSize = IntSize(dstSize, dstSize),
                )
                // 柔和径向对比底衬，确保亮色/花哨封面上居中播放/暂停图标清晰可读
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Black.copy(alpha = 0.52f),
                        0.55f to Color.Black.copy(alpha = 0.34f),
                        1.0f to Color.Black.copy(alpha = 0.22f),
                        center = center,
                        radius = innerBaseR + amp,
                    ),
                    radius = innerBaseR + amp,
                    center = center,
                )
            }
            // 极细微内缘提亮，让深色封面在黑底上也能一眼看出花瓣轮廓
            drawPath(innerPath, color = Color.White.copy(alpha = 0.14f), style = Stroke(width = 1.dp.toPx()))
        } else {
            drawPath(innerPath, color = buttonFill, style = Fill)
        }
    }
}

@Composable
fun WatchRhythmVisualizer(
    enabled: Boolean,
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(enabled, isPlaying) {
        AudioVisualizerBus.active = enabled && isPlaying
        onDispose { AudioVisualizerBus.active = false }
    }
    if (!enabled) return
    val bars by AudioVisualizerBus.bars.collectAsState()
    Canvas(modifier = modifier.size(width = 46.dp, height = 10.dp)) {
        val n = bars.size
        val gap = 3.dp.toPx()
        val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(2f)
        for (i in 0 until n) {
            val amp = if (isPlaying) bars[i].coerceIn(0.18f, 1f) else 0.18f
            val h = size.height * amp
            val x = i * (barW + gap)
            val y = (size.height - h) / 2f
            drawRoundRect(
                color = color.copy(alpha = if (isPlaying) 0.85f else 0.32f),
                topLeft = Offset(x, y),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

@Composable
fun WatchCurvedVolumeHud(
    visible: Boolean,
    volumeRatio: Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val animatedVol by animateFloatAsState(volumeRatio.coerceIn(0f, 1f), tween(120), label = "hud_vol_arc")
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(140)), exit = fadeOut(tween(260)), modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 4.5.dp.toPx()
            val inset = 6.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(Color(0xFF2B303A), 144f, 72f, false, Offset(inset, inset), arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
            val sweep = 72f * animatedVol
            if (sweep > 0.5f) drawArc(scheme.primary, 144f, sweep, false, Offset(inset, inset), arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
        }
    }
}

/**
 * 跟手弹性右滑返回容器（对标 SwipeDismissableNavHost 手感）：
 * - 跟随手指位移与缩放，松手按位移阈值决定完成返回或弹性回弹（可反悔）。
 * - 跨阈值时通过 WearHaptics.gestureThreshold 给一次轻柔确认震动。
 */
@Composable
fun WatchSwipeDismissContainer(
    edgeOnly: Boolean,
    enabled: Boolean = true,
    allowPullDown: Boolean = false,
    topPullDownZoneDp: Dp = 0.dp,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val edgeWidthPx = with(density) { 28.dp.toPx() }
    val systemBackStripPx = with(density) { 18.dp.toPx() }
    val topZonePx = with(density) { topPullDownZoneDp.toPx() }
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            dismissed = false
            offsetX.snapTo(0f)
            offsetY.snapTo(0f)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val heightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        val isDragging = offsetX.value > 0.5f || offsetY.value > 0.5f
        val dragProgress = if (isDragging) max((offsetX.value / widthPx).coerceIn(0f, 1f), (offsetY.value / heightPx).coerceIn(0f, 1f)) else 0f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (isDragging) Modifier.background(Color.Black.copy(alpha = (1f - dragProgress * 0.80f).coerceIn(0f, 1f))) else Modifier)
                .pointerInput(enabled, edgeOnly, allowPullDown, topZonePx, widthPx, heightPx) {
                    if (!enabled) return@pointerInput
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (dismissed) return@awaitEachGesture
                        val startX = down.position.x
                        val startY = down.position.y
                        val fromLeftEdge = startX <= edgeWidthPx
                        val canHorizontal = if (edgeOnly) fromLeftEdge else startX > systemBackStripPx
                        val canVertical = allowPullDown || (topZonePx > 0f && startY <= topZonePx)
                        if (!canHorizontal && !canVertical) return@awaitEachGesture

                        val pass = if (edgeOnly && fromLeftEdge) PointerEventPass.Initial else PointerEventPass.Main
                        var lockMode = 0
                        var thresholdHapticFired = false

                        while (true) {
                            val event = awaitPointerEvent(pass = pass)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (lockMode == 1) {
                                    if (offsetX.value > widthPx * 0.28f) {
                                        dismissed = true
                                        scope.launch {
                                            offsetX.animateTo(widthPx, tween(MotionTokens.NAV_SWIPE_SETTLE_MS, easing = MotionTokens.StandardDecel))
                                            latestOnDismiss()
                                        }
                                    } else {
                                        scope.launch { offsetX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) }
                                    }
                                } else if (lockMode == 2) {
                                    if (offsetY.value > heightPx * 0.26f) {
                                        dismissed = true
                                        scope.launch {
                                            offsetY.animateTo(heightPx, tween(MotionTokens.NAV_SWIPE_SETTLE_MS, easing = MotionTokens.StandardDecel))
                                            latestOnDismiss()
                                        }
                                    } else {
                                        scope.launch { offsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) }
                                    }
                                }
                                break
                            }
                            val dx = change.position.x - startX
                            val dy = change.position.y - startY
                            if (lockMode == 0) {
                                if (canHorizontal && dx > touchSlop && dx > abs(dy) * 1.30f) lockMode = 1
                                else if (canVertical && dy > touchSlop * 1.35f && dy > abs(dx) * 1.35f) lockMode = 2
                                else if (abs(dx) > touchSlop * 1.8f || abs(dy) > touchSlop * 1.8f) break
                            }
                            if (lockMode == 1) {
                                change.consume()
                                val clamped = dx.coerceAtLeast(0f)
                                if (!thresholdHapticFired && clamped > widthPx * 0.28f) {
                                    thresholdHapticFired = true
                                    WearHaptics.gestureThreshold(view)
                                } else if (thresholdHapticFired && clamped < widthPx * 0.22f) {
                                    thresholdHapticFired = false
                                }
                                scope.launch { offsetX.snapTo(clamped) }
                            } else if (lockMode == 2) {
                                change.consume()
                                scope.launch { offsetY.snapTo(dy.coerceAtLeast(0f)) }
                            }
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier.fillMaxSize().then(
                    if (isDragging) Modifier.graphicsLayer {
                        val s = 1f - dragProgress * 0.14f
                        translationX = offsetX.value; translationY = offsetY.value; scaleX = s; scaleY = s; alpha = 1f - dragProgress * 0.25f
                    } else Modifier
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
    contentDescriptionText: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val view = LocalView.current
    val scale by animateFloatAsState(if (isPressed) pressedScale else 1f, MotionTokens.pressSpring(), label = "tactile_solid_scale")
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (isPressed) pressedColor else containerColor)
            .then(
                if (!contentDescriptionText.isNullOrBlank()) {
                    Modifier.semantics { contentDescription = contentDescriptionText; role = Role.Button }
                } else Modifier
            )
            .clickable(interactionSource = interactionSource, indication = null) {
                if (enableHaptic) WearHaptics.click(view)
                onClick()
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
fun MorphingPlayPauseIcon(morph: Float, color: Color, size: Dp = 22.dp) {
    val t = morph.coerceIn(0f, 1f)
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        if (t <= 0.03f) {
            val path = Path().apply {
                moveTo(w * 0.30f, h * 0.16f); quadraticTo(w * 0.30f, h * 0.10f, w * 0.36f, h * 0.14f)
                lineTo(w * 0.84f, h * 0.46f); quadraticTo(w * 0.90f, h * 0.50f, w * 0.84f, h * 0.54f)
                lineTo(w * 0.36f, h * 0.86f); quadraticTo(w * 0.30f, h * 0.90f, w * 0.30f, h * 0.84f); close()
            }
            drawPath(path = path, color = color)
        } else if (t >= 0.97f) {
            val barW = w * 0.22f; val barH = h * 0.64f; val top = h * 0.18f
            val r = CornerRadius(barW * 0.46f, barW * 0.46f)
            drawRoundRect(color = color, topLeft = Offset(w * 0.22f, top), size = Size(barW, barH), cornerRadius = r)
            drawRoundRect(color = color, topLeft = Offset(w * 0.56f, top), size = Size(barW, barH), cornerRadius = r)
        } else {
            val overlap = 0.015f * (1f - t)
            val leftPath = Path().apply {
                moveTo(w * lerp(0.30f, 0.22f, t), h * lerp(0.16f, 0.18f, t))
                lineTo(w * (lerp(0.56f, 0.44f, t) + overlap), h * lerp(0.32f, 0.18f, t))
                lineTo(w * (lerp(0.56f, 0.44f, t) + overlap), h * lerp(0.68f, 0.82f, t))
                lineTo(w * lerp(0.30f, 0.22f, t), h * lerp(0.84f, 0.82f, t)); close()
            }
            val rightPath = Path().apply {
                moveTo(w * (lerp(0.56f, 0.56f, t) - overlap), h * lerp(0.32f, 0.18f, t))
                lineTo(w * lerp(0.84f, 0.78f, t), h * lerp(0.50f, 0.18f, t))
                lineTo(w * lerp(0.84f, 0.78f, t), h * lerp(0.50f, 0.82f, t))
                lineTo(w * (lerp(0.56f, 0.56f, t) - overlap), h * lerp(0.68f, 0.82f, t)); close()
            }
            drawPath(path = leftPath, color = color); drawPath(path = rightPath, color = color)
        }
    }
}
