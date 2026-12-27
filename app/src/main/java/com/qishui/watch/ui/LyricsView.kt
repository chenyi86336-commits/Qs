package com.qishui.watch.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
        if (lines[mid].timeMs <= positionMs + 180L) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

@Composable
fun FullscreenLyricsView(
    trackName: String,
    lyrics: List<LyricLine>,
    lyricsLoading: Boolean,
    positionMs: Long,
    durationMs: Long,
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

    // 监听手动拖拽状态，松手后保留 3 秒自由浏览，随后自动丝滑回弹至当前句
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

    // 正常播放时自动将当前高亮歌词锚定在圆屏正中赤道线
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
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh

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
        val verticalSpacer = maxHeight * 0.42f
        val horizontalSafePadding = maxWidth * 0.14f

        // 外圈极细进度环
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            val inset = strokePx
            drawArc(
                color = trackColor.copy(alpha = 0.45f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(width = strokePx),
            )
            if (progress > 0f) {
                drawArc(
                    color = primaryColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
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
                        text = "加载歌词中...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else if (lyrics.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onExitLyrics,
                    )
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
                        text = "轻触返回控制页",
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
                    val textColor by animateColorAsState(
                        targetValue = if (isCurrent) Color.White else Color(0x66DCE8E4),
                        animationSpec = tween(220),
                        label = "lyric_color",
                    )

                    Text(
                        text = line.text,
                        color = textColor,
                        fontSize = if (isCurrent) 16.sp else 12.sp,
                        lineHeight = if (isCurrent) 21.sp else 17.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                // 点击当前句返回主控态；点击其他句直接跳播到该句时间戳
                                if (isCurrent) {
                                    onExitLyrics()
                                } else {
                                    manualActive = false
                                    onSeekTo(line.timeMs)
                                }
                            }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }

        // 顶部 20% 纯黑渐变遮罩（防止歌词滑入圆屏上边缘被硬切，点击顶部可退出歌词态）
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(maxHeight * 0.22f)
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
                text = trackName,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                fontSize = 10.sp,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 8.dp, start = 34.dp, end = 34.dp),
            )
        }

        // 底部 20% 纯黑渐变遮罩（点击底部也可快速切回播放控制页）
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
                text = if (manualActive) "表圈翻词 · 点击跳播" else "点此处返回控制",
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                fontSize = 9.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}
