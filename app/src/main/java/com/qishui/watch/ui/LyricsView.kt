package com.qishui.watch.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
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
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.LyricLine
import com.qishui.watch.ui.components.QishuiLoadingRing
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

private fun buildFlowingLyricText(
    line: LyricLine,
    positionMs: Long,
    glowColor: Color,
): AnnotatedString {
    val dimColor = Color(0x7AE0EAF2)
    val litColor = Color.White
    val activeGlow = Shadow(
        color = glowColor.copy(alpha = 0.65f),
        offset = Offset.Zero,
        blurRadius = 10f,
    )

    return buildAnnotatedString {
        if (line.words.isNotEmpty()) {
            for (word in line.words) {
                val endMs = word.startMs + word.durationMs.coerceAtLeast(40L)
                val fraction = when {
                    positionMs >= endMs -> 1f
                    positionMs <= word.startMs -> 0f
                    else -> ((positionMs - word.startMs).toFloat() / word.durationMs.coerceAtLeast(40L).toFloat())
                        .coerceIn(0f, 1f)
                }
                val color = lerp(dimColor, litColor, fraction)
                val style = if (fraction > 0.35f) {
                    SpanStyle(color = color, fontWeight = FontWeight.Bold, shadow = activeGlow)
                } else {
                    SpanStyle(color = color, fontWeight = FontWeight.SemiBold)
                }
                withStyle(style) {
                    append(word.text)
                }
            }
        } else {
            val dur = line.durationMs.coerceAtLeast(600L)
            val lineProgress = ((positionMs - line.timeMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            val totalChars = line.text.length
            if (totalChars <= 0) return@buildAnnotatedString

            val sweepPos = lineProgress * totalChars
            for (i in 0 until totalChars) {
                val charFrac = (sweepPos - i).coerceIn(0f, 1f)
                val color = lerp(dimColor, litColor, charFrac)
                val style = if (charFrac > 0.4f) {
                    SpanStyle(color = color, fontWeight = FontWeight.Bold, shadow = activeGlow)
                } else {
                    SpanStyle(color = color, fontWeight = FontWeight.SemiBold)
                }
                withStyle(style) {
                    append(line.text[i])
                }
            }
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

    val activeIndex = remember(lyrics, positionMs) {
        findActiveLyricIndex(lyrics, positionMs)
    }

    var manualScrollUntilMs by remember { mutableLongStateOf(0L) }
    var manualActive by remember { mutableStateOf(false) }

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

    val primaryColor = MaterialTheme.colorScheme.primary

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
            .focusable(),
    ) {
        val topPadding = maxHeight * 0.39f
        val bottomPadding = maxHeight * 0.44f
        val horizontalSafePadding = maxWidth * 0.11f

        if (lyricsLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QishuiLoadingRing(size = 24.dp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "同步歌词中...",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                    )
                }
            }
        } else if (lyrics.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTogglePlayPause()
                            },
                        )
                    }
                    .padding(horizontal = horizontalSafePadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "纯音乐，请欣赏",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = topPadding,
                    bottom = bottomPadding,
                    start = horizontalSafePadding,
                    end = horizontalSafePadding,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.17f to Color.Black,
                                0.83f to Color.Black,
                                1.00f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                itemsIndexed(
                    items = lyrics,
                    key = { idx, item -> "${item.timeMs}_$idx" },
                ) { index, line ->
                    val isCurrent = index == activeIndex
                    val distance = kotlin.math.abs(index - activeIndex)
                    val dimAlpha = when {
                        isCurrent -> 1.0f
                        distance == 1 -> 0.42f
                        distance == 2 -> 0.24f
                        else -> 0.14f
                    }

                    val targetScale by animateFloatAsState(
                        targetValue = if (isCurrent) 1.05f else 0.94f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                        label = "lyric_scale",
                    )

                    if (isCurrent) {
                        val flowing = buildFlowingLyricText(
                            line = line,
                            positionMs = positionMs,
                            glowColor = primaryColor,
                        )
                        Text(
                            text = flowing,
                            style = TextStyle(
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                textAlign = TextAlign.Center,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = targetScale
                                    scaleY = targetScale
                                }
                                .pointerInput(line.timeMs, isPlaying) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onTogglePlayPause()
                                        },
                                    )
                                }
                                .padding(vertical = 8.dp),
                        )
                    } else {
                        Text(
                            text = line.text,
                            color = Color(0xFFD8E4EE).copy(alpha = dimAlpha),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = targetScale
                                    scaleY = targetScale
                                }
                                .pointerInput(line.timeMs, isPlaying) {
                                    detectTapGestures(
                                        onTap = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            manualActive = false
                                            onSeekTo(line.timeMs)
                                        },
                                        onDoubleTap = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onTogglePlayPause()
                                        },
                                    )
                                }
                                .padding(vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
