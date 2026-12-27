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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.Text
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 零冲突原生跟手退出容器：
 * - 二级列表页（edgeOnly = false）：屏幕任意位置向右滑即可跟手缩小并平滑退出；
 * - 四屏播放页（edgeOnly = true, allowPullDown = true）：
 *   1) 从最左表圈边缘（28dp）向右滑：在 PointerEventPass.Initial 抢占拦截，4 屏均可一键右滑退出，且绝不误吞左侧按钮点击；
 *   2) 主控/音量/信息页任意位置向下轻滑（歌词页顶部下拉区）：跟手缩小下滑收起，与左右切屏零冲突。
 */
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
                        var lockMode = 0 // 0=undecided, 1=horizontal, 2=vertical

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
                                            offsetX.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 500f))
                                        }
                                    }
                                } else if (lockMode == 2) {
                                    if (offsetY.value > heightPx * 0.22f) {
                                        dismissed = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch {
                                            offsetY.animateTo(heightPx, tween(160))
                                            onDismiss()
                                        }
                                    } else {
                                        scope.launch {
                                            offsetY.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 500f))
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
                                } else if (canVertical && dy > touchSlop && dy > abs(dx) * 1.2f) {
                                    lockMode = 2
                                } else if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                                    // 其他方向滑动立刻放行给 HorizontalPager / TransformingLazyColumn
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
                    }
                    .clip(CircleShape),
                content = content,
            )
        }
    }
}

/**
 * 无黑底悬浮时钟（彻底消除系统默认 TimeText 顶部突兀的实心黑胶囊块）：
 * - 在播放页：纯白柔光文字直接融进 6 色流体背景，下方配极细轻盈下拉提示横条；
 * - 在列表页：加极柔和顶缘羽化渐变，让列表卡片平滑滑入时钟下方。
 */
@Composable
fun WatchFloatingClock(
    isPlayerOverlay: Boolean,
    showPullHandle: Boolean = false,
) {
    var timeText by remember { mutableStateOf(formatCurrentClock()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                timeText = formatCurrentClock()
                delay(10_000L)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!isPlayerOverlay) {
                    Modifier.background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xD6000000), Color(0x66000000), Color.Transparent),
                        )
                    )
                } else {
                    Modifier
                }
            )
            .padding(top = 5.dp, bottom = 6.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = timeText,
                style = TextStyle(
                    color = Color.White.copy(alpha = if (isPlayerOverlay) 0.84f else 0.90f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                    shadow = Shadow(
                        color = Color(0x80000000),
                        offset = Offset(0f, 1f),
                        blurRadius = 4f,
                    ),
                ),
                maxLines = 1,
            )
            if (showPullHandle) {
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .size(width = 22.dp, height = 2.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f)),
                )
            }
        }
    }
}

private fun formatCurrentClock(): String {
    val cal = Calendar.getInstance()
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val min = cal.get(Calendar.MINUTE)
    return "%d:%02d".format(hour, min)
}

/**
 * 统一微磨砂玻璃弹簧按压按钮：
 * 按下回缩至 0.88x + 边缘亮光增强 + 手表线性马达轻震动（HapticFeedback）。
 */
@Composable
fun TactileGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    containerColor: Color = Color(0x4A141A24),
    pressedColor: Color = Color(0x6E273244),
    borderColor: Color = Color(0x30FFFFFF),
    pressedScale: Float = 0.88f,
    enableHaptic: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.65f,
            stiffness = 700f,
        ),
        label = "tactile_scale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (isPressed) pressedColor else containerColor)
            .border(
                width = 0.8.dp,
                color = if (isPressed) Color(0x58FFFFFF) else borderColor,
                shape = shape,
            )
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

/**
 * WearRipple 极坐标 10 瓣余弦波 Path 公式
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
 * 旗舰精修版 WearRipple 10 瓣花瓣波浪主按钮：
 * - 按下弹性回缩 0.90x + 手表线性马达轻震动；
 * - 外圈高对比纯白波浪进度弧 + 前沿微光点（任意封面底色下都清晰高级）；
 * - 彻底消除播放三角形中间的竖向抗锯齿拼缝。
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
    size: Dp = 94.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1.0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 650f),
        label = "petal_press_scale",
    )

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

    val loadingAngle = if (isLoading) {
        val inf = rememberInfiniteTransition(label = "petal_loading")
        val a by inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "petal_loading_angle",
        )
        a
    } else {
        0f
    }

    var rotationDeg by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current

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
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val strokePx = 4.2.dp.toPx()

            val buttonRadius = minDim * 0.355f
            val ringRadius = (buttonRadius + strokePx * 1.55f).coerceAtMost((minDim / 2f) - strokePx * 0.85f)

            // 1. 外圈未播波浪底轨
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
                color = Color.White.copy(alpha = 0.16f),
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // 2. 加载流光弧 OR 已播高对比波浪进度弧 + 前沿微光点
            if (isLoading) {
                val loadStart = Math.toRadians((loadingAngle - 90f).toDouble()).toFloat()
                val loadPath = buildWearRipplePolarWavePath(
                    radius = ringRadius,
                    morph = 0f,
                    rotationDeg = 0f,
                    startAngleRad = loadStart,
                    sweepRad = fullCircleRad * 0.30f,
                    center = center,
                )
                drawPath(
                    path = loadPath,
                    color = Color.White.copy(alpha = 0.90f),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            } else if (animatedProgress > 0.004f) {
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
                    color = ringColor.copy(alpha = 0.95f),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                // 进度前沿柔光点
                val endAngle = startTopRad + sweepRad
                val rotRad = 0.017453292f * rotationDeg
                val rEnd = lerp(ringRadius, ringRadius * (1.0f + 0.05f * cos((endAngle - rotRad) * 10.0f)), morph)
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f),
                    radius = strokePx * 0.56f,
                    center = Offset(center.x + rEnd * cos(endAngle), center.y + rEnd * sin(endAngle)),
                )
            } else {
                val rotRad = 0.017453292f * rotationDeg
                val r0 = lerp(ringRadius, ringRadius * (1.0f + 0.05f * cos((startTopRad - rotRad) * 10.0f)), morph)
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = strokePx * 0.50f,
                    center = Offset(center.x, center.y - r0),
                )
            }

            // 3. 中央 10 瓣花瓣波浪主按钮本体 + 极细顶部高光边缘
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
                color = if (isPressed) buttonColor.copy(alpha = 0.88f) else buttonColor,
                style = Fill,
            )
            drawPath(
                path = bodyPath,
                color = Color.White.copy(alpha = 0.22f),
                style = Stroke(width = 0.8.dp.toPx()),
            )
        }

        // 4. 中央直立无缝形变 Play/Pause 图标
        if (isLoading) {
            QishuiLoadingRing(
                size = 24.dp,
                strokeWidth = 2.6.dp,
                color = iconColor,
                trackColor = iconColor.copy(alpha = 0.22f),
            )
        } else {
            MorphingPlayPauseIcon(
                progress = morph,
                color = iconColor,
                size = 32.dp,
            )
        }
    }
}

/**
 * 无拼缝圆角形变 Play / Pause 图标：
 * - 纯播放态（progress <= 0.04）：单路径圆润实心播放三角，彻底杜绝双四边形抗锯齿竖缝；
 * - 纯暂停态（progress >= 0.96）：双圆角矩形条；
 * - 过渡态：双四边形中心微重叠 1.2px 无缝衔接。
 */
@Composable
fun MorphingPlayPauseIcon(
    progress: Float,
    color: Color,
    size: Dp = 32.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val t = progress.coerceIn(0f, 1f)

        if (t <= 0.04f) {
            // 单路径圆润播放三角（零竖向拼缝）
            val path = Path().apply {
                moveTo(w * 0.30f, h * 0.23f)
                quadraticTo(w * 0.30f, h * 0.16f, w * 0.37f, h * 0.20f)
                lineTo(w * 0.80f, h * 0.46f)
                quadraticTo(w * 0.86f, h * 0.50f, w * 0.80f, h * 0.54f)
                lineTo(w * 0.37f, h * 0.80f)
                quadraticTo(w * 0.30f, h * 0.84f, w * 0.30f, h * 0.77f)
                close()
            }
            drawPath(path = path, color = color, style = Fill)
        } else if (t >= 0.96f) {
            // 精致圆角暂停双条
            val barW = w * 0.21f
            val barH = h * 0.62f
            val top = h * 0.19f
            val rad = CornerRadius(barW * 0.45f, barW * 0.45f)
            drawRoundRect(color = color, topLeft = Offset(w * 0.22f, top), size = Size(barW, barH), cornerRadius = rad)
            drawRoundRect(color = color, topLeft = Offset(w * 0.57f, top), size = Size(barW, barH), cornerRadius = rad)
        } else {
            val pauseLeftX0 = 0.22f
            val pauseLeftX1 = 0.43f
            val pauseRightX0 = 0.57f
            val pauseRightX1 = 0.78f
            val pauseTop = 0.19f
            val pauseBottom = 0.81f

            val playLeft = 0.31f
            val playMidX = 0.57f
            val playTipX = 0.83f
            val playTop = 0.19f
            val playMidY = 0.50f
            val playBottom = 0.81f

            // 在接近三角形阶段给中缝加微弱重叠，彻底消除过渡期白缝
            val weldOverlap = (1f - t) * 1.2f

            val leftQuad = Path().apply {
                moveTo(w * lerp(playLeft, pauseLeftX0, t), h * lerp(playTop, pauseTop, t))
                lineTo(w * lerp(playMidX, pauseLeftX1, t) + weldOverlap, h * lerp(0.345f, pauseTop, t))
                lineTo(w * lerp(playMidX, pauseLeftX1, t) + weldOverlap, h * lerp(0.655f, pauseBottom, t))
                lineTo(w * lerp(playLeft, pauseLeftX0, t), h * lerp(playBottom, pauseBottom, t))
                close()
            }
            val rightQuad = Path().apply {
                moveTo(w * lerp(playMidX, pauseRightX0, t) - weldOverlap, h * lerp(0.345f, pauseTop, t))
                lineTo(w * lerp(playTipX, pauseRightX1, t), h * lerp(playMidY, pauseTop, t))
                lineTo(w * lerp(playTipX, pauseRightX1, t), h * lerp(playMidY, pauseBottom, t))
                lineTo(w * lerp(playMidX, pauseRightX0, t) - weldOverlap, h * lerp(0.655f, pauseBottom, t))
                close()
            }
            drawPath(path = leftQuad, color = color, style = Fill)
            drawPath(path = rightQuad, color = color, style = Fill)
        }
    }
}
