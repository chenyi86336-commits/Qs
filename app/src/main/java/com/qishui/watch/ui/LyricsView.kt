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
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.LyricLine
import com.qishui.watch.ui.components.QishuiLoadingRing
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

private fun buildAppleMusicLyricText(
    line: LyricLine,
    positionMs: Long,
): AnnotatedString {
    val unlitColor = Color(0x5EFFFFFF)
    val litColor = Color.White
    val activeGlow = Shadow(
        color = Color(0x99FFFFFF),
        offset = Offset.Zero,
        blurRadius = 14f,
    )
    val settledGlow = Shadow(
        color = Color(0x52FFFFFF),
        offset = Offset.Zero,
        blurRadius = 8f,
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
                val color = lerp(unlitColor, litColor, fraction)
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
                        fontWeight = FontWeight.Bold,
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
                        fontWeight = FontWeight.Bold,
                    )
                }
                withStyle(style) { append(line.text[i]) }
            }
        }
    }
}

@Composable
private fun AppleMusicInterludeDots(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "am_interlude_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "am_dot_phase",
    )

    Row(
        modifier = modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until 3) {
            val wave = if (isPlaying) {
                ((sin(phase - i * 0.85f) + 1f) * 0.5f)
            } else {
                0.35f
            }
            val dotScale = 0.78f + 0.34f * wave
            val dotAlpha = 0.30f + 0.68f * wave
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                        alpha = dotAlpha
                    }
                    .clip(CircleShape)
                    .background(Color.White),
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
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val isUserDragged by listState.interactionSource.collectIsDraggedAsState()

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
            manualScrollUntilMs = System.currentTimeMillis() + 3000L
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                manualActive = true
                manualScrollUntilMs = System.currentTimeMillis() + 3000L
                scope.launch {
                    listState.scrollBy(event.verticalScrollPixels)
                    delay(3050L)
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
                detectTapGestures(
                    onDoubleTap = { onTogglePlayPause() },
                )
            },
    ) {
        val viewportHeight = maxHeight
        val topFocusPadding = (viewportHeight * 0.34f).coerceAtLeast(56.dp)
        val bottomFocusPadding = (viewportHeight * 0.44f).coerceAtLeast(72.dp)

        if (lyricsLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QishuiLoadingRing(size = 24.dp, color = Color.White)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "正在同步歌词...",
                        color = Color(0xB8FFFFFF),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else if (lyrics.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AppleMusicInterludeDots(isPlaying = isPlaying)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "纯音乐或暂无歌词",
                        color = Color(0xCCFFFFFF),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "双击屏幕可暂停 / 播放",
                        color = Color(0x78FFFFFF),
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
                    start = 22.dp,
                    end = 22.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
                    item(key = "am_intro_dots") {
                        AnimatedVisibility(
                            visible = showIntroDots,
                            enter = fadeIn(tween(240)),
                            exit = fadeOut(tween(240)),
                        ) {
                            AppleMusicInterludeDots(isPlaying = isPlaying)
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
                        isActive -> 1.05f
                        manualActive -> 0.96f
                        distance == 1 -> 0.93f
                        else -> 0.88f
                    }
                    val targetAlpha = when {
                        isActive -> 1.0f
                        manualActive -> 0.86f
                        isPast && distance == 1 -> 0.36f
                        distance == 1 -> 0.52f
                        distance == 2 -> 0.32f
                        else -> 0.20f
                    }
                    val targetBlurDp = when {
                        isActive || manualActive || isUserDragged -> 0.dp
                        distance == 1 -> 0.7.dp
                        distance == 2 -> 2.0.dp
                        else -> 3.2.dp
                    }

                    val animScale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = spring(
                            dampingRatio = 0.74f,
                            stiffness = Spring.StiffnessLow,
                        ),
                        label = "am_lrc_scale_$index",
                    )
                    val animAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(durationMillis = 300),
                        label = "am_lrc_alpha_$index",
                    )
                    val animBlur by animateDpAsState(
                        targetValue = targetBlurDp,
                        animationSpec = tween(durationMillis = 280),
                        label = "am_lrc_blur_$index",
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
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                scaleX = animScale
                                scaleY = animScale
                                alpha = animAlpha
                            }
                            .then(blurModifier)
                            .pointerInput(line.timeMs) {
                                detectTapGestures(
                                    onTap = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        manualActive = false
                                        onSeekTo(line.timeMs)
                                    },
                                    onDoubleTap = {
                                        onTogglePlayPause()
                                    },
                                )
                            }
                            .padding(vertical = 2.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (isActive) {
                            val flowing = buildAppleMusicLyricText(line = line, positionMs = positionMs)
                            Text(
                                text = flowing,
                                style = TextStyle(
                                    fontSize = 18.sp,
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    textAlign = TextAlign.Start,
                                    letterSpacing = 0.2.sp,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = line.text,
                                style = TextStyle(
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    lineHeight = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Start,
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
