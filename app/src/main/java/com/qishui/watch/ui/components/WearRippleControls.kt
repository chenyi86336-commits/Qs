package com.qishui.watch.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
 * 方案 1A 升级版：三通道同步形变花瓣主控 + 480ms 切歌箭头动态
 * - 播放态：12 瓣波浪花瓣 + 封面融入（带对比暗角）/主题色 + 亮白暂停双杠 + 旋转外圈进度环。
 * - 暂停态：平滑收成正圆 + 填充色过渡到明显提亮/白色 + 深墨播放三角 + 外环柔和转白并立刻静止。
 * - 切歌按钮：点击触发约 480ms 方向性箭头滑出再滑入动效。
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
    val scope = rememberCoroutineScope()

    val prevSource = remember { MutableInteractionSource() }
    val midSource = remember { MutableInteractionSource() }
    val nextSource = remember { MutableInteractionSource() }

    val prevPressed by prevSource.collectIsPressedAsState()
    val midPressed by midSource.collectIsPressedAsState()
    val nextPressed by nextSource.collectIsPressedAsState()

    val prevScale by animateFloatAsState(if (prevPressed) 0.90f else 1.0f, MotionTokens.pressSpring(), label = "prev_scale")
    val midScale by animateFloatAsState(if (midPressed) 0.93f else 1.0f, MotionTokens.pressSpring(), label = "mid_scale")
    val nextScale by animateFloatAsState(if (nextPressed) 0.90f else 1.0f, MotionTokens.pressSpring(), label = "next_scale")

    // 三通道主形变量（形状 + 填充亮白度 + 图标色同步弹簧过渡）
    val morph by animateFloatAsState(if (isPlaying) 1f else 0f, MotionTokens.petalSpring(), label = "scallop_morph")
    val iconMorph by animateFloatAsState(if (isPlaying) 1f else 0f, MotionTokens.decelTween(MotionTokens.ICON_MORPH_MS), label = "icon_morph")

    // 切歌箭头 480ms 方向性滑动动态（-1..1）
    val prevIconShift = remember { Animatable(0f) }
    val nextIconShift = remember { Animatable(0f) }

    fun triggerSkipAnim(anim: Animatable<Float, *>, direction: Float) {
        if (powerSaverEnabled) return
        scope.launch {
            anim.snapTo(0f)
            anim.animateTo(direction, MotionTokens.decelTween(MotionTokens.SKIP_ICON_OUT_MS))
            anim.snapTo(-direction)
            anim.animateTo(0f, MotionTokens.decelTween(MotionTokens.SKIP_ICON_IN_MS))
        }
    }

    val coverImageBitmap: ImageBitmap? = remember(coverBitmap) { coverBitmap?.asImageBitmap() }
    val hasCover = coverImageBitmap != null

    val pillFill = scheme.surfaceContainerHigh.copy(alpha = 0.84f)
    val pillFillPressed = scheme.surfaceContainerHigh
    val iconColor = scheme.primary
    val clampedMorph = morph.coerceIn(0f, 1f)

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
            // 上一首胶囊键（带向左滑出->右侧滑入 480ms 动态）
            Box(
                modifier = Modifier
                    .size(width = sideW, height = sideH)
                    .graphicsLayer { scaleX = prevScale; scaleY = prevScale }
                    .clip(RoundedCornerShape(50))
                    .background(if (prevPressed) pillFillPressed else pillFill)
                    .semantics { contentDescription = "上一首"; role = Role.Button }
                    .clickable(interactionSource = prevSource, indication = null, enabled = canSkipPrev) {
                        WearHaptics.click(view)
                        triggerSkipAnim(prevIconShift, -1f)
                        onPrevious()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        val s = prevIconShift.value
                        translationX = s * 14.dp.toPx()
                        alpha = (1f - abs(s) * 0.85f).coerceIn(0.15f, 1f)
                    },
                ) {
                    VectorPrevOutlineIcon(color = if (canSkipPrev) iconColor else iconColor.copy(alpha = 0.30f), size = 21.dp)
                }
            }

            // 中央三通道花瓣播放键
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
                val playingFill = when {
                    !centerEnabled -> scheme.surfaceContainerHigh
                    midPressed -> scheme.primaryDim
                    else -> scheme.primary
                }
                val pausedWhiteFill = if (centerEnabled) Color(0xFFF4F7FC) else scheme.surfaceContainerHigh

                ExpressiveScallopCanvas(
                    morph = morph,
                    rotateActive = isPlaying && petalRotateEnabled && !powerSaverEnabled,
                    isLoading = isLoading,
                    durationMs = durationMs,
                    coverImage = coverImageBitmap,
                    playingFill = playingFill,
                    pausedFill = pausedWhiteFill,
                    ringColor = scheme.primary,
                    trackColor = scheme.surfaceContainerHigh.copy(alpha = 0.88f),
                )

                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                } else {
                    // 三通道图标配色同步渐变：暂停态亮白圆底配深墨三角，播放态封面配高对比亮白双杠
                    val glyphColor = when {
                        !centerEnabled -> scheme.onSurfaceVariant
                        hasCover -> lerpColor(Color(0xFF101622), Color.White, clampedMorph)
                        else -> lerpColor(Color(0xFF101622), scheme.onPrimary, clampedMorph)
                    }
                    MorphingPlayPauseIcon(
                        morph = iconMorph,
                        color = glyphColor,
                        size = 23.dp,
                    )
                }
            }

            // 下一首胶囊键（带向右滑出->左侧滑入 480ms 动态）
            Box(
                modifier = Modifier
                    .size(width = sideW, height = sideH)
                    .graphicsLayer { scaleX = nextScale; scaleY = nextScale }
                    .clip(RoundedCornerShape(50))
                    .background(if (nextPressed) pillFillPressed else pillFill)
                    .semantics { contentDescription = "下一首"; role = Role.Button }
                    .clickable(interactionSource = nextSource, indication = null, enabled = canSkipNext) {
                        WearHaptics.click(view)
                        triggerSkipAnim(nextIconShift, 1f)
                        onNext()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        val s = nextIconShift.value
                        translationX = s * 14.dp.toPx()
                        alpha = (1f - abs(s) * 0.85f).coerceIn(0.15f, 1f)
                    },
                ) {
                    VectorNextOutlineIcon(color = if (canSkipNext) iconColor else iconColor.copy(alpha = 0.30f), size = 21.dp)
                }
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
    playingFill: Color,
    pausedFill: Color,
    ringColor: Color,
    trackColor: Color,
) {
    val posMs by PlaybackManager.positionMs.collectAsState()
    val rawProgress = if (durationMs > 0L) (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val smoothProgress by animateFloatAsState(rawProgress, MotionTokens.linearTween(MotionTokens.PROGRESS_SMOOTH_MS), label = "scallop_prog")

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
        val f by spinTransition.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(MotionTokens.LOADING_SPIN_MS, easing = LinearEasing), RepeatMode.Restart),
            label = "scallop_spin_f",
        )
        f
    } else 0f

    val clampedMorph = morph.coerceIn(0f, 1f)
    val effectiveRingColor = lerpColor(Color.White.copy(alpha = 0.85f), ringColor, clampedMorph)

    Canvas(modifier = Modifier.fillMaxSize()) {
        val minSide = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)
        val strokePx = 3.0.dp.toPx()

        val outerBaseR = minSide * 0.450f
        val innerBaseR = minSide * 0.362f
        val amp = minSide * 0.025f * clampedMorph

        val trackPath = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, 0f, 1f, true)
        drawPath(trackPath, color = trackColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))

        if (isLoading) {
            val segEnd = spinFrac + 0.24f
            if (segEnd <= 1f) {
                val p = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, spinFrac, segEnd, false)
                drawPath(p, color = effectiveRingColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                val p1 = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, spinFrac, 1f, false)
                val p2 = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, 0f, segEnd - 1f, false)
                drawPath(p1, color = effectiveRingColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(p2, color = effectiveRingColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        } else if (smoothProgress > 0.004f) {
            val progPath = buildScallopPath(center, outerBaseR, amp, rotationRad, 12, 0f, smoothProgress.coerceAtLeast(0.015f), false)
            drawPath(progPath, color = effectiveRingColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else {
            val topR = outerBaseR + amp * cos((-rotationRad * 12f).toDouble()).toFloat()
            drawCircle(color = effectiveRingColor.copy(alpha = 0.92f), radius = strokePx * 0.56f, center = Offset(center.x, center.y - topR))
        }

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
                // 播放态柔和暗角确保亮封面白图标清晰；暂停态渐变为高辨识度亮白光罩（三通道状态冗余）
                if (clampedMorph > 0.01f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to Color.Black.copy(alpha = 0.50f * clampedMorph),
                            0.55f to Color.Black.copy(alpha = 0.30f * clampedMorph),
                            1.0f to Color.Black.copy(alpha = 0.18f * clampedMorph),
                            center = center,
                            radius = innerBaseR + amp,
                        ),
                        radius = innerBaseR + amp,
                        center = center,
                    )
                }
                val pauseWhiteAlpha = (1f - clampedMorph) * 0.86f
                if (pauseWhiteAlpha > 0.01f) {
                    drawPath(innerPath, color = pausedFill.copy(alpha = pauseWhiteAlpha), style = Fill)
                }
            }
            drawPath(innerPath, color = Color.White.copy(alpha = 0.18f), style = Stroke(width = 1.dp.toPx()))
        } else {
            val blendedFill = lerpColor(pausedFill, playingFill, clampedMorph)
            drawPath(innerPath, color = blendedFill, style = Fill)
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
    val animatedVol by animateFloatAsState(volumeRatio.coerceIn(0f, 1f), tween(MotionTokens.HUD_VALUE_MS), label = "hud_vol_arc")
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(MotionTokens.HUD_ENTER_MS)),
        exit = fadeOut(tween(MotionTokens.HUD_EXIT_MS)),
        modifier = modifier.fillMaxSize(),
    ) {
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
 * 跟手弹性右滑返回容器（位移阈值 >28% + Fling 轻甩速度 >260dp/s 双判定）：
 * - 全程 1:1 跟随手指移动，松手按位移或速度任一达标即完成返回，否则弹性回弹可反悔。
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
    val flingVelocityPx = with(density) { 260.dp.toPx() }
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
                .then(if (isDragging) Modifier.background(Color.Black.copy(alpha = (0.72f * (1f - dragProgress)).coerceIn(0f, 0.72f))) else Modifier)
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
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        var lockMode = 0
                        var thresholdHapticFired = false

                        while (true) {
                            val event = awaitPointerEvent(pass = pass)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (!change.pressed) {
                                val velocity = velocityTracker.calculateVelocity()
                                if (lockMode == 1) {
                                    val byDist = offsetX.value > widthPx * 0.28f
                                    val byFling = offsetX.value > widthPx * 0.08f && velocity.x > flingVelocityPx
                                    if (byDist || byFling) {
                                        dismissed = true
                                        if (!thresholdHapticFired) WearHaptics.gestureThreshold(view)
                                        scope.launch {
                                            offsetX.animateTo(widthPx, MotionTokens.decelTween(MotionTokens.NAV_SWIPE_SETTLE_MS))
                                            latestOnDismiss()
                                        }
                                    } else {
                                        scope.launch { offsetX.animateTo(0f, MotionTokens.dismissReboundSpring()) }
                                    }
                                } else if (lockMode == 2) {
                                    val byDist = offsetY.value > heightPx * 0.26f
                                    val byFling = offsetY.value > heightPx * 0.08f && velocity.y > flingVelocityPx
                                    if (byDist || byFling) {
                                        dismissed = true
                                        if (!thresholdHapticFired) WearHaptics.gestureThreshold(view)
                                        scope.launch {
                                            offsetY.animateTo(heightPx, MotionTokens.decelTween(MotionTokens.NAV_SWIPE_SETTLE_MS))
                                            latestOnDismiss()
                                        }
                                    } else {
                                        scope.launch { offsetY.animateTo(0f, MotionTokens.dismissReboundSpring()) }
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
                        translationX = offsetX.value; translationY = offsetY.value; scaleX = s; scaleY = s; alpha = 1f - dragProgress * 0.22f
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
