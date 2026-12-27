package com.qishui.watch.ui

import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.PlaybackState
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.formatDuration
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    var showLyrics by remember { mutableStateOf(false) }

    // 歌词态按实体返回键先退回主控态，不直接退出播放页
    BackHandler(enabled = showLyrics) {
        showLyrics = false
    }

    // 仅在屏幕点亮且停留在播放页时按 200ms 同步进度，息屏自动挂起零耗电
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, state.isPlaying, state.currentIndex) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                PlaybackManager.syncPosition()
                delay(if (state.isPlaying) 200L else 600L)
            }
        }
    }

    ScreenScaffold {
        AnimatedContent(
            targetState = showLyrics,
            transitionSpec = {
                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(150))
            },
            label = "player_lyrics_switch",
        ) { lyricsMode ->
            if (lyricsMode) {
                FullscreenLyricsView(
                    trackName = state.currentTrack?.name ?: "汽水手表",
                    lyrics = state.lyrics,
                    lyricsLoading = state.lyricsLoading,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    onSeekTo = { ms -> PlaybackManager.seekTo(ms) },
                    onExitLyrics = { showLyrics = false },
                )
            } else {
                MainPlayerControlView(
                    state = state,
                    onOpenLyrics = { showLyrics = true },
                    onBack = onBack,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MainPlayerControlView(
    state: PlaybackState,
    onOpenLyrics: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val track = state.currentTrack
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val activeLyricIndex = remember(state.lyrics, state.positionMs) {
        findActiveLyricIndex(state.lyrics, state.positionMs)
    }
    val currentLyricText = when {
        state.errorMsg.isNotBlank() -> state.errorMsg
        state.isPreparing -> "正在取流并本地解密..."
        state.audioInfo?.isPreview == true && activeLyricIndex < 0 -> "当前为试听片段 · 点此看词"
        activeLyricIndex >= 0 -> state.lyrics[activeLyricIndex].text
        state.lyricsLoading -> "正在加载歌词..."
        state.lyrics.isNotEmpty() -> state.lyrics.first().text
        else -> "♪ 暂无歌词 · 点此查看"
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        primaryContainer.copy(alpha = 0.55f),
                        Color(0xFF050809),
                        Color.Black,
                    ),
                )
            )
            .onRotaryScrollEvent { event ->
                rotaryAccum += event.verticalScrollPixels
                val threshold = 48f
                if (rotaryAccum >= threshold) {
                    rotaryAccum = 0f
                    audioManager?.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI,
                    )
                } else if (rotaryAccum <= -threshold) {
                    rotaryAccum = 0f
                    audioManager?.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI,
                    )
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        // 外圈细进度环
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 3.dp.toPx()
            val inset = strokePx
            drawArc(
                color = surfaceHigh.copy(alpha = 0.55f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(width = strokePx),
            )
            if (progress > 0f) {
                drawArc(
                    color = primaryColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 26.dp, bottom = 14.dp, start = 18.dp, end = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // 顶部：歌名（跑马灯）+ 歌手 + 音质/试听徽标
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            ) {
                Text(
                    text = track?.name ?: "未选择曲目",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = track?.artist?.ifBlank { "未知歌手" } ?: "请从歌单点歌",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    state.audioInfo?.let { info ->
                        AccentBadge(
                            label = info.qualityBadgeLabel(),
                            containerColor = if (info.isPreview) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            contentColor = if (info.isPreview) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
            }

            // 中部：上一首 / 播放暂停 / 下一首 核心控制区
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(surfaceHigh.copy(alpha = 0.85f))
                        .clickable { PlaybackManager.skipPrevious() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "⏮",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(primaryColor)
                        .clickable {
                            if (state.errorMsg.isNotBlank()) {
                                PlaybackManager.retryCurrent()
                            } else {
                                PlaybackManager.togglePlayPause()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.isPreparing || state.isBuffering) {
                        QishuiLoadingRing(size = 26.dp, strokeWidth = 3.dp)
                    } else {
                        Text(
                            text = when {
                                state.errorMsg.isNotBlank() -> "↻"
                                state.isPlaying -> "❚❚"
                                else -> "▶"
                            },
                            color = onPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(surfaceHigh.copy(alpha = 0.85f))
                        .clickable { PlaybackManager.skipNext(autoAdvance = false) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "⏭",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // 底部：单行实时歌词条（点击秒切全屏歌词态）+ 模式与进度时间
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x44162226))
                        .clickable { onOpenLyrics() }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = currentLyricText,
                        color = if (state.errorMsg.isNotBlank()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Color.White.copy(alpha = 0.92f)
                        },
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(5.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(surfaceHigh.copy(alpha = 0.7f))
                            .clickable { PlaybackManager.cyclePlayMode() }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = state.playMode.label,
                            color = MaterialTheme.colorScheme.secondary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    val timeLabel = "${formatDuration(state.positionMs).ifBlank { "0:00" }} / ${formatDuration(state.durationMs).ifBlank { "--:--" }}"
                    Text(
                        text = timeLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 9.sp,
                    )

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(surfaceHigh.copy(alpha = 0.7f))
                            .clickable { onBack() }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "列表",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 9.sp,
                        )
                    }
                }
            }
        }
    }
}
