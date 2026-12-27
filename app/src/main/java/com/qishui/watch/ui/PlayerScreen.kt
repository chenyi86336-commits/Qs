package com.qishui.watch.ui

import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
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
import com.qishui.watch.player.EqPreset
import com.qishui.watch.player.PlayMode
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.PlaybackState
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.FluidCoverBackground
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.RhythmVisualizerBar
import com.qishui.watch.ui.components.VectorEqIcon
import com.qishui.watch.ui.components.VectorLoopIcon
import com.qishui.watch.ui.components.VectorLyricsIcon
import com.qishui.watch.ui.components.VectorNextIcon
import com.qishui.watch.ui.components.VectorPauseIcon
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.VectorPrevIcon
import com.qishui.watch.ui.components.VectorQueueIcon
import com.qishui.watch.ui.components.formatMillis
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(
    onOpenQueue: () -> Unit,
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    var showLyrics by remember { mutableStateOf(false) }

    BackHandler(enabled = showLyrics) {
        showLyrics = false
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, state.isPlaying, state.currentIndex) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                PlaybackManager.syncPosition()
                delay(if (state.isPlaying) 120L else 500L)
            }
        }
    }

    ScreenScaffold {
        AnimatedContent(
            targetState = showLyrics,
            transitionSpec = {
                fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
            },
            label = "player_lyrics_switch",
        ) { lyricsMode ->
            if (lyricsMode) {
                FullscreenLyricsView(
                    trackName = state.currentTrack?.name ?: "汽水手表",
                    lyrics = state.lyrics,
                    lyricsLoading = state.lyricsLoading,
                    isPlaying = state.isPlaying,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                    onSeekTo = { ms -> PlaybackManager.seekTo(ms) },
                    onExitLyrics = { showLyrics = false },
                )
            } else {
                OpenRippleFlagshipPlayerView(
                    state = state,
                    onOpenLyrics = { showLyrics = true },
                    onOpenQueue = onOpenQueue,
                    onBack = onBack,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OpenRippleFlagshipPlayerView(
    state: PlaybackState,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }
    var transientToast by remember { mutableStateOf("") }

    // 双视觉态：true = 带圆角专辑封面质感态（默认）；false = 极简大按钮盲操态
    var showCoverHero by remember { mutableStateOf(true) }

    // 自绘右侧弧形音量 HUD（替代遮挡画面的系统原生音量框）
    var volumeRatio by remember { mutableFloatStateOf(0.5f) }
    var volumeHudTick by remember { mutableIntStateOf(0) }
    var showVolumeHud by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
        audioManager?.let { am ->
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            volumeRatio = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(transientToast) {
        if (transientToast.isNotBlank()) {
            delay(1500L)
            transientToast = ""
        }
    }

    LaunchedEffect(volumeHudTick) {
        if (volumeHudTick > 0) {
            showVolumeHud = true
            delay(1600L)
            showVolumeHud = false
        }
    }

    val track = state.currentTrack
    val coverBitmap = rememberCoverBitmap(track?.cover.orEmpty(), maxSizePx = 160)
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val activeLyricIndex = remember(state.lyrics, state.positionMs) {
        findActiveLyricIndex(state.lyrics, state.positionMs)
    }
    val liveSubtitle = when {
        transientToast.isNotBlank() -> transientToast
        state.errorMsg.isNotBlank() -> state.errorMsg
        state.isPreparing -> "正在流式解密起播..."
        state.isBuffering -> "正在缓冲音频..."
        activeLyricIndex >= 0 -> state.lyrics[activeLyricIndex].text
        state.lyricsLoading -> "同步逐字歌词..."
        state.lyrics.isNotEmpty() -> state.lyrics.first().text
        else -> "轻触查看逐字流光歌词"
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    // OpenRipple 形态可变播放主按钮（播放圆角柔方 / 暂停正圆）
    val playBtnSize = if (showCoverHero) 48.dp else 58.dp
    val playBtnCorner by animateDpAsState(
        targetValue = if (state.isPlaying) {
            if (showCoverHero) 14.dp else 18.dp
        } else {
            playBtnSize / 2
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "morph_play_corner",
    )

    val coverScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1.0f else 0.90f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "cover_breath_scale",
    )

    val animatedVolRatio by animateFloatAsState(
        targetValue = volumeRatio,
        animationSpec = tween(durationMillis = 120),
        label = "vol_arc",
    )

    // 音质 + 音频链路精简徽标
    val audioChainBadge = state.audioInfo?.let { info ->
        when {
            info.isPreview -> "试听"
            info.isLossless -> "FLAC·Float"
            state.eqPreset == EqPreset.FLAT -> "${info.qualityBadgeLabel()}·Offload"
            else -> "${info.qualityBadgeLabel()}·${state.eqPreset.shortLabel}"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                rotaryAccum += event.verticalScrollPixels
                val threshold = 42f
                if (rotaryAccum >= threshold) {
                    rotaryAccum = 0f
                    audioManager?.let { am ->
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                        val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        volumeRatio = (am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxV).coerceIn(0f, 1f)
                        volumeHudTick += 1
                    }
                } else if (rotaryAccum <= -threshold) {
                    rotaryAccum = 0f
                    audioManager?.let { am ->
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                        val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        volumeRatio = (am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxV).coerceIn(0f, 1f)
                        volumeHudTick += 1
                    }
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        // 1. AGSL 实时流体封面动态背景 + 柔和氛围暗层
        FluidCoverBackground(
            primary = primaryColor,
            secondary = secondaryColor,
            tertiary = tertiaryColor,
            isPlaying = state.isPlaying,
        )

        // 2. 顶部开口的 300° 表圈进度弧（12 点留空给时钟）
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.8.dp.toPx()
            val inset = 5.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                color = Color(0x2EFFFFFF),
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

        // 3. 严格收拢在圆屏安全区内的旗舰播放布局
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 22.dp, bottom = 12.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // 顶段：带封面质感头（或纯净文字头）— 轻触封面切换展示模式
            if (showCoverHero) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .clickable { showCoverHero = false },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    // 高质感圆角专辑封面 + 主色柔光边框 + 呼吸缩放
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer {
                                scaleX = coverScale
                                scaleY = coverScale
                            }
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(primaryColor.copy(alpha = 0.35f), secondaryColor.copy(alpha = 0.25f)),
                                )
                            )
                            .border(1.dp, Color(0x45FFFFFF), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (coverBitmap != null) {
                            Image(
                                bitmap = coverBitmap.asImageBitmap(),
                                contentDescription = "专辑封面",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = "♪",
                                color = primaryColor,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track?.name ?: "未选择曲目",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = track?.artist?.ifBlank { "未知歌手" } ?: "请点歌",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            audioChainBadge?.let { badge ->
                                AccentBadge(
                                    label = badge,
                                    containerColor = if (state.audioInfo?.isPreview == true) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        Color(0x55000000)
                                    },
                                    contentColor = if (state.audioInfo?.isPreview == true) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        primaryColor
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .clickable { showCoverHero = true },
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
                            text = track?.artist?.ifBlank { "未知歌手" } ?: "请点歌",
                            color = Color.White.copy(alpha = 0.74f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        audioChainBadge?.let { badge ->
                            AccentBadge(
                                label = badge,
                                containerColor = Color(0x55000000),
                                contentColor = primaryColor,
                            )
                        }
                    }
                }
            }

            // 中段：液态玻璃切歌键 + 形态可变 M3 播放主按钮
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0x28FFFFFF))
                        .border(0.8.dp, Color(0x30FFFFFF), CircleShape)
                        .clickable { PlaybackManager.skipPrevious() },
                    contentAlignment = Alignment.Center,
                ) {
                    VectorPrevIcon(color = Color.White, size = 16.dp)
                }

                Box(
                    modifier = Modifier
                        .size(playBtnSize)
                        .clip(RoundedCornerShape(playBtnCorner))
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
                        QishuiLoadingRing(
                            size = 24.dp,
                            strokeWidth = 2.8.dp,
                            color = onPrimary,
                            trackColor = onPrimary.copy(alpha = 0.24f),
                        )
                    } else if (state.errorMsg.isNotBlank()) {
                        Text(
                            text = "重试",
                            color = onPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    } else if (state.isPlaying) {
                        VectorPauseIcon(color = onPrimary, size = 22.dp)
                    } else {
                        VectorPlayIcon(color = onPrimary, size = 22.dp)
                    }
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0x28FFFFFF))
                        .border(0.8.dp, Color(0x30FFFFFF), CircleShape)
                        .clickable { PlaybackManager.skipNext(autoAdvance = false) },
                    contentAlignment = Alignment.Center,
                ) {
                    VectorNextIcon(color = Color.White, size = 16.dp)
                }
            }

            // 下段：16 柱极细律动频谱 + 单行实时歌词 + 精准时间 + 零裁切液态玻璃底栏
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                RhythmVisualizerBar(
                    isPlaying = state.isPlaying && !state.isPreparing,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    modifier = Modifier
                        .fillMaxWidth(0.54f)
                        .height(10.dp),
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = liveSubtitle,
                    color = when {
                        transientToast.isNotBlank() -> primaryColor
                        state.errorMsg.isNotBlank() -> MaterialTheme.colorScheme.error
                        else -> Color.White.copy(alpha = 0.92f)
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .clickable { onOpenLyrics() },
                )

                Text(
                    text = "${formatMillis(state.positionMs)} / ${if (state.durationMs > 0L) formatMillis(state.durationMs) else "--:--"}",
                    color = Color.White.copy(alpha = 0.56f),
                    fontSize = 9.sp,
                    maxLines = 1,
                )

                Spacer(modifier = Modifier.height(4.dp))

                // 严格收拢在 70% 宽度内的液态玻璃底栏，480x480 圆屏零切角
                Row(
                    modifier = Modifier
                        .fillMaxWidth(0.70f)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x66121A1D))
                        .border(0.8.dp, Color(0x34FFFFFF), RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .clickable {
                                PlaybackManager.cyclePlayMode()
                                transientToast = "模式: ${PlaybackManager.state.value.playMode.label}"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        VectorLoopIcon(
                            color = if (state.playMode == PlayMode.LIST_LOOP) Color.White.copy(alpha = 0.85f) else primaryColor,
                            isSingle = state.playMode == PlayMode.SINGLE_LOOP,
                            isShuffle = state.playMode == PlayMode.SHUFFLE,
                            size = 14.dp,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .clickable {
                                PlaybackManager.cycleEqPreset()
                                transientToast = "音效: ${PlaybackManager.state.value.eqPreset.label}"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        VectorEqIcon(
                            color = if (state.eqPreset == EqPreset.FLAT) Color.White.copy(alpha = 0.85f) else primaryColor,
                            size = 14.dp,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .clickable { onOpenLyrics() },
                        contentAlignment = Alignment.Center,
                    ) {
                        VectorLyricsIcon(
                            color = if (state.lyrics.isNotEmpty()) primaryColor else Color.White.copy(alpha = 0.85f),
                            size = 14.dp,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (state.queue.isNotEmpty()) {
                                    onOpenQueue()
                                } else {
                                    onBack()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        VectorQueueIcon(color = Color.White.copy(alpha = 0.85f), size = 14.dp)
                    }
                }
            }
        }

        // 4. 自绘右侧弧形液态玻璃音量条（转表圈浮现，松手 1.6 秒淡出，告别丑陋系统弹窗）
        AnimatedVisibility(
            visible = showVolumeHud,
            enter = fadeIn(animationSpec = tween(140)),
            exit = fadeOut(animationSpec = tween(260)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 4.5.dp.toPx()
                    val inset = 12.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                    // 右侧 -40° ~ +40°（总跨度 80°），从下向上增长
                    drawArc(
                        color = Color(0x55000000),
                        startAngle = -40f,
                        sweepAngle = 80f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx + 3.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = Color(0x45FFFFFF),
                        startAngle = -40f,
                        sweepAngle = 80f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                    val sweep = 80f * animatedVolRatio
                    if (sweep > 0.5f) {
                        drawArc(
                            color = primaryColor,
                            startAngle = 40f - sweep,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 22.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xAA0A1012))
                        .border(0.7.dp, primaryColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${(animatedVolRatio * 100).toInt()}%",
                        color = primaryColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
