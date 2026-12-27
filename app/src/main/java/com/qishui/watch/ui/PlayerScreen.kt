package com.qishui.watch.ui

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.player.PlayMode
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.PlaybackState
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.FluidCoverBackground
import com.qishui.watch.ui.components.VectorDecoderIcon
import com.qishui.watch.ui.components.VectorDiscIcon
import com.qishui.watch.ui.components.VectorHeartIcon
import com.qishui.watch.ui.components.VectorLoopIcon
import com.qishui.watch.ui.components.VectorMoreDotsIcon
import com.qishui.watch.ui.components.VectorNextOutlineIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorPrevOutlineIcon
import com.qishui.watch.ui.components.VectorRadioIcon
import com.qishui.watch.ui.components.VectorVerifiedBadgeIcon
import com.qishui.watch.ui.components.VectorVolumeIcon
import com.qishui.watch.ui.components.VectorWatchDeviceIcon
import com.qishui.watch.ui.components.WearRipplePetalPlayButton
import com.qishui.watch.ui.theme.DynamicColorExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class QuickQualityChoice(val key: String, val label: String)

private val QUICK_QUALITY_CHOICES = listOf(
    QuickQualityChoice("high", "极高 HQ"),
    QuickQualityChoice("standard", "标准省流"),
    QuickQualityChoice("lossless", "无损 FLAC"),
)

@Composable
fun PlayerScreen(
    fluidPalette: List<Color>,
    qualityKey: String,
    signerModeKey: String,
    onQualityChanged: (String) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenRoamingScenes: () -> Unit,
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 4 })
    val scope = rememberCoroutineScope()

    // 非主控页按实体返回键先优雅滑回主控页（第 1 页），主控页按返回键退回底层歌单（保留原滚动位置）
    BackHandler(enabled = pagerState.currentPage != 1) {
        scope.launch {
            pagerState.animateScrollToPage(1)
        }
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

    val primaryColor = MaterialTheme.colorScheme.primary
    val effectivePalette = remember(fluidPalette, primaryColor) {
        if (fluidPalette.size >= 6) fluidPalette else DynamicColorExtractor.buildSixColorsFromSeed(primaryColor)
    }

    // 强制不透明纯黑底层 + 拦截触摸，彻底杜绝任何透底叠字
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {},
    ) {
        // 全局 4 页共用 WearRipple 6 色液态域名扭曲 AGSL 流体背景（切歌带水墨波浪冲刷）
        FluidCoverBackground(
            palette = effectivePalette,
            transitionKey = state.currentTrack?.id.orEmpty(),
            transitionDirection = state.lastSkipDirection,
            isPlaying = state.isPlaying,
            brightness = if (pagerState.currentPage == 0) 0.25f else 0.80f,
        )

        ScreenScaffold {
            Box(modifier = Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (page) {
                        0 -> WearRippleVolumePage(
                            isPageActive = pagerState.currentPage == 0,
                        )
                        1 -> WearRippleMainControlPage(
                            state = state,
                            isPageActive = pagerState.currentPage == 1,
                            onOpenQueue = {
                                if (state.queue.isNotEmpty()) onOpenQueue() else onBack()
                            },
                            onOpenRoamingScenes = onOpenRoamingScenes,
                        )
                        2 -> WearRippleLyricsPage(
                            lyrics = state.lyrics,
                            lyricsLoading = state.lyricsLoading,
                            isPlaying = state.isPlaying,
                            isPageActive = pagerState.currentPage == 2,
                            positionMs = state.positionMs,
                            onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                            onSeekTo = { ms -> PlaybackManager.seekTo(ms) },
                        )
                        else -> WearRippleSongInfoPage(
                            state = state,
                            qualityKey = qualityKey,
                            signerModeKey = signerModeKey,
                            onQualityChanged = onQualityChanged,
                        )
                    }
                }

                // 顶部极简 4 页指示微点（不占空间、一眼辨识可左右滑动）
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (idx in 0 until 4) {
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .size(width = if (active) 10.dp else 4.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.28f)
                                ),
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// 第 1 页（默认主屏）：WearRipple 极简花瓣波浪主控页
// ============================================================
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WearRippleMainControlPage(
    state: PlaybackState,
    isPageActive: Boolean,
    onOpenQueue: () -> Unit,
    onOpenRoamingScenes: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }
    var transientToast by remember { mutableStateOf("") }

    val likedIds by LikedTrackStore.likedIds.collectAsState()
    val track = state.currentTrack
    val isLiked = track != null && track.id in likedIds
    val heartScale = remember { Animatable(1f) }

    LaunchedEffect(isPageActive) {
        if (isPageActive) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(transientToast) {
        if (transientToast.isNotBlank()) {
            delay(1500L)
            transientToast = ""
        }
    }

    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val pillBg = Color(0x42D4E2F2)
    val iconTint = Color(0xFFE6EFF8)

    val subtitleLine = when {
        transientToast.isNotBlank() -> transientToast
        state.errorMsg.isNotBlank() -> state.errorMsg
        state.roamingFetching && track == null -> "正在挑选漫游曲目..."
        state.isPreparing -> "正在极速起播..."
        state.isBuffering -> "正在缓冲..."
        else -> track?.artist?.ifBlank { "未知歌手" } ?: state.roamingScene.text
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                rotaryAccum += event.verticalScrollPixels
                val threshold = 44f
                if (rotaryAccum >= threshold) {
                    rotaryAccum = 0f
                    audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                    val maxV = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                    val curV = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                    transientToast = "音量 ${(curV * 100 / maxV)}%"
                } else if (rotaryAccum <= -threshold) {
                    rotaryAccum = 0f
                    audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                    val maxV = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                    val curV = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                    transientToast = "音量 ${(curV * 100 / maxV)}%"
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable()
            .padding(top = 24.dp, bottom = 14.dp, start = 6.dp, end = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 顶部：居中歌名跑马灯（带左右渐隐边缘）+ 歌手 / 状态轻提示
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Text(
                text = track?.name ?: if (state.isRoaming) "私人漫游" else "未选择曲目",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.00f to Color.Transparent,
                                0.08f to Color.Black,
                                0.92f to Color.Black,
                                1.00f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .basicMarquee(iterations = Int.MAX_VALUE),
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = subtitleLine,
                color = when {
                    state.errorMsg.isNotBlank() -> MaterialTheme.colorScheme.error
                    transientToast.isNotBlank() -> primaryColor
                    else -> Color(0xB8E0EAF4)
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }

        // 中部：左切歌大胶囊 — 10 瓣花瓣主按钮 + 贴身波浪进度环 — 右切歌大胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 50.dp, height = 42.dp)
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .clickable { PlaybackManager.skipPrevious() },
                contentAlignment = Alignment.Center,
            ) {
                VectorPrevOutlineIcon(color = iconTint, size = 18.dp)
            }

            Spacer(modifier = Modifier.width(6.dp))

            WearRipplePetalPlayButton(
                isPlaying = state.isPlaying,
                isLoading = state.isPreparing || state.isBuffering || (state.roamingFetching && track == null),
                progress = progress,
                buttonColor = primaryColor,
                iconColor = onPrimary,
                ringColor = primaryColor,
                onClick = {
                    if (state.errorMsg.isNotBlank()) {
                        PlaybackManager.retryCurrent()
                    } else {
                        PlaybackManager.togglePlayPause()
                    }
                },
                size = 94.dp,
            )

            Spacer(modifier = Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .size(width = 50.dp, height = 42.dp)
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .clickable { PlaybackManager.skipNext(autoAdvance = false) },
                contentAlignment = Alignment.Center,
            ) {
                VectorNextOutlineIcon(color = iconTint, size = 18.dp)
            }
        }

        // 底部：3 颗圆润大按钮（红心同步 / 循环或漫游场景 / 队列更多）
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 1. ♥ 红心收藏（珊瑚红弹簧心跳 + 云端同步）
            Box(
                modifier = Modifier
                    .size(width = 42.dp, height = 36.dp)
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .graphicsLayer {
                        scaleX = heartScale.value
                        scaleY = heartScale.value
                    }
                    .clickable {
                        val currentTrack = track ?: return@clickable
                        LikedTrackStore.toggleLike(currentTrack) { msg ->
                            transientToast = msg
                        }
                        scope.launch {
                            heartScale.snapTo(0.82f)
                            heartScale.animateTo(
                                targetValue = 1.24f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessHigh,
                                ),
                            )
                            heartScale.animateTo(
                                targetValue = 1.0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                VectorHeartIcon(
                    color = if (isLiked) Color(0xFFFF5B79) else iconTint,
                    filled = isLiked,
                    size = 18.dp,
                )
            }

            // 2. 循环模式（普通队列）或 切换场景（漫游电台）
            Box(
                modifier = Modifier
                    .size(width = 42.dp, height = 36.dp)
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .clickable {
                        if (state.isRoaming) {
                            onOpenRoamingScenes()
                        } else {
                            PlaybackManager.cyclePlayMode()
                            transientToast = PlaybackManager.state.value.playMode.label
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (state.isRoaming) {
                    VectorRadioIcon(color = primaryColor, size = 18.dp)
                } else {
                    VectorLoopIcon(
                        color = if (state.playMode == PlayMode.LIST_LOOP) iconTint else primaryColor,
                        isSingle = state.playMode == PlayMode.SINGLE_LOOP,
                        isShuffle = state.playMode == PlayMode.SHUFFLE,
                        size = 18.dp,
                    )
                }
            }

            // 3. 队列与更多（...）
            Box(
                modifier = Modifier
                    .size(width = 42.dp, height = 36.dp)
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .clickable(onClick = onOpenQueue),
                contentAlignment = Alignment.Center,
            ) {
                VectorMoreDotsIcon(color = iconTint, size = 18.dp)
            }
        }
    }
}

// ============================================================
// 第 0 页（向右滑）：WearRipple 音量与输出设备页（121615_ripple.png）
// ============================================================
@Composable
private fun WearRippleVolumePage(
    isPageActive: Boolean,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }

    var volumeRatio by remember { mutableFloatStateOf(0.5f) }
    var deviceLabel by remember { mutableStateOf("手表扬声器") }
    var isBluetooth by remember { mutableStateOf(false) }

    fun refreshAudioStatus() {
        val am = audioManager ?: return
        val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curV = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        volumeRatio = (curV.toFloat() / maxV.toFloat()).coerceIn(0f, 1f)

        val devices = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()
        val bt = devices.firstOrNull { d ->
            d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                d.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
        if (bt != null) {
            isBluetooth = true
            deviceLabel = bt.productName?.toString()?.takeIf { it.isNotBlank() } ?: "蓝牙音频设备"
        } else {
            isBluetooth = false
            deviceLabel = "手表扬声器"
        }
    }

    fun adjustVolume(direction: Int) {
        val am = audioManager ?: return
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        refreshAudioStatus()
    }

    LaunchedEffect(isPageActive) {
        if (isPageActive) {
            refreshAudioStatus()
            runCatching { focusRequester.requestFocus() }
        }
    }

    val animatedVol by animateFloatAsState(
        targetValue = volumeRatio,
        animationSpec = tween(140),
        label = "left_vol_arc",
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val btnBg = Color(0xFF1F242C)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                rotaryAccum += event.verticalScrollPixels
                val threshold = 40f
                if (rotaryAccum >= threshold) {
                    rotaryAccum = 0f
                    adjustVolume(AudioManager.ADJUST_RAISE)
                } else if (rotaryAccum <= -threshold) {
                    rotaryAccum = 0f
                    adjustVolume(AudioManager.ADJUST_LOWER)
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
    ) {
        // 左侧圆弧音量轨道（对标 121615_ripple.png）
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 4.5.dp.toPx()
            val inset = 9.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            // 左侧 145° ~ 215°（跨度 70°），从下往上增长
            drawArc(
                color = Color(0x30FFFFFF),
                startAngle = 145f,
                sweepAngle = 70f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            val sweep = 70f * animatedVol
            if (sweep > 0.5f) {
                drawArc(
                    color = primaryColor,
                    startAngle = 145f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 22.dp, horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // 顶部大圆角「音量 +」钮
            Box(
                modifier = Modifier
                    .size(width = 58.dp, height = 42.dp)
                    .clip(RoundedCornerShape(50))
                    .background(btnBg)
                    .clickable { adjustVolume(AudioManager.ADJUST_RAISE) },
                contentAlignment = Alignment.Center,
            ) {
                VectorVolumeIcon(color = Color(0xFFD6E2F0), loud = true, size = 20.dp)
            }

            // 中间宽输出设备胶囊（手表扬声器 / 蓝牙耳机名）
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(50))
                    .background(primaryColor.copy(alpha = 0.88f))
                    .clickable { refreshAudioStatus() }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                VectorWatchDeviceIcon(color = onPrimary, isBluetooth = isBluetooth, size = 22.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = deviceLabel,
                    color = onPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 底部大圆角「音量 -」钮
            Box(
                modifier = Modifier
                    .size(width = 58.dp, height = 42.dp)
                    .clip(RoundedCornerShape(50))
                    .background(btnBg)
                    .clickable { adjustVolume(AudioManager.ADJUST_LOWER) },
                contentAlignment = Alignment.Center,
            ) {
                VectorVolumeIcon(color = Color(0xFFAAB6C4), loud = false, size = 20.dp)
            }
        }
    }
}

// ============================================================
// 第 3 页（继续左滑）：WearRipple 歌曲信息与音质链路页（121602_ripple.png）
// ============================================================
@Composable
private fun WearRippleSongInfoPage(
    state: PlaybackState,
    qualityKey: String,
    signerModeKey: String,
    onQualityChanged: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val track = state.currentTrack
    val info = state.audioInfo
    val primaryColor = MaterialTheme.colorScheme.primary

    val sampleRateHz = state.realSampleRateHz.takeIf { it > 0 } ?: 44_100
    val sampleRateLabel = if (sampleRateHz % 1000 == 0) {
        "${sampleRateHz / 1000}"
    } else {
        "%.1f".format(sampleRateHz / 1000.0)
    }

    val realKbps = if (state.realBitrateBps > 0) state.realBitrateBps / 1000 else 0
    val infoKbps = info?.bitrateKbps() ?: 0
    val displayKbps = realKbps.takeIf { it > 0 } ?: infoKbps.takeIf { it > 0 } ?: 320

    val qualityTier = info?.qualityTier(sampleRateHz) ?: "HQ"
    val decoderText = state.audioDecoderLabel.ifBlank {
        when (info?.format?.lowercase()) {
            "flac" -> "c2.android.flac.decoder（软件解码）"
            "mp3" -> "c2.android.mp3.decoder（软件解码）"
            else -> "c2.android.aac.decoder（软件解码）"
        }
    }
    val currentQualityLabel = QUICK_QUALITY_CHOICES.firstOrNull { it.key == qualityKey }?.label ?: "极高 HQ"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp, bottom = 16.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "歌曲信息",
            color = Color(0xFFD6E2F0),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )

        // 认证音质徽标（对标 121602_ripple.png）
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(
                    if (info?.isPreview == true) MaterialTheme.colorScheme.errorContainer
                    else primaryColor.copy(alpha = 0.22f)
                )
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            VectorVerifiedBadgeIcon(
                color = if (info?.isPreview == true) MaterialTheme.colorScheme.error else primaryColor,
                size = 14.dp,
            )
            Text(
                text = qualityTier,
                color = if (info?.isPreview == true) MaterialTheme.colorScheme.error else primaryColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }

        // 精确对标 WearRipple 采样率 / 码率双胶囊（RoundedCornerShape(50), 0.15f, 8.dp, 10.sp）
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(primaryColor.copy(alpha = 0.15f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "采样率 $sampleRateLabel kHz",
                    color = Color(0xFFDCE7F3),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(primaryColor.copy(alpha = 0.15f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "码率 $displayKbps kbps",
                    color = Color(0xFFDCE7F3),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }

        // 解码器、专辑、歌手三行信息
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                VectorDecoderIcon(color = Color(0xFFAAB8C8), size = 13.dp)
                Text(
                    text = decoderText,
                    color = Color(0xFFD4E0EC),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                VectorDiscIcon(color = Color(0xFFAAB8C8), size = 12.dp)
                Text(
                    text = track?.album?.ifBlank { track.name } ?: "未知专辑",
                    color = Color(0xFFBDCAD8),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                VectorPersonIcon(color = Color(0xFFAAB8C8), size = 12.dp)
                Text(
                    text = track?.artist?.ifBlank { "未知歌手" } ?: "未知歌手",
                    color = Color(0xFFBDCAD8),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 底部快捷切换默认音质与 5 档 EQ
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x40FFFFFF))
                    .clickable {
                        val idx = QUICK_QUALITY_CHOICES.indexOfFirst { it.key == qualityKey }.coerceAtLeast(0)
                        val next = QUICK_QUALITY_CHOICES[(idx + 1) % QUICK_QUALITY_CHOICES.size].key
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                NativeBridge.setPreferences(next, signerModeKey)
                            }
                            onQualityChanged(next)
                        }
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = currentQualityLabel,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x40FFFFFF))
                    .clickable { PlaybackManager.cycleEqPreset() }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "EQ: ${state.eqPreset.shortLabel}",
                    color = primaryColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
