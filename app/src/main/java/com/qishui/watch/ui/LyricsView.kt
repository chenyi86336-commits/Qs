package com.qishui.watch.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.LyricLine
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.LyricsSettingsStore
import com.qishui.watch.state.PowerSaverStore
import com.qishui.watch.state.WearLyricFontSize
import com.qishui.watch.ui.components.MotionTokens
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.rememberWearRotaryListModifier
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var lo = 0; var hi = lines.lastIndex; var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= positionMs + 140L) { ans = mid; lo = mid + 1 } else hi = mid - 1
    }
    return ans
}

private fun buildLyricHighlightText(line: LyricLine, positionMs: Long, litColor: Color, sweepStyle: Boolean): AnnotatedString {
    val unlitColor = Color(0x62FFFFFF)
    val activeGlow = Shadow(color = litColor.copy(alpha = 0.50f), offset = Offset.Zero, blurRadius = 8f)
    val settledGlow = Shadow(color = litColor.copy(alpha = 0.22f), offset = Offset.Zero, blurRadius = 5f)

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
                val color = if (sweepStyle) lerp(unlitColor, litColor, fraction) else if (fraction > 0.1f) litColor else unlitColor
                val style = when {
                    fraction in 0.08f..0.98f -> SpanStyle(color = color, fontWeight = FontWeight.ExtraBold, shadow = activeGlow)
                    fraction >= 0.98f -> SpanStyle(color = litColor, fontWeight = FontWeight.ExtraBold, shadow = settledGlow)
                    else -> SpanStyle(color = unlitColor, fontWeight = FontWeight.SemiBold)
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
                    charFrac in 0.15f..0.95f -> SpanStyle(color = color, fontWeight = FontWeight.ExtraBold, shadow = activeGlow)
                    charFrac >= 0.95f -> SpanStyle(color = litColor, fontWeight = FontWeight.ExtraBold, shadow = settledGlow)
                    else -> SpanStyle(color = unlitColor, fontWeight = FontWeight.SemiBold)
                }
                withStyle(style) { append(line.text[i]) }
            }
        }
    }
}

@Composable
private fun LyricInterludeDots(isPlaying: Boolean, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "lrc_interlude_dots")
    val phase by transition.animateFloat(
        0f, (Math.PI * 2.0).toFloat(),
        infiniteRepeatable(tween(MotionTokens.LYRIC_DOTS_CYCLE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "lrc_dot_phase",
    )
    Row(modifier = modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 3) {
            val wave = if (isPlaying) ((sin(phase - i * 0.85f) + 1f) * 0.5f) else 0.35f
            Box(
                modifier = Modifier.size(7.dp).graphicsLayer {
                    val s = 0.78f + 0.34f * wave; scaleX = s; scaleY = s; alpha = 0.30f + 0.68f * wave
                }.clip(CircleShape).background(color),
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
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    val positionMs by PlaybackManager.positionMs.collectAsState()
    val settings by LyricsSettingsStore.state.collectAsState()
    val power by PowerSaverStore.state.collectAsState()
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val isUserDragged by listState.interactionSource.collectIsDraggedAsState()
    val scheme = MaterialTheme.colorScheme

    val effectivePowerSaver = power.isEffectivePowerSaver
    val effectiveWordHighlight = settings.wordHighlight && !effectivePowerSaver
    val effectiveBlur = settings.focusBlur && !effectivePowerSaver

    val activeIndex = remember(lyrics, positionMs) { findActiveLyricIndex(lyrics, positionMs) }
    var manualScrollUntilMs by remember { mutableLongStateOf(0L) }
    var manualActive by remember { mutableStateOf(false) }

    val showIntroDots = remember(lyrics, activeIndex, positionMs) {
        if (lyrics.isEmpty()) false else if (activeIndex < 0) lyrics.first().timeMs - positionMs > 900L else false
    }

    LaunchedEffect(isUserDragged) {
        if (isUserDragged) {
            manualActive = true; manualScrollUntilMs = System.currentTimeMillis() + 2500L
        } else if (manualActive) {
            delay((manualScrollUntilMs - System.currentTimeMillis()).coerceAtLeast(300L))
            if (System.currentTimeMillis() >= manualScrollUntilMs && !isUserDragged) {
                manualActive = false
                if (activeIndex in lyrics.indices) listState.animateScrollToItem(activeIndex, 0)
            }
        }
    }

    LaunchedEffect(activeIndex, lyrics.size, isPageActive) {
        if (!manualActive && activeIndex in lyrics.indices) listState.animateScrollToItem(activeIndex, 0)
    }

    LaunchedEffect(isPageActive) {
        if (isPageActive) runCatching { focusRequester.requestFocus() }
    }

    val textAlign = if (settings.centerAlign) TextAlign.Center else TextAlign.Start
    val boxAlign = if (settings.centerAlign) Alignment.Center else Alignment.CenterStart
    val pivotX = if (settings.centerAlign) 0.5f else 0f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                manualActive = true; manualScrollUntilMs = System.currentTimeMillis() + 2500L
                scope.launch {
                    listState.scrollBy(event.verticalScrollPixels)
                    delay(2550L)
                    if (System.currentTimeMillis() >= manualScrollUntilMs && !isUserDragged) {
                        manualActive = false
                        if (activeIndex in lyrics.indices) listState.animateScrollToItem(activeIndex, 0)
                    }
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable()
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onTogglePlayPause() }) },
    ) {
        val topFocusPadding = (maxHeight * 0.36f).coerceAtLeast(56.dp)
        val bottomFocusPadding = (maxHeight * 0.44f).coerceAtLeast(72.dp)

        if (lyricsLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = "加载歌词中...", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        } else if (lyrics.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LyricInterludeDots(isPlaying = isPlaying && !effectivePowerSaver, color = scheme.primary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = "纯音乐或暂无歌词", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(text = "支持 LRC / TTML 逐字歌词", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        } else {
            val fadeMod = if (settings.edgeFade) {
                Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(0.00f to Color.Transparent, 0.16f to Color.Black, 0.80f to Color.Black, 1.00f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                }
            } else Modifier

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = topFocusPadding, bottom = bottomFocusPadding, start = 18.dp, end = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().then(fadeMod),
            ) {
                if (showIntroDots) {
                    item(key = "lrc_intro_dots") {
                        AnimatedVisibility(
                            visible = showIntroDots,
                            enter = fadeIn(tween(MotionTokens.LYRIC_FADE_MS)),
                            exit = fadeOut(tween(MotionTokens.LYRIC_FADE_MS)),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = boxAlign) {
                                LyricInterludeDots(isPlaying = isPlaying && !effectivePowerSaver, color = Color.White)
                            }
                        }
                    }
                }

                itemsIndexed(lyrics, key = { idx, item -> "lrc_${idx}_${item.timeMs}" }) { index, line ->
                    val isActive = index == activeIndex
                    val distance = if (activeIndex < 0) index + 1 else abs(index - activeIndex)
                    val isPast = activeIndex >= 0 && index < activeIndex

                    val targetScale = when { isActive -> 1.04f; manualActive -> 0.96f; distance == 1 -> 0.93f; else -> 0.89f }
                    val targetAlpha = when { isActive -> 1.0f; manualActive -> 0.88f; isPast && distance == 1 -> 0.40f; distance == 1 -> 0.56f; distance == 2 -> 0.34f; else -> 0.22f }
                    val targetBlurDp = when { !effectiveBlur || isActive || manualActive || isUserDragged -> 0.dp; distance == 1 -> 0.9.dp; distance == 2 -> 2.0.dp; else -> 3.0.dp }

                    val animScale by animateFloatAsState(targetScale, MotionTokens.lyricScaleSpring(), label = "lrc_scale_$index")
                    val animAlpha by animateFloatAsState(targetAlpha, tween(MotionTokens.LYRIC_ALPHA_MS), label = "lrc_alpha_$index")
                    val animBlur by animateDpAsState(targetBlurDp, tween(MotionTokens.LYRIC_FADE_MS), label = "lrc_blur_$index")
                    val blurPx = with(density) { animBlur.toPx() }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(pivotX, 0.5f)
                                scaleX = animScale; scaleY = animScale; alpha = animAlpha
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                                    renderEffect = BlurEffect(blurPx, blurPx, TileMode.Decal)
                                }
                            }
                            .pointerInput(line.timeMs, settings.tapToSeek) {
                                detectTapGestures(
                                    onTap = {
                                        if (settings.tapToSeek) {
                                            WearHaptics.click(view)
                                            manualActive = false; onSeekTo(line.timeMs)
                                        }
                                    },
                                    onDoubleTap = { onTogglePlayPause() },
                                )
                            }
                            .padding(vertical = 2.dp),
                        contentAlignment = boxAlign,
                    ) {
                        if (isActive) {
                            if (effectiveWordHighlight) {
                                Text(
                                    text = buildLyricHighlightText(line, positionMs, Color.White, settings.sweepStyle),
                                    style = TextStyle(fontSize = settings.fontSize.activeSp.sp, lineHeight = (settings.fontSize.activeSp + 5f).sp, fontWeight = FontWeight.ExtraBold, textAlign = textAlign, letterSpacing = 0.2.sp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Text(
                                    text = line.text,
                                    style = TextStyle(color = scheme.primary, fontSize = settings.fontSize.activeSp.sp, lineHeight = (settings.fontSize.activeSp + 5f).sp, fontWeight = FontWeight.ExtraBold, textAlign = textAlign),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            Text(
                                text = line.text,
                                style = TextStyle(color = Color.White, fontSize = settings.fontSize.mainSp.sp, lineHeight = (settings.fontSize.mainSp + 4.5f).sp, fontWeight = FontWeight.SemiBold, textAlign = textAlign),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LyricsSettingsScreen(onBack: () -> Unit) {
    val settings by LyricsSettingsStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val rotaryMod = rememberWearRotaryListModifier(listState)
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val previewAlign = if (settings.centerAlign) TextAlign.Center else TextAlign.Start
    val previewBlurPx = with(density) { if (settings.focusBlur) 1.6.dp.toPx() else 0f }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().then(rotaryMod),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "歌词设置") } }

                    item {
                        val previewFadeMod = if (settings.edgeFade) {
                            Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(0.0f to Color.Transparent, 0.22f to Color.Black, 0.78f to Color.Black, 1.0f to Color.Transparent),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        } else Modifier

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(scheme.surfaceContainerLow)
                                .then(previewFadeMod)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "前一句柔和退后",
                                color = Color.White.copy(alpha = 0.42f),
                                fontSize = (settings.fontSize.mainSp - 1.5f).sp,
                                textAlign = previewAlign,
                                modifier = Modifier.fillMaxWidth().graphicsLayer {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && previewBlurPx > 0.5f) {
                                        renderEffect = BlurEffect(previewBlurPx, previewBlurPx, TileMode.Decal)
                                    }
                                },
                            )
                            val activeSample = if (settings.wordHighlight) {
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                                        append(if (settings.sweepStyle) "此刻流光" else "逐词点亮")
                                    }
                                    withStyle(SpanStyle(color = Color(0x62FFFFFF), fontWeight = FontWeight.SemiBold)) { append("唱这一句") }
                                }
                            } else {
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = scheme.primary, fontWeight = FontWeight.ExtraBold)) { append("此刻整行高亮这一句") }
                                }
                            }
                            Text(text = activeSample, fontSize = (settings.fontSize.activeSp - 1f).sp, textAlign = previewAlign, modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "下一句静待接续",
                                color = Color.White.copy(alpha = 0.50f),
                                fontSize = (settings.fontSize.mainSp - 1.5f).sp,
                                textAlign = previewAlign,
                                modifier = Modifier.fillMaxWidth().graphicsLayer {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && previewBlurPx > 0.5f) {
                                        renderEffect = BlurEffect(previewBlurPx, previewBlurPx, TileMode.Decal)
                                    }
                                },
                            )
                        }
                    }

                    item { WearM3ListSubHeader("字号", transformation = SurfaceTransformation(spec)) }
                    for (opt in WearLyricFontSize.entries) {
                        item(key = "font_${opt.id}") {
                            WearM3RadioRow(opt.label, settings.fontSize == opt, { LyricsSettingsStore.update { it.copy(fontSize = opt) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec))
                        }
                    }

                    item { WearM3ListSubHeader("显示效果", transformation = SurfaceTransformation(spec)) }
                    item { WearM3SwitchRow("流光逐字歌词", settings.wordHighlight, { v -> LyricsSettingsStore.update { it.copy(wordHighlight = v) } }, secondaryLabel = "逐字扫光高亮（省电档自动整行）", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    if (settings.wordHighlight) {
                        item { WearM3RadioRow("平滑扫光 (推荐)", settings.sweepStyle, { LyricsSettingsStore.update { it.copy(sweepStyle = true) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                        item { WearM3RadioRow("逐词点亮", !settings.sweepStyle, { LyricsSettingsStore.update { it.copy(sweepStyle = false) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    }
                    item { WearM3SwitchRow("歌词高斯模糊", settings.focusBlur, { v -> LyricsSettingsStore.update { it.copy(focusBlur = v) } }, secondaryLabel = "非当前句柔化 · 省电档自动关闭", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("上下渐隐遮罩", settings.edgeFade, { v -> LyricsSettingsStore.update { it.copy(edgeFade = v) } }, secondaryLabel = "圆屏上下边缘自然淡出", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("居中对齐", settings.centerAlign, { v -> LyricsSettingsStore.update { it.copy(centerAlign = v) } }, secondaryLabel = "关闭后改为左对齐", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3SwitchRow("轻点跳播", settings.tapToSeek, { v -> LyricsSettingsStore.update { it.copy(tapToSeek = v) } }, secondaryLabel = "点任意歌词立即跳至该处", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                }
            }
        }
    }
}
