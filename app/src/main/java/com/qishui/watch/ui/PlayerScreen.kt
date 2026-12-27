package com.qishui.watch.ui

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.AudioFxController
import com.qishui.watch.player.PlayMode
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.PlaybackState
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.FluidCoverBackground
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorCheckIcon
import com.qishui.watch.ui.components.VectorDecoderIcon
import com.qishui.watch.ui.components.VectorDiscIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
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
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearRipplePetalPlayButton
import com.qishui.watch.ui.components.formatMillis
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

    BackHandler(enabled = true) {
        onBack()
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

    WatchSwipeDismissContainer(
        edgeOnly = true,
        allowPullDown = pagerState.currentPage != 2,
        topPullDownZoneDp = 44.dp,
        onDismiss = onBack,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            FluidCoverBackground(
                palette = effectivePalette,
                transitionKey = state.currentTrack?.id.orEmpty(),
                transitionDirection = state.lastSkipDirection,
                isPlaying = state.isPlaying,
                brightness = when (pagerState.currentPage) {
                    0 -> 0.34f
                    2 -> 0.86f
                    else -> 0.90f
                },
            )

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

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (idx in 0 until 4) {
                    val active = pagerState.currentPage == idx
                    val dotWidth by animateDpAsState(
                        targetValue = if (active) 12.dp else 4.dp,
                        animationSpec = spring(dampingRatio = 0.75f, stiffness = 450f),
                        label = "pager_dot_w_$idx",
                    )
                    Box(
                        modifier = Modifier
                            .size(width = dotWidth, height = 3.5.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.28f)
                            ),
                    )
                }
            }
        }
    }
}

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
    var showTimeSubtitle by remember { mutableStateOf(false) }

    val likedIds by LikedTrackStore.likedIds.collectAsState()
    val track = state.currentTrack
    val isLiked = track != null && !track.isLxTrack() && track.id in likedIds

    val heartScale = remember { Animatable(1f) }
    val heartRipple = remember { Animatable(0f) }
    val prevNudgeX = remember { Animatable(0f) }
    val nextNudgeX = remember { Animatable(0f) }
    var loopSpinStep by remember { mutableIntStateOf(0) }
    val loopRotation by animateFloatAsState(
        targetValue = loopSpinStep * 180f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
        label = "loop_spin",
    )

    LaunchedEffect(isPageActive) {
        if (isPageActive) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(transientToast) {
        if (transientToast.isNotBlank()) {
            delay(1700L)
            transientToast = ""
        }
    }

    LaunchedEffect(showTimeSubtitle) {
        if (showTimeSubtitle) {
            delay(3200L)
            showTimeSubtitle = false
        }
    }

    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val iconTint = Color(0xFFF6FAFF)
    val shortSourceBadge = remember(state.audioInfo) {
        val info = state.audioInfo ?: return@remember ""
        val src = info.sourceLabel
        when {
            src.startsWith("落雪") -> src.removePrefix("落雪 · ").trim()
            src == "本地离线" -> "离线"
            info.isLossless -> "无损"
            else -> ""
        }
    }

    val hasError = state.errorMsg.isNotBlank() && transientToast.isBlank()
    val subtitleLine = when {
        transientToast.isNotBlank() -> transientToast
        state.errorMsg.isNotBlank() -> state.errorMsg
        state.roamingFetching && track == null -> "正在挑选漫游曲目..."
        state.isPreparing -> "正在验流起播..."
        state.isBuffering -> "正在缓冲..."
        showTimeSubtitle -> "${formatMillis(state.positionMs)} / ${if (state.durationMs > 0L) formatMillis(state.durationMs) else "--:--"}"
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
            .padding(top = 27.dp, bottom = 17.dp, start = 8.dp, end = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        AnimatedContent(
            targetState = track?.id.orEmpty() to (track?.name ?: if (state.isRoaming) "私人漫游" else "未选择曲目"),
            transitionSpec = {
                val dir = if (state.lastSkipDirection < -0.5f) -1 else 1
                (slideInHorizontally(tween(240)) { w -> dir * (w / 4) } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(180)) { w -> -dir * (w / 4) } + fadeOut(tween(150)))
            },
            label = "track_title_slide",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp),
        ) { (_, displayTitle) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = displayTitle,
                    color = Color.White,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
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
                Spacer(modifier = Modifier.height(2.dp))
                if (hasError) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x9E2B0D14))
                            .border(0.7.dp, Color(0x70FF6B7A), RoundedCornerShape(50))
                            .clickable { PlaybackManager.retryCurrent() }
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = subtitleLine,
                            color = Color(0xFFFFB2BC),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            showTimeSubtitle = !showTimeSubtitle
                        },
                    ) {
                        Text(
                            text = subtitleLine,
                            color = if (transientToast.isNotBlank() || showTimeSubtitle) Color.White else Color(0xCCFFFFFF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (shortSourceBadge.isNotBlank() && transientToast.isBlank() && !showTimeSubtitle) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0x2EFFFFFF))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = shortSourceBadge,
                                    color = Color(0xEEFFFFFF),
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TactileGlassButton(
                onClick = {
                    PlaybackManager.skipPrevious()
                    scope.launch {
                        prevNudgeX.snapTo(-6f)
                        prevNudgeX.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 500f))
                    }
                },
                shape = CircleShape,
                containerColor = Color(0x22FFFFFF),
                pressedColor = Color(0x45FFFFFF),
                borderColor = Color(0x1CFFFFFF),
                modifier = Modifier.size(44.dp),
            ) {
                Box(modifier = Modifier.graphicsLayer { translationX = prevNudgeX.value }) {
                    VectorPrevOutlineIcon(color = iconTint, size = 18.dp)
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            WearRipplePetalPlayButton(
                isPlaying = state.isPlaying,
                isLoading = state.isPreparing || state.isBuffering || (state.roamingFetching && track == null),
                progress = progress,
                buttonColor = primaryColor,
                iconColor = onPrimary,
                ringColor = Color.White,
                onClick = {
                    if (state.errorMsg.isNotBlank()) {
                        PlaybackManager.retryCurrent()
                    } else {
                        PlaybackManager.togglePlayPause()
                    }
                },
                size = 90.dp,
            )

            Spacer(modifier = Modifier.width(10.dp))

            TactileGlassButton(
                onClick = {
                    PlaybackManager.skipNext(autoAdvance = false)
                    scope.launch {
                        nextNudgeX.snapTo(6f)
                        nextNudgeX.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 500f))
                    }
                },
                shape = CircleShape,
                containerColor = Color(0x22FFFFFF),
                pressedColor = Color(0x45FFFFFF),
                borderColor = Color(0x1CFFFFFF),
                modifier = Modifier.size(44.dp),
            ) {
                Box(modifier = Modifier.graphicsLayer { translationX = nextNudgeX.value }) {
                    VectorNextOutlineIcon(color = iconTint, size = 18.dp)
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (heartRipple.value > 0.01f && heartRipple.value < 0.99f) {
                    Canvas(modifier = Modifier.size(44.dp)) {
                        val r = size.minDimension * (0.28f + 0.30f * heartRipple.value)
                        val alpha = (1f - heartRipple.value) * 0.65f
                        drawCircle(
                            color = Color(0xFFFF5B79).copy(alpha = alpha),
                            radius = r,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
                TactileGlassButton(
                    onClick = {
                        val currentTrack = track ?: return@TactileGlassButton
                        if (currentTrack.isLxTrack()) {
                            transientToast = "左滑至第3屏可离线保存"
                            return@TactileGlassButton
                        }
                        val willLike = !isLiked
                        LikedTrackStore.toggleLike(currentTrack) { msg ->
                            transientToast = msg
                        }
                        scope.launch {
                            heartScale.snapTo(0.78f)
                            heartScale.animateTo(1.26f, spring(dampingRatio = 0.50f, stiffness = 650f))
                            heartScale.animateTo(1.0f, spring(dampingRatio = 0.65f, stiffness = 450f))
                        }
                        if (willLike) {
                            scope.launch {
                                heartRipple.snapTo(0.05f)
                                heartRipple.animateTo(1f, tween(420))
                                heartRipple.snapTo(0f)
                            }
                        }
                    },
                    shape = CircleShape,
                    containerColor = Color(0x24FFFFFF),
                    pressedColor = Color(0x44FFFFFF),
                    borderColor = Color(0x1CFFFFFF),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            scaleX = heartScale.value
                            scaleY = heartScale.value
                        },
                    ) {
                        VectorHeartIcon(
                            color = if (isLiked) Color(0xFFFF5B79) else iconTint,
                            filled = isLiked,
                            size = 16.dp,
                        )
                    }
                }
            }

            TactileGlassButton(
                onClick = {
                    if (state.isRoaming) {
                        onOpenRoamingScenes()
                    } else {
                        loopSpinStep += 1
                        PlaybackManager.cyclePlayMode()
                        transientToast = PlaybackManager.state.value.playMode.label
                    }
                },
                shape = CircleShape,
                containerColor = Color(0x24FFFFFF),
                pressedColor = Color(0x44FFFFFF),
                borderColor = Color(0x1CFFFFFF),
                modifier = Modifier.size(36.dp),
            ) {
                if (state.isRoaming) {
                    VectorRadioIcon(color = primaryColor, size = 16.dp)
                } else {
                    Box(modifier = Modifier.graphicsLayer { rotationZ = loopRotation }) {
                        VectorLoopIcon(
                            color = if (state.playMode == PlayMode.LIST_LOOP) iconTint else primaryColor,
                            isSingle = state.playMode == PlayMode.SINGLE_LOOP,
                            isShuffle = state.playMode == PlayMode.SHUFFLE,
                            size = 16.dp,
                        )
                    }
                }
            }

            TactileGlassButton(
                onClick = onOpenQueue,
                shape = CircleShape,
                containerColor = Color(0x24FFFFFF),
                pressedColor = Color(0x44FFFFFF),
                borderColor = Color(0x1CFFFFFF),
                modifier = Modifier.size(36.dp),
            ) {
                VectorMoreDotsIcon(color = iconTint, size = 16.dp)
            }
        }
    }
}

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
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 4.dp.toPx()
            val inset = 9.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                color = Color(0x28FFFFFF),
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
                .padding(top = 28.dp, bottom = 22.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            TactileGlassButton(
                onClick = { adjustVolume(AudioManager.ADJUST_RAISE) },
                containerColor = Color(0x36FFFFFF),
                pressedColor = Color(0x55FFFFFF),
                modifier = Modifier.size(width = 58.dp, height = 40.dp),
            ) {
                VectorVolumeIcon(color = Color.White, loud = true, size = 20.dp)
            }

            TactileGlassButton(
                onClick = { refreshAudioStatus() },
                containerColor = primaryColor.copy(alpha = 0.92f),
                pressedColor = primaryColor.copy(alpha = 0.78f),
                borderColor = Color.White.copy(alpha = 0.30f),
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(44.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    VectorWatchDeviceIcon(color = onPrimary, isBluetooth = isBluetooth, size = 20.dp)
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
            }

            TactileGlassButton(
                onClick = { adjustVolume(AudioManager.ADJUST_LOWER) },
                containerColor = Color(0x28FFFFFF),
                pressedColor = Color(0x48FFFFFF),
                modifier = Modifier.size(width = 58.dp, height = 40.dp),
            ) {
                VectorVolumeIcon(color = Color(0xFFD6E2F0), loud = false, size = 20.dp)
            }
        }
    }
}

@Composable
private fun WearRippleSongInfoPage(
    state: PlaybackState,
    qualityKey: String,
    signerModeKey: String,
    onQualityChanged: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dlState by DownloadManager.state.collectAsState()
    val lxState by LxSourceManager.state.collectAsState()
    val track = state.currentTrack
    val info = state.audioInfo
    val primaryColor = MaterialTheme.colorScheme.primary

    var dlHint by remember { mutableStateOf("") }
    LaunchedEffect(dlHint) {
        if (dlHint.isNotBlank()) {
            delay(1800L)
            dlHint = ""
        }
    }

    val isDownloaded = track != null && track.id in dlState.downloadedIds
    val isDownloading = track != null && (track.id == dlState.activeTrackId || track.id in dlState.queuedIds)
    val canSwitchVersion = track != null && !track.isLxTrack() && lxState.enabledSources().isNotEmpty()
    val isFloatPcm = remember(context) { AudioFxController.isFloatPcmEnabled(context) }

    val sampleRateHz = state.realSampleRateHz.takeIf { it > 0 } ?: 44_100
    val sampleRateLabel = if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000}" else "%.1f".format(sampleRateHz / 1000.0)
    val realKbps = if (state.realBitrateBps > 0) state.realBitrateBps / 1000 else 0
    val infoKbps = info?.bitrateKbps() ?: 0
    val displayKbps = realKbps.takeIf { it > 0 } ?: infoKbps.takeIf { it > 0 } ?: 320
    val qualityTier = info?.qualityTier(sampleRateHz) ?: "HQ"
    val sourceLabel = info?.sourceLabel?.ifBlank { "汽水官方" } ?: "准备中"
    val outputModeLabel = if (isFloatPcm) "32-bit 浮点" else "纯净 PCM"
    val decoderText = buildString {
        append(state.audioDecoderLabel.ifBlank { info?.format?.uppercase()?.ifBlank { "PCM" } ?: "PCM" })
        append(" · ")
        append(outputModeLabel)
    }
    val currentQualityLabel = QUICK_QUALITY_CHOICES.firstOrNull { it.key == qualityKey }?.label ?: "极高 HQ"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 26.dp, bottom = 18.dp, start = 14.dp, end = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = dlHint.ifBlank { "来源: $sourceLabel" },
            color = if (dlHint.isNotBlank() || sourceLabel.startsWith("落雪") || isDownloaded) primaryColor else Color(0xE8FFFFFF),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (info?.isPreview == true) MaterialTheme.colorScheme.errorContainer
                        else Color(0x30FFFFFF)
                    )
                    .padding(horizontal = 11.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                VectorVerifiedBadgeIcon(
                    color = if (info?.isPreview == true) MaterialTheme.colorScheme.error else primaryColor,
                    size = 13.dp,
                )
                Text(
                    text = qualityTier,
                    color = if (info?.isPreview == true) MaterialTheme.colorScheme.error else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x24FFFFFF))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "$sampleRateLabel kHz",
                        color = Color(0xE8FFFFFF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x24FFFFFF))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "$displayKbps kbps",
                        color = Color(0xE8FFFFFF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VectorDecoderIcon(color = Color(0xCCFFFFFF), size = 12.dp)
                Text(
                    text = decoderText,
                    color = Color(0xEEFFFFFF),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VectorDiscIcon(color = Color(0xB8FFFFFF), size = 11.dp)
                Text(
                    text = track?.album?.ifBlank { track.name } ?: "未知专辑",
                    color = Color(0xCCFFFFFF),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VectorPersonIcon(color = Color(0xB8FFFFFF), size = 11.dp)
                Text(
                    text = track?.artist?.ifBlank { "未知歌手" } ?: "未知歌手",
                    color = Color(0xCCFFFFFF),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TactileGlassButton(
                    onClick = {
                        val cur = track ?: return@TactileGlassButton
                        if (isDownloaded) {
                            dlHint = "已保存离线"
                        } else if (!isDownloading) {
                            DownloadManager.enqueueTrack(cur) { msg -> dlHint = msg }
                        }
                    },
                    containerColor = if (isDownloaded) primaryColor.copy(alpha = 0.28f) else Color(0x30FFFFFF),
                    borderColor = if (isDownloaded) primaryColor.copy(alpha = 0.65f) else Color(0x28FFFFFF),
                    modifier = Modifier.height(27.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 9.dp),
                    ) {
                        if (isDownloading) {
                            QishuiLoadingRing(size = 11.dp, strokeWidth = 1.8.dp, color = primaryColor)
                            Text(text = "下载中", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        } else if (isDownloaded) {
                            VectorCheckIcon(color = primaryColor, size = 11.dp)
                            Text(text = "已离线", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            VectorDownloadIcon(color = Color.White, size = 11.dp)
                            Text(text = "下载", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (canSwitchVersion) {
                    TactileGlassButton(
                        onClick = { PlaybackManager.switchLxCandidate { msg -> dlHint = msg } },
                        containerColor = Color(0x2EFFFFFF),
                        borderColor = Color(0x28FFFFFF),
                        modifier = Modifier.height(27.dp),
                    ) {
                        Text(
                            text = "换版本",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp),
                        )
                    }
                }

                TactileGlassButton(
                    onClick = { PlaybackManager.clearCurrentCacheAndReplay { msg -> dlHint = msg } },
                    containerColor = Color(0x28FFFFFF),
                    borderColor = Color(0x24FFFFFF),
                    modifier = Modifier.height(27.dp),
                ) {
                    Text(
                        text = "清缓存重播",
                        color = Color(0xEEFFFFFF),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TactileGlassButton(
                    onClick = {
                        val idx = QUICK_QUALITY_CHOICES.indexOfFirst { it.key == qualityKey }.coerceAtLeast(0)
                        val next = QUICK_QUALITY_CHOICES[(idx + 1) % QUICK_QUALITY_CHOICES.size].key
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                NativeBridge.setPreferences(next, signerModeKey)
                            }
                            PlaybackManager.preferredQualityKey = next
                            onQualityChanged(next)
                        }
                    },
                    containerColor = Color(0x28FFFFFF),
                    modifier = Modifier.height(23.dp),
                ) {
                    Text(
                        text = currentQualityLabel,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 9.dp),
                    )
                }

                TactileGlassButton(
                    onClick = { PlaybackManager.cycleEqPreset() },
                    containerColor = Color(0x28FFFFFF),
                    modifier = Modifier.height(23.dp),
                ) {
                    Text(
                        text = "音色: ${state.eqPreset.shortLabel}",
                        color = primaryColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 9.dp),
                    )
                }
            }
        }
    }
}
