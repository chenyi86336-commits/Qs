package com.qishui.watch.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.LyricLine
import com.qishui.watch.state.LyricsSettingsStore
import com.qishui.watch.state.WearLyricFontSize
import com.qishui.watch.state.WearLyricsSettings
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var lo = 0
    var hi = lines.lastIndex
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= positionMs + 140L) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

private fun buildLyricHighlightText(
    line: LyricLine,
    positionMs: Long,
    litColor: Color,
    sweepStyle: Boolean,
): AnnotatedString {
    val unlitColor = Color(0x62FFFFFF)
    val activeGlow = Shadow(
        color = litColor.copy(alpha = 0.65f),
        offset = Offset.Zero,
        blurRadius = 12f,
    )
    val settledGlow = Shadow(
        color = litColor.copy(alpha = 0.30f),
        offset = Offset.Zero,
        blurRadius = 7f,
    )

    return buildAnnotatedString {
        if (line.words.isNotEmpty()) {
            for (word in line.words) {
                val dur = word.durationMs.coerceAtLeast(45L)
                val endMs = word.startMs + dur
                val fraction = when {
                    positionMs >= endMs -> 1f
                    positionMs <= word.startMs -> 0f
                    else -> ((positionMs - word.startMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                }
                val color = if (sweepStyle) lerp(unlitColor, litColor, fraction) else {
                    if (fraction > 0.1f) litColor else unlitColor
                }
                val style = when {
                    fraction > 0.08f && fraction < 0.98f -> SpanStyle(
                        color = color,
                        fontWeight = FontWeight.ExtraBold,
                        shadow = activeGlow,
                    )
                    fraction >= 0.98f -> SpanStyle(
                        color = litColor,
                        fontWeight = FontWeight.ExtraBold,
                        shadow = settledGlow,
                    )
                    else -> SpanStyle(
                        color = unlitColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                withStyle(style) { append(word.text) }
            }
        } else {
            val dur = line.durationMs.coerceAtLeast(700L)
            val lineProgress = ((positionMs - line.timeMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            val totalChars = line.text.length
            if (totalChars <= 0) return@buildAnnotatedString
            val sweepPos = lineProgress * totalChars
            for (i in 0 until totalChars) {
                val charFrac = (sweepPos - i).coerceIn(0f, 1f)
                val color = lerp(unlitColor, litColor, charFrac)
                val style = when {
                    charFrac > 0.15f && charFrac < 0.95f -> SpanStyle(
                        color = color,
                        fontWeight = FontWeight.ExtraBold,
                        shadow = activeGlow,
                    )
                    charFrac >= 0.95f -> SpanStyle(
                        color = litColor,
                        fontWeight = FontWeight.ExtraBold,
                        shadow = settledGlow,
                    )
                    else -> SpanStyle(
                        color = unlitColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                withStyle(style) { append(line.text[i]) }
            }
        }
    }
}

@Composable
private fun LyricInterludeDots(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "lrc_interlude_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "lrc_dot_phase",
    )

    Row(
        modifier = modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until 3) {
            val wave = if (isPlaying) ((sin(phase - i * 0.85f) + 1f) * 0.5f) else 0.35f
            val dotScale = 0.78f + 0.34f * wave
            val dotAlpha = 0.30f + 0.68f * wave
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                        alpha = dotAlpha
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
fun WearRippleLyricsPage(
    lyrics: List<LyricLine>,
    lyricsLoading: Boolean,
    isPlaying: Boolean,
    isPageActive: Boolean,
    positionMs: Long,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    val settings by LyricsSettingsStore.state.collectAsState()
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val isUserDragged by listState.interactionSource.collectIsDraggedAsState()
    val scheme = MaterialTheme.colorScheme

    val activeIndex = remember(lyrics, positionMs) { findActiveLyricIndex(lyrics, positionMs) }
    var manualScrollUntilMs by remember { mutableLongStateOf(0L) }
    var manualActive by remember { mutableStateOf(false) }

    val showIntroDots = remember(lyrics, activeIndex, positionMs) {
        if (lyrics.isEmpty()) false
        else if (activeIndex < 0) lyrics.first().timeMs - positionMs > 900L
        else false
    }

    LaunchedEffect(isUserDragged) {
        if (isUserDragged) {
            manualActive = true
            manualScrollUntilMs = System.currentTimeMillis() + 2600L
        } else if (manualActive) {
            val wait = (manualScrollUntilMs - System.currentTimeMillis()).coerceAtLeast(300L)
            delay(wait)
            if (System.currentTimeMillis() >= manualScrollUntilMs && !isUserDragged) {
                manualActive = false
                if (activeIndex in lyrics.indices) {
                    listState.animateScrollToItem(index = activeIndex, scrollOffset = 0)
                }
            }
        }
    }

    LaunchedEffect(activeIndex, lyrics.size, isPageActive) {
        if (!manualActive && activeIndex in lyrics.indices) {
            listState.animateScrollToItem(index = activeIndex, scrollOffset = 0)
        }
    }

    LaunchedEffect(isPageActive) {
        if (isPageActive) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val textAlign = if (settings.centerAlign) TextAlign.Center else TextAlign.Start
    val boxAlign = if (settings.centerAlign) Alignment.Center else Alignment.CenterStart
    val pivotX = if (settings.centerAlign) 0.5f else 0f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                manualActive = true
                manualScrollUntilMs = System.currentTimeMillis() + 2600L
                scope.launch {
                    listState.scrollBy(event.verticalScrollPixels)
                    delay(2650L)
                    if (System.currentTimeMillis() >= manualScrollUntilMs && !isUserDragged) {
                        manualActive = false
                        if (activeIndex in lyrics.indices) {
                            listState.animateScrollToItem(index = activeIndex, scrollOffset = 0)
                        }
                    }
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onTogglePlayPause() })
            },
    ) {
        val viewportHeight = maxHeight
        val topFocusPadding = (viewportHeight * 0.36f).coerceAtLeast(58.dp)
        val bottomFocusPadding = (viewportHeight * 0.44f).coerceAtLeast(72.dp)

        if (lyricsLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QishuiLoadingRing(size = 24.dp, color = scheme.primary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "正在加载歌词...",
                        color = scheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else if (lyrics.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 26.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LyricInterludeDots(isPlaying = isPlaying, color = scheme.primary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "纯音乐或暂无歌词",
                        color = scheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "双击屏幕暂停 / 播放",
                        color = scheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = topFocusPadding,
                    bottom = bottomFocusPadding,
                    start = 20.dp,
                    end = 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.16f to Color.Black,
                                0.80f to Color.Black,
                                1.00f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                if (showIntroDots) {
                    item(key = "lrc_intro_dots") {
                        AnimatedVisibility(
                            visible = showIntroDots,
                            enter = fadeIn(tween(240)),
                            exit = fadeOut(tween(240)),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = boxAlign) {
                                LyricInterludeDots(isPlaying = isPlaying, color = Color.White)
                            }
                        }
                    }
                }

                itemsIndexed(
                    items = lyrics,
                    key = { idx, item -> "lrc_${idx}_${item.timeMs}" },
                ) { index, line ->
                    val isActive = index == activeIndex
                    val distance = if (activeIndex < 0) index + 1 else abs(index - activeIndex)
                    val isPast = activeIndex >= 0 && index < activeIndex

                    val targetScale = when {
                        isActive -> 1.04f
                        manualActive -> 0.96f
                        distance == 1 -> 0.93f
                        else -> 0.89f
                    }
                    val targetAlpha = when {
                        isActive -> 1.0f
                        manualActive -> 0.88f
                        isPast && distance == 1 -> 0.40f
                        distance == 1 -> 0.56f
                        distance == 2 -> 0.34f
                        else -> 0.22f
                    }
                    val targetBlurDp = when {
                        !settings.focusBlur || isActive || manualActive || isUserDragged -> 0.dp
                        distance == 1 -> 0.7.dp
                        distance == 2 -> 1.8.dp
                        else -> 3.0.dp
                    }

                    val animScale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessLow),
                        label = "lrc_scale_$index",
                    )
                    val animAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(durationMillis = 280),
                        label = "lrc_alpha_$index",
                    )
                    val animBlur by animateDpAsState(
                        targetValue = targetBlurDp,
                        animationSpec = tween(durationMillis = 260),
                        label = "lrc_blur_$index",
                    )

                    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && animBlur > 0.1.dp) {
                        Modifier.blur(animBlur)
                    } else {
                        Modifier
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(pivotX, 0.5f)
                                scaleX = animScale
                                scaleY = animScale
                                alpha = animAlpha
                            }
                            .then(blurModifier)
                            .pointerInput(line.timeMs, settings.tapToSeek) {
                                detectTapGestures(
                                    onTap = {
                                        if (settings.tapToSeek) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            manualActive = false
                                            onSeekTo(line.timeMs)
                                        }
                                    },
                                    onDoubleTap = { onTogglePlayPause() },
                                )
                            }
                            .padding(vertical = 2.dp),
                        contentAlignment = boxAlign,
                    ) {
                        if (isActive) {
                            if (settings.wordHighlight) {
                                val flowing = buildLyricHighlightText(
                                    line = line,
                                    positionMs = positionMs,
                                    litColor = Color.White,
                                    sweepStyle = settings.sweepStyle,
                                )
                                Text(
                                    text = flowing,
                                    style = TextStyle(
                                        fontSize = settings.fontSize.activeSp.sp,
                                        lineHeight = (settings.fontSize.activeSp + 5f).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = textAlign,
                                        letterSpacing = 0.2.sp,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Text(
                                    text = line.text,
                                    style = TextStyle(
                                        color = scheme.primary,
                                        fontSize = settings.fontSize.activeSp.sp,
                                        lineHeight = (settings.fontSize.activeSp + 5f).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = textAlign,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            Text(
                                text = line.text,
                                style = TextStyle(
                                    color = Color.White,
                                    fontSize = settings.fontSize.mainSp.sp,
                                    lineHeight = (settings.fontSize.mainSp + 4.5f).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = textAlign,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 1:1 复刻 lx-music-compose `WearLyricsSettingsScreen`
 */
@Composable
fun LyricsSettingsScreen(
    onBack: () -> Unit,
) {
    val settings by LyricsSettingsStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(scheme.background)) {
            AmbientBackdropCanvas(accentColor = scheme.primary, intensity = 0.55f)

            ScreenScaffold(
                scrollState = listState,
                contentPadding = PaddingValues(top = 36.dp, start = 10.dp, end = 10.dp, bottom = 18.dp),
                edgeButton = {
                    EdgeButton(
                        onClick = onBack,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ),
                    ) {
                        Text(text = "完成", fontWeight = FontWeight.SemiBold)
                    }
                },
            ) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(text = "歌词显示设置", color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    item {
                        WearM3SwitchRow(
                            label = "逐字高亮",
                            secondaryLabel = if (settings.wordHighlight) "已开启卡拉OK逐字渲染" else "整行主题色高亮",
                            checked = settings.wordHighlight,
                            onCheckedChange = { v -> LyricsSettingsStore.update { it.copy(wordHighlight = v) } },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    if (settings.wordHighlight) {
                        item {
                            WearM3RadioRow(
                                label = "平滑扫光风格",
                                selected = settings.sweepStyle,
                                onSelect = { LyricsSettingsStore.update { it.copy(sweepStyle = true) } },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                        item {
                            WearM3RadioRow(
                                label = "逐词切换风格",
                                selected = !settings.sweepStyle,
                                onSelect = { LyricsSettingsStore.update { it.copy(sweepStyle = false) } },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    item {
                        WearM3SwitchRow(
                            label = "景深模糊",
                            secondaryLabel = "非当前行按距离虚化聚焦",
                            checked = settings.focusBlur,
                            onCheckedChange = { v -> LyricsSettingsStore.update { it.copy(focusBlur = v) } },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item {
                        WearM3SwitchRow(
                            label = "居中对齐",
                            secondaryLabel = if (settings.centerAlign) "圆屏对称居中（LX风格）" else "左对齐（Apple Music风格）",
                            checked = settings.centerAlign,
                            onCheckedChange = { v -> LyricsSettingsStore.update { it.copy(centerAlign = v) } },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item {
                        WearM3SwitchRow(
                            label = "轻点歌词跳转",
                            checked = settings.tapToSeek,
                            onCheckedChange = { v -> LyricsSettingsStore.update { it.copy(tapToSeek = v) } },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item { WearM3ListSubHeader(title = "歌词字号") }

                    for (opt in WearLyricFontSize.entries) {
                        item(key = "font_${opt.id}") {
                            WearM3RadioRow(
                                label = opt.label,
                                selected = settings.fontSize == opt,
                                onSelect = { LyricsSettingsStore.update { it.copy(fontSize = opt) } },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }
                }
            }
        }
    }
}
