package com.qishui.watch.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.LyricLine
import com.qishui.watch.ui.components.FluidCoverBackground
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
    val dimColor = Color(0x66DCEAE6)
    val litColor = Color.White
    val activeGlow = Shadow(
        color = glowColor.copy(alpha = 0.78f),
        offset = Offset.Zero,
        blurRadius = 11f,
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
                    SpanStyle(color = color, fontWeight = FontWeight.Medium)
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
                    SpanStyle(color = color, fontWeight = FontWeight.Medium)
                }
                withStyle(style) {
                    append(line.text[i])
                }
            }
        }
    }
}

@Composable
fun FullscreenLyricsView(
    trackName: String,
    lyrics: List<LyricLine>,
    lyricsLoading: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onExitLyrics: () -> Unit,
) {
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    val activeIndex = remember(lyrics, positionMs) {
        findActiveLyricIndex(lyrics, positionMs)
    }

    var manualScrollUntilMs by remember { mutableLongStateOf(0L) }
    var manualActive by remember { mutableStateOf(false) }
    var actionHint by remember { mutableStateOf("") }

    LaunchedEffect(actionHint) {
        if (actionHint.isNotBlank()) {
            delay(1100L)
            actionHint = ""
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            manualActive = true
            manualScrollUntilMs = System.currentTimeMillis() + 3000L
        } else if (manualActive) {
            val wait = (manualScrollUntilMs - System.currentTimeMillis()).coerceAtLeast(300L)
            delay(wait)
            if (System.currentTimeMillis() >= manualScrollUntilMs && !listState.isScrollInProgress) {
                manualActive = false
                if (activeIndex >= 0 && activeIndex < lyrics.size) {
                    listState.animateScrollToItem(index = activeIndex, scrollOffset = 0)
                }
            }
        }
    }

    LaunchedEffect(activeIndex, lyrics.size) {
        if (!manualActive && activeIndex >= 0 && activeIndex < lyrics.size) {
            listState.animateScrollToItem(index = activeIndex, scrollOffset = 0)
        }
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val progress = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onRotaryScrollEvent { event ->
                manualActive = true
                manualScrollUntilMs = System.currentTimeMillis() + 3000L
                scope.launch {
                    listState.scrollBy(event.verticalScrollPixels)
                    delay(3050L)
                    if (System.currentTimeMillis() >= manualScrollUntilMs && !listState.isScrollInProgress) {
                        manualActive = false
                        if (activeIndex >= 0 && activeIndex < lyrics.size) {
                            listState.animateScrollToItem(index = activeIndex, scrollOffset = 0)
                        }
                    }
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        FluidCoverBackground(
            primary = primaryColor.copy(alpha = 0.65f),
            secondary = secondaryColor.copy(alpha = 0.55f),
            tertiary = tertiaryColor.copy(alpha = 0.50f),
            isPlaying = isPlaying,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x9E000000)),
        )

        val verticalSpacer = maxHeight * 0.42f
        val horizontalSafePadding = maxWidth * 0.14f

        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            val inset = 5.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                color = Color(0x33FFFFFF),
                startAngle = -60f,
                sweepAngle = 300f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            if (progress > 0f) {
                drawArc(
                    color = primaryColor,
                    startAngle = -60f,
                    sweepAngle = 300f * progress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        if (lyricsLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onExitLyrics,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QishuiLoadingRing(size = 24.dp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "同步逐字歌词...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else if (lyrics.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onExitLyrics() },
                            onDoubleTap = {
                                onTogglePlayPause()
                                actionHint = if (isPlaying) "已暂停" else "继续播放"
                            },
                        )
                    }
                    .padding(horizontal = horizontalSafePadding),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "纯音乐，请欣赏",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "单击返回 · 双击播停",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = verticalSpacer,
                    bottom = verticalSpacer,
                    start = horizontalSafePadding,
                    end = horizontalSafePadding,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(
                    items = lyrics,
                    key = { idx, item -> "${item.timeMs}_$idx" },
                ) { index, line ->
                    val isCurrent = index == activeIndex
                    val distance = kotlin.math.abs(index - activeIndex)
                    val dimAlpha = when {
                        isCurrent -> 1f
                        distance == 1 -> 0.46f
                        else -> 0.22f
                    }

                    val targetScale by animateFloatAsState(
                        targetValue = if (isCurrent) 1.07f else 0.96f,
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
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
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
                                        onTap = { onExitLyrics() },
                                        onDoubleTap = {
                                            onTogglePlayPause()
                                            actionHint = if (isPlaying) "已暂停" else "继续播放"
                                        },
                                    )
                                }
                                .padding(vertical = 7.dp),
                        )
                    } else {
                        Text(
                            text = line.text,
                            color = Color.White.copy(alpha = dimAlpha),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Normal,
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
                                            manualActive = false
                                            onSeekTo(line.timeMs)
                                        },
                                        onDoubleTap = {
                                            onTogglePlayPause()
                                            actionHint = if (isPlaying) "已暂停" else "继续播放"
                                        },
                                    )
                                }
                                .padding(vertical = 5.dp),
                        )
                    }
                }
            }
        }

        // 顶部 23% 柔黑渐变遮罩
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(maxHeight * 0.23f)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black, Color(0xCC000000), Color.Transparent),
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onExitLyrics,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Text(
                text = actionHint.ifBlank { trackName },
                color = if (actionHint.isNotBlank()) primaryColor else Color.White.copy(alpha = 0.65f),
                fontSize = 10.sp,
                fontWeight = if (actionHint.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 8.dp, start = 36.dp, end = 36.dp),
            )
        }

        // 底部 20% 柔黑渐变遮罩
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(maxHeight * 0.20f)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xCC000000), Color.Black),
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onExitLyrics,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            Text(
                text = if (manualActive) "表圈翻词 · 单击跳播 · 双击播停" else "双击播停 · 轻触返回",
                color = primaryColor.copy(alpha = 0.78f),
                fontSize = 9.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}
