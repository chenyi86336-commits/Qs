package com.qishui.watch.ui

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.lx.LxSearchClient
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.lx.LxTrackMeta
import com.qishui.watch.player.AudioFxController
import com.qishui.watch.player.PlayMode
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.PlaybackState
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.LxExpressiveMediaControls
import com.qishui.watch.ui.components.VectorCheckIcon
import com.qishui.watch.ui.components.VectorDecoderIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorHeartIcon
import com.qishui.watch.ui.components.VectorLoopIcon
import com.qishui.watch.ui.components.VectorMoreDotsIcon
import com.qishui.watch.ui.components.VectorMusicNoteIcon
import com.qishui.watch.ui.components.VectorQueueIcon
import com.qishui.watch.ui.components.VectorRadioIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.VectorSpeedIcon
import com.qishui.watch.ui.components.VectorSwapIcon
import com.qishui.watch.ui.components.VectorTimerIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.components.VectorVolumeIcon
import com.qishui.watch.ui.components.VectorWatchDeviceIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearTrackCover
import com.qishui.watch.ui.components.WearTrackRow
import com.qishui.watch.ui.components.formatMillis
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlin.math.abs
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

private val PLAYBACK_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
private val SLEEP_PRESET_MINUTES = listOf(15, 30, 45, 60)

/**
 * 1:1 复刻 lx-music-compose `NowPlayingScreen.kt`：
 * - 上段：极简双行跑马灯歌名 + 歌手（轻点可看时间，向上滑动可直达当前歌曲详情页）
 * - 中段：196×70dp Wear MD3 Expressive 横向弹性挤压三键控制组 + 外圈进度弧
 * - 下段：3 枚 48.dp 原生 `FilledTonalIconButton`（左：音量 / 中：播放模式，空队列进浏览 / 右：更多）
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LxNowPlayingPage(
    state: PlaybackState,
    isPageActive: Boolean,
    onOpenVolume: () -> Unit,
    onOpenMore: () -> Unit,
    onOpenSongDetail: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenRoamingScenes: () -> Unit,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }
    var verticalDragAccum by remember { mutableFloatStateOf(0f) }
    var transientToast by remember { mutableStateOf("") }
    var showTimeSubtitle by remember { mutableStateOf(false) }

    val scheme = MaterialTheme.colorScheme
    val track = state.currentTrack
    val emptyPlayer = track == null && !state.isRoaming

    LaunchedEffect(isPageActive) {
        if (isPageActive) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(transientToast) {
        if (transientToast.isNotBlank()) {
            delay(1600L)
            transientToast = ""
        }
    }

    LaunchedEffect(showTimeSubtitle) {
        if (showTimeSubtitle) {
            delay(3000L)
            showTimeSubtitle = false
        }
    }

    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val hasError = state.errorMsg.isNotBlank() && transientToast.isBlank()
    val subtitleLine = when {
        transientToast.isNotBlank() -> transientToast
        state.errorMsg.isNotBlank() -> state.errorMsg
        state.roamingFetching && track == null -> "正在加载漫游..."
        state.isPreparing -> "正在解析音源..."
        state.isBuffering -> "正在缓冲..."
        showTimeSubtitle -> "${formatMillis(state.positionMs)} / ${if (state.durationMs > 0L) formatMillis(state.durationMs) else "--:--"}"
        emptyPlayer -> "右滑浏览歌单或搜歌"
        else -> track?.artist?.ifBlank { "未知歌手" } ?: state.roamingScene.text
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                rotaryAccum += event.verticalScrollPixels
                val threshold = 42f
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
            .pointerInput(track?.id) {
                detectVerticalDragGestures(
                    onDragStart = { verticalDragAccum = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        verticalDragAccum += dragAmount
                    },
                    onDragEnd = {
                        // 向上滑动呼出「当前歌曲详情页」（对齐 lx-music-compose WearCurrentSongPages）
                        if (verticalDragAccum < -72f && track != null) {
                            onOpenSongDetail()
                        }
                        verticalDragAccum = 0f
                    },
                )
            }
            .focusRequester(focusRequester)
            .focusable()
            .padding(top = 28.dp, bottom = 14.dp, start = 6.dp, end = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 1. 顶部极简双行信息槽（与 Horologist PlayingTrackInfo 67% / 73% 宽度完全一致）
        AnimatedContent(
            targetState = track?.id.orEmpty() to (track?.name ?: if (state.isRoaming) "私人漫游" else "未在播放"),
            transitionSpec = {
                val dir = if (state.lastSkipDirection < -0.5f) -1 else 1
                (slideInHorizontally(tween(220)) { w -> dir * (w / 4) } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(160)) { w -> -dir * (w / 4) } + fadeOut(tween(140)))
            },
            label = "now_playing_title",
            modifier = Modifier.fillMaxWidth(),
        ) { (_, displayTitle) ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(21.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.basicMarquee(
                            iterations = Int.MAX_VALUE,
                            initialDelayMillis = 1200,
                            repeatDelayMillis = 1800,
                        ),
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
                if (hasError) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .clip(RoundedCornerShape(50))
                            .background(scheme.errorContainer)
                            .clickable { PlaybackManager.retryCurrent() }
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = subtitleLine,
                            color = scheme.onErrorContainer,
                            fontSize = 10.sp,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.74f)
                            .height(18.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (!emptyPlayer) showTimeSubtitle = !showTimeSubtitle
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = subtitleLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (transientToast.isNotBlank() || showTimeSubtitle) scheme.primary else scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        // 2. 中部 196×70dp 横向弹性挤压三键控制组
        LxExpressiveMediaControls(
            isPlaying = state.isPlaying,
            isLoading = state.isPreparing || state.isBuffering || (state.roamingFetching && track == null),
            progress = progress,
            canSkipPrev = state.queue.isNotEmpty(),
            canSkipNext = state.queue.isNotEmpty() || state.isRoaming,
            centerEnabled = !emptyPlayer || state.errorMsg.isNotBlank(),
            onPrevious = { PlaybackManager.skipPrevious() },
            onTogglePlayPause = {
                when {
                    state.errorMsg.isNotBlank() -> PlaybackManager.retryCurrent()
                    emptyPlayer -> onOpenLibrary()
                    else -> PlaybackManager.togglePlayPause()
                }
            },
            onNext = { PlaybackManager.skipNext(autoAdvance = false) },
        )

        // 3. 底部三枚原生 48.dp FilledTonalIconButton（1:1 对齐 lx-music-compose BottomPlayerActions）
        val activeColors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer,
        )
        val defaultColors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = scheme.surfaceContainer.copy(alpha = 0.85f),
            contentColor = scheme.onSurface,
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = onOpenVolume,
                colors = defaultColors,
                modifier = Modifier.size(46.dp),
            ) {
                VectorVolumeIcon(color = scheme.onSurface, loud = true, size = 19.dp)
            }

            val modeHighlighted = !emptyPlayer && (state.isRoaming || state.playMode != PlayMode.LIST_LOOP)
            FilledTonalIconButton(
                onClick = {
                    when {
                        emptyPlayer -> onOpenLibrary()
                        state.isRoaming -> onOpenRoamingScenes()
                        else -> {
                            PlaybackManager.cyclePlayMode()
                            transientToast = PlaybackManager.state.value.playMode.label
                        }
                    }
                },
                colors = if (modeHighlighted || emptyPlayer) activeColors else defaultColors,
                modifier = Modifier.size(46.dp),
            ) {
                when {
                    emptyPlayer -> VectorQueueIcon(color = scheme.onSecondaryContainer, size = 19.dp)
                    state.isRoaming -> VectorRadioIcon(color = scheme.onSecondaryContainer, size = 19.dp)
                    else -> VectorLoopIcon(
                        color = if (modeHighlighted) scheme.onSecondaryContainer else scheme.onSurface,
                        isSingle = state.playMode == PlayMode.SINGLE_LOOP,
                        isShuffle = state.playMode == PlayMode.SHUFFLE,
                        size = 19.dp,
                    )
                }
            }

            FilledTonalIconButton(
                onClick = onOpenMore,
                colors = defaultColors,
                modifier = Modifier.size(46.dp),
            ) {
                VectorMoreDotsIcon(color = scheme.onSurface, size = 19.dp)
            }
        }
    }
}

/**
 * 1:1 复刻独立音量控制页（纯黑 OLED + 原生 FilledTonalIconButton + 弧形音量条 + 表冠支持）
 */
@Composable
fun PlayerVolumeScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }
    var volumeRatio by remember { mutableFloatStateOf(0.5f) }
    var volumePercent by remember { mutableStateOf(50) }
    var deviceLabel by remember { mutableStateOf("手表扬声器") }
    var isBluetooth by remember { mutableStateOf(false) }

    fun refreshAudioStatus() {
        val am = audioManager ?: return
        val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curV = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        volumeRatio = (curV.toFloat() / maxV.toFloat()).coerceIn(0f, 1f)
        volumePercent = (curV * 100 / maxV).coerceIn(0, 100)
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

    LaunchedEffect(Unit) {
        refreshAudioStatus()
        runCatching { focusRequester.requestFocus() }
    }

    val animatedVol by animateFloatAsState(
        targetValue = volumeRatio,
        animationSpec = tween(140),
        label = "vol_arc_anim",
    )
    val scheme = MaterialTheme.colorScheme

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onRotaryScrollEvent { event ->
                    rotaryAccum += event.verticalScrollPixels
                    val threshold = 38f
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
            WearPageSurfaceBackdrop()

            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 4.dp.toPx()
                val inset = 9.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(
                    color = scheme.onSurface.copy(alpha = 0.16f),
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
                        color = scheme.primary,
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
                    .padding(top = 28.dp, bottom = 20.dp, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                FilledTonalIconButton(
                    onClick = { adjustVolume(AudioManager.ADJUST_RAISE) },
                    modifier = Modifier.size(width = 60.dp, height = 42.dp),
                ) {
                    VectorVolumeIcon(color = scheme.onSurface, loud = true, size = 20.dp)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    WearM3ListButton(
                        label = deviceLabel,
                        highlighted = true,
                        onClick = { refreshAudioStatus() },
                        leadingIcon = { VectorWatchDeviceIcon(color = scheme.primary, isBluetooth = isBluetooth, size = 18.dp) },
                        modifier = Modifier.fillMaxWidth(0.90f),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$volumePercent%",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }

                FilledTonalIconButton(
                    onClick = { adjustVolume(AudioManager.ADJUST_LOWER) },
                    modifier = Modifier.size(width = 60.dp, height = 42.dp),
                ) {
                    VectorVolumeIcon(color = scheme.onSurfaceVariant, loud = false, size = 20.dp)
                }
            }
        }
    }
}

/**
 * 1:1 复刻 `PlayerOptionsScreen`（从播控页右下角 `···` 进入）：
 * 直达 歌曲详情 / 进度与倍速 / 睡眠定时 / 播放队列 / 换源 / 歌词设置 / 声学音色 / 音频信息
 */
@Composable
fun PlayerOptionsScreen(
    qualityKey: String,
    signerModeKey: String,
    onQualityChanged: (String) -> Unit,
    onOpenSongDetail: () -> Unit,
    onOpenSeekSpeed: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenSourceSwitch: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by PlaybackManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val track = state.currentTrack
    val info = state.audioInfo
    val isFloatPcm = remember(context) { AudioFxController.isFloatPcmEnabled(context) }

    var feedback by remember { mutableStateOf("") }
    LaunchedEffect(feedback) {
        if (feedback.isNotBlank()) {
            delay(1700L)
            feedback = ""
        }
    }

    val sampleRateHz = state.realSampleRateHz.takeIf { it > 0 } ?: 44_100
    val sampleRateLabel = if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000}" else "%.1f".format(sampleRateHz / 1000.0)
    val realKbps = if (state.realBitrateBps > 0) state.realBitrateBps / 1000 else 0
    val displayKbps = realKbps.takeIf { it > 0 } ?: (info?.bitrateKbps()?.takeIf { it > 0 } ?: 320)
    val currentQualityLabel = QUICK_QUALITY_CHOICES.firstOrNull { it.key == qualityKey }?.label ?: "极高 HQ"

    val sleepSub = when {
        state.sleepTimer.waitingTrackEnd -> "播完本曲后停止"
        state.sleepTimer.active -> "剩余约 ${state.sleepTimer.remainingMinutes} 分钟"
        else -> "未开启"
    }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(
                                text = feedback.ifBlank { "更多选项" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (track != null) {
                        item {
                            WearM3ListButton(
                                label = "歌曲详情与操作",
                                secondaryLabel = "红心 · 下载 · 换源",
                                highlighted = true,
                                onClick = onOpenSongDetail,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorMusicNoteIcon(color = scheme.primary, size = 18.dp) },
                            )
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "进度与倍速",
                            secondaryLabel = "${formatMillis(state.positionMs)} · ${state.playbackSpeed}x",
                            onClick = onOpenSeekSpeed,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorSpeedIcon(color = scheme.onSurface, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "睡眠定时",
                            secondaryLabel = sleepSub,
                            highlighted = state.sleepTimer.active,
                            onClick = onOpenSleepTimer,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTimerIcon(color = if (state.sleepTimer.active) scheme.primary else scheme.onSurface, size = 18.dp) },
                        )
                    }

                    if (track != null && !track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX)) {
                        item {
                            WearM3ListButton(
                                label = "可视化换源",
                                secondaryLabel = "查看跨平台候选列表",
                                onClick = onOpenSourceSwitch,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorSwapIcon(color = scheme.primary, size = 18.dp) },
                            )
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "播放队列",
                            secondaryLabel = "${state.queue.size} 首",
                            onClick = onOpenQueue,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorQueueIcon(color = scheme.onSurface, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "歌词显示设置",
                            secondaryLabel = "字号 · 景深模糊 · 逐字高亮",
                            onClick = onOpenLyricsSettings,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorMusicNoteIcon(color = scheme.onSurface, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "偏好音质",
                            secondaryLabel = currentQualityLabel,
                            onClick = {
                                val idx = QUICK_QUALITY_CHOICES.indexOfFirst { it.key == qualityKey }.coerceAtLeast(0)
                                val next = QUICK_QUALITY_CHOICES[(idx + 1) % QUICK_QUALITY_CHOICES.size].key
                                scope.launch {
                                    withContext(Dispatchers.IO) { NativeBridge.setPreferences(next, signerModeKey) }
                                    PlaybackManager.preferredQualityKey = next
                                    onQualityChanged(next)
                                    feedback = "音质已切换"
                                }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.onSurface, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "声学音色 / 直通",
                            secondaryLabel = state.eqPreset.label,
                            onClick = {
                                PlaybackManager.cycleEqPreset()
                                feedback = PlaybackManager.state.value.eqPreset.label
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.secondary, size = 18.dp) },
                        )
                    }

                    if (track != null) {
                        item {
                            WearM3ListButton(
                                label = "清缓存并重新直连",
                                onClick = { PlaybackManager.clearCurrentCacheAndReplay { msg -> feedback = msg } },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorRefreshIcon(color = scheme.onSurface, size = 17.dp) },
                            )
                        }
                        item { WearM3ListSubHeader(title = "当前流信息", transformation = SurfaceTransformation(spec)) }
                        item {
                            val srcText = info?.sourceLabel?.ifBlank { "汽水官方" } ?: "准备中"
                            val decText = state.audioDecoderLabel.ifBlank { info?.format?.uppercase()?.ifBlank { "PCM" } ?: "PCM" }
                            val pcmMode = if (isFloatPcm) "32-bit 浮点" else "纯净 PCM"
                            WearM3ListButton(
                                label = "$srcText · ${sampleRateLabel}kHz / ${displayKbps}kbps",
                                secondaryLabel = "$decText · $pcmMode",
                                onClick = {},
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorDecoderIcon(color = scheme.onSurfaceVariant, size = 16.dp) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 1:1 复刻 `PlaybackSeekSpeedScreen`（快退 15s / 快进 15s + 5 档倍速单选）
 */
@Composable
fun PlaybackSeekSpeedScreen(
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(text = "进度与倍速")
                        }
                    }

                    item {
                        Text(
                            text = "${formatMillis(state.positionMs)} / ${if (state.durationMs > 0L) formatMillis(state.durationMs) else "--:--"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            WearM3ListButton(
                                label = "-15 秒",
                                onClick = { PlaybackManager.seekBy(-15_000L) },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                            )
                            WearM3ListButton(
                                label = "+15 秒",
                                onClick = { PlaybackManager.seekBy(15_000L) },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    item { WearM3ListSubHeader(title = "播放倍速", transformation = SurfaceTransformation(spec)) }

                    for (spd in PLAYBACK_SPEEDS) {
                        item(key = "spd_$spd") {
                            WearM3RadioRow(
                                label = "${spd}x${if (abs(spd - 1.0f) < 0.01f) " (默认)" else ""}",
                                selected = abs(state.playbackSpeed - spd) < 0.05f,
                                onSelect = { PlaybackManager.setPlaybackSpeed(spd) },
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

/**
 * 1:1 复刻 `SleepTimerScreen`（15 / 30 / 45 / 60 分钟 + 播完当前歌曲再停止）
 */
@Composable
fun SleepTimerScreen(
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    var finishTrack by remember { mutableStateOf(state.sleepTimer.finishCurrentTrack) }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(text = "睡眠定时")
                        }
                    }

                    if (state.sleepTimer.active) {
                        item {
                            WearM3ListButton(
                                label = "取消定时",
                                secondaryLabel = if (state.sleepTimer.waitingTrackEnd) "播完本曲后停止" else "剩余约 ${state.sleepTimer.remainingMinutes} 分钟",
                                destructive = true,
                                onClick = { PlaybackManager.cancelSleepTimer() },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    item {
                        WearM3SwitchRow(
                            label = "播完当前歌曲再停",
                            checked = finishTrack,
                            onCheckedChange = { finishTrack = it },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item { WearM3ListSubHeader(title = "选择倒计时", transformation = SurfaceTransformation(spec)) }

                    for (min in SLEEP_PRESET_MINUTES) {
                        item(key = "sleep_$min") {
                            WearM3ListButton(
                                label = "$min 分钟后停止",
                                onClick = {
                                    PlaybackManager.startSleepTimer(min, finishTrack)
                                    onBack()
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorTimerIcon(color = scheme.primary, size = 17.dp) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 1:1 复刻 `SongDetailScreen`（播控页上滑或更多页进入：封面 + 汽水红心 + 下一首 + 可视化换源 + 离线下载）
 */
@Composable
fun SongDetailScreen(
    onOpenSourceSwitch: () -> Unit,
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    val likedIds by LikedTrackStore.likedIds.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val track = state.currentTrack
    val coverBmp = rememberCoverBitmap(track?.cover.orEmpty(), maxSizePx = 120)
    var toast by remember { mutableStateOf("") }
    LaunchedEffect(toast) {
        if (toast.isNotBlank()) {
            delay(1700L)
            toast = ""
        }
    }

    val isLiked = track != null && !track.isLxTrack() && !track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX) && track.id in likedIds
    val isDownloaded = track != null && track.id in dlState.downloadedIds
    val isDownloading = track != null && (track.id == dlState.activeTrackId || track.id in dlState.queuedIds)

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(
                                text = toast.ifBlank { "歌曲详情" },
                                color = if (toast.isNotBlank()) scheme.primary else scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (track == null) {
                        item {
                            Text(
                                text = "当前没有正在播放的歌曲",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    } else {
                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            ) {
                                WearTrackCover(bitmap = coverBmp, size = 54.dp)
                                Text(
                                    text = track.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                                Text(
                                    text = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                        }

                        if (!track.isLxTrack() && !track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX)) {
                            item {
                                WearM3ListButton(
                                    label = if (isLiked) "已加入汽水红心" else "红心喜欢",
                                    highlighted = isLiked,
                                    onClick = { LikedTrackStore.toggleLike(track) { toast = it } },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = {
                                        VectorHeartIcon(
                                            color = if (isLiked) Color(0xFFFF5B79) else scheme.onSurface,
                                            filled = isLiked,
                                            size = 17.dp,
                                        )
                                    },
                                )
                            }
                        }

                        if (!track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX)) {
                            item {
                                WearM3ListButton(
                                    label = "可视化换源",
                                    secondaryLabel = "跨平台选择更稳版本",
                                    onClick = onOpenSourceSwitch,
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { VectorSwapIcon(color = scheme.primary, size = 17.dp) },
                                )
                            }

                            item {
                                WearM3ListButton(
                                    label = when {
                                        isDownloading -> "正在离线下载..."
                                        isDownloaded -> "已保存离线"
                                        else -> "下载到本地离线"
                                    },
                                    highlighted = isDownloaded,
                                    onClick = {
                                        if (isDownloaded) toast = "已在离线下载库中"
                                        else if (!isDownloading) DownloadManager.enqueueTrack(track) { toast = it }
                                    },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = {
                                        when {
                                            isDownloading -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            isDownloaded -> VectorCheckIcon(color = scheme.primary, size = 17.dp)
                                            else -> VectorDownloadIcon(color = scheme.onSurface, size = 17.dp)
                                        }
                                    },
                                )
                            }
                        }

                        item {
                            WearM3ListButton(
                                label = "加入下一首播放",
                                onClick = {
                                    PlaybackManager.addPlayNext(track)
                                    toast = "已添加到下一首"
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorQueueIcon(color = scheme.onSurface, size = 17.dp) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 1:1 复刻 lx-music-compose `SourceSwitchScreen`（可视化跨平台换源列表，告别盲切 #1/#2/#3）
 */
@Composable
fun SourceSwitchScreen(
    onSelectedAndPop: () -> Unit,
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    val lxState by LxSourceManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val origin = state.currentTrack
    var alternatives by remember(origin?.id) { mutableStateOf<List<LxTrackMeta>>(emptyList()) }
    var loading by remember(origin?.id) { mutableStateOf(true) }

    LaunchedEffect(origin?.id) {
        if (origin == null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        val platforms = lxState.activePlatformCodes().ifEmpty { LxPlatform.DEFAULT_PRIORITY }
        val keyword = listOf(origin.name, origin.artist).filter { it.isNotBlank() }.joinToString(" ").trim()
        val found = withContext(Dispatchers.IO) {
            LxSearchClient.searchAggregated(keyword, platforms = platforms, perPlatformLimit = 5)
        }
        alternatives = found
        loading = false
    }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(text = "换源")
                        }
                    }

                    if (origin != null) {
                        item {
                            Text(
                                text = origin.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                            )
                        }
                    }

                    when {
                        loading -> {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                    Text(
                                        text = "正在跨平台检索候选...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        alternatives.isEmpty() -> {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    VectorSwapIcon(color = scheme.primaryDim, size = 22.dp)
                                    Text(
                                        text = "未找到其他平台的匹配候选",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }

                        else -> {
                            items(alternatives, key = { "${it.platform}_${it.songmid}_${it.id}" }) { meta ->
                                val itemTrack = TrackItem.fromLxMeta(meta)
                                WearTrackRow(
                                    track = itemTrack,
                                    sourceBadge = LxPlatform.labelOf(meta.platform),
                                    onClick = {
                                        PlaybackManager.playSelectedLxAlternative(meta)
                                        onSelectedAndPop()
                                    },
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
}
