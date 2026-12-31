package com.qishui.watch.ui

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.AudioFxController
import com.qishui.watch.player.PlayMode
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.PlaybackState
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.LxExpressiveMediaControls
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.TactileGlassButton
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
import com.qishui.watch.ui.components.VectorSwapIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.components.VectorVolumeIcon
import com.qishui.watch.ui.components.VectorWatchDeviceIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearCompactBadge
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.formatMillis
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

private val PLAYBACK_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f)

/**
 * 1:1 复刻 lx-music-compose `NowPlayingScreen.kt`（顶层三屏 Pager 的中页 Page 1）：
 * - 上段：双行跑马灯歌名 + 歌手/来源微标（可点击切显示时间，出错时显示可点击重试胶囊）
 * - 中段：196×70dp Wear MD3 Expressive 横向弹性挤压三键组（左切歌 / 动态形变带外圈进度环主控 / 右切歌）
 * - 下段：3 枚 48.dp 圆形辅助键 — 左：音量（与 lx-music-compose 一致） / 中：播放模式（空队列时进浏览/歌单） / 右：更多选项
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LxNowPlayingPage(
    state: PlaybackState,
    isPageActive: Boolean,
    onOpenVolume: () -> Unit,
    onOpenMore: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenRoamingScenes: () -> Unit,
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }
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
            delay(3200L)
            showTimeSubtitle = false
        }
    }

    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val shortSourceBadge = remember(state.audioInfo) {
        val info = state.audioInfo ?: return@remember ""
        val src = info.sourceLabel
        when {
            src.startsWith("落雪") -> src.removePrefix("落雪 · ").trim()
            src == "本地离线" -> "离线"
            info.isLossless -> "SQ"
            else -> ""
        }
    }

    val hasError = state.errorMsg.isNotBlank() && transientToast.isBlank()
    val subtitleLine = when {
        transientToast.isNotBlank() -> transientToast
        state.errorMsg.isNotBlank() -> state.errorMsg
        state.roamingFetching && track == null -> "正在挑选漫游曲目..."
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
            .focusRequester(focusRequester)
            .focusable()
            .padding(top = 28.dp, bottom = 14.dp, start = 6.dp, end = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 1. 顶部双行信息槽（与 Horologist PlayingTrackInfo 比例一致：67% / 73% 宽）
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
                        .fillMaxWidth(0.72f)
                        .height(21.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = displayTitle,
                        color = scheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.basicMarquee(
                            iterations = Int.MAX_VALUE,
                            initialDelayMillis = 1200,
                            repeatDelayMillis = 1800,
                        ),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                if (hasError) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.80f)
                            .clip(RoundedCornerShape(50))
                            .background(scheme.errorContainer.copy(alpha = 0.88f))
                            .border(0.7.dp, scheme.error.copy(alpha = 0.55f), RoundedCornerShape(50))
                            .clickable { PlaybackManager.retryCurrent() }
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = subtitleLine,
                            color = scheme.onErrorContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .height(18.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (!emptyPlayer) showTimeSubtitle = !showTimeSubtitle
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    ) {
                        Text(
                            text = subtitleLine,
                            color = if (transientToast.isNotBlank() || showTimeSubtitle) scheme.primary else scheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (shortSourceBadge.isNotBlank() && transientToast.isBlank() && !showTimeSubtitle) {
                            WearCompactBadge(
                                label = shortSourceBadge,
                                containerColor = scheme.secondaryContainer.copy(alpha = 0.90f),
                                contentColor = scheme.onSecondaryContainer,
                            )
                        }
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

        // 3. 底部三枚 48.dp 圆形辅助键（1:1 对齐 lx-music-compose：左音量 / 中播放模式 / 右更多）
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Volume
            TactileGlassButton(
                onClick = onOpenVolume,
                shape = CircleShape,
                containerColor = scheme.surfaceContainer.copy(alpha = 0.80f),
                pressedColor = scheme.surfaceContainerHigh,
                borderColor = Color.Transparent,
                modifier = Modifier.size(44.dp),
            ) {
                VectorVolumeIcon(color = scheme.onSurface, loud = true, size = 18.dp)
            }

            // Middle: PlayMode (or Library when empty, or Roaming Scene when roaming)
            val modeHighlighted = !emptyPlayer && (state.isRoaming || state.playMode != PlayMode.LIST_LOOP)
            TactileGlassButton(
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
                shape = CircleShape,
                containerColor = if (modeHighlighted || emptyPlayer) {
                    scheme.secondaryContainer.copy(alpha = 0.92f)
                } else {
                    scheme.surfaceContainer.copy(alpha = 0.80f)
                },
                pressedColor = scheme.surfaceContainerHigh,
                borderColor = Color.Transparent,
                modifier = Modifier.size(44.dp),
            ) {
                when {
                    emptyPlayer -> VectorQueueIcon(color = scheme.onSecondaryContainer, size = 18.dp)
                    state.isRoaming -> VectorRadioIcon(color = scheme.onSecondaryContainer, size = 18.dp)
                    else -> VectorLoopIcon(
                        color = if (modeHighlighted) scheme.onSecondaryContainer else scheme.onSurface,
                        isSingle = state.playMode == PlayMode.SINGLE_LOOP,
                        isShuffle = state.playMode == PlayMode.SHUFFLE,
                        size = 18.dp,
                    )
                }
            }

            // Right: More Options
            TactileGlassButton(
                onClick = onOpenMore,
                shape = CircleShape,
                containerColor = scheme.surfaceContainer.copy(alpha = 0.80f),
                pressedColor = scheme.surfaceContainerHigh,
                borderColor = Color.Transparent,
                modifier = Modifier.size(44.dp),
            ) {
                VectorMoreDotsIcon(color = scheme.onSurface, size = 18.dp)
            }
        }
    }
}

/**
 * 独立音量控制页（从播控页左下角音量键进入，支持表冠旋转 + 设备识别 + 弧形音量条）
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
                .background(scheme.background)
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
            AmbientBackdropCanvas(accentColor = scheme.primary, intensity = 0.55f)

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
                TactileGlassButton(
                    onClick = { adjustVolume(AudioManager.ADJUST_RAISE) },
                    containerColor = scheme.surfaceContainerHigh,
                    pressedColor = scheme.primaryContainer,
                    borderColor = Color.Transparent,
                    modifier = Modifier.size(width = 60.dp, height = 40.dp),
                ) {
                    VectorVolumeIcon(color = scheme.onSurface, loud = true, size = 20.dp)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TactileGlassButton(
                        onClick = { refreshAudioStatus() },
                        containerColor = scheme.primaryContainer,
                        pressedColor = scheme.primary.copy(alpha = 0.35f),
                        borderColor = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .height(42.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) {
                            VectorWatchDeviceIcon(color = scheme.primary, isBluetooth = isBluetooth, size = 18.dp)
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = deviceLabel,
                                color = scheme.onPrimaryContainer,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$volumePercent%",
                        color = scheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                TactileGlassButton(
                    onClick = { adjustVolume(AudioManager.ADJUST_LOWER) },
                    containerColor = scheme.surfaceContainer,
                    pressedColor = scheme.surfaceContainerHigh,
                    borderColor = Color.Transparent,
                    modifier = Modifier.size(width = 60.dp, height = 40.dp),
                ) {
                    VectorVolumeIcon(color = scheme.onSurfaceVariant, loud = false, size = 20.dp)
                }
            }
        }
    }
}

/**
 * 播放更多选项页（从播控页右下角 `...` 进入，1:1 复刻 lx-music-compose 原生 MD3 菜单，整合汽水红心/落雪换源/下载/音质/倍速/歌词设置）
 */
@Composable
fun PlayerOptionsScreen(
    qualityKey: String,
    signerModeKey: String,
    onQualityChanged: (String) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by PlaybackManager.state.collectAsState()
    val likedIds by LikedTrackStore.likedIds.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val lxState by LxSourceManager.state.collectAsState()

    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val track = state.currentTrack
    val info = state.audioInfo
    val isLiked = track != null && !track.isLxTrack() && track.id in likedIds
    val isDownloaded = track != null && track.id in dlState.downloadedIds
    val isDownloading = track != null && (track.id == dlState.activeTrackId || track.id in dlState.queuedIds)
    val canSwitchVersion = track != null && !track.isLxTrack() && lxState.enabledSources().isNotEmpty()
    val isFloatPcm = remember(context) { AudioFxController.isFloatPcmEnabled(context) }

    var feedback by remember { mutableStateOf("") }
    LaunchedEffect(feedback) {
        if (feedback.isNotBlank()) {
            delay(1800L)
            feedback = ""
        }
    }

    val sampleRateHz = state.realSampleRateHz.takeIf { it > 0 } ?: 44_100
    val sampleRateLabel = if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000}" else "%.1f".format(sampleRateHz / 1000.0)
    val realKbps = if (state.realBitrateBps > 0) state.realBitrateBps / 1000 else 0
    val displayKbps = realKbps.takeIf { it > 0 } ?: (info?.bitrateKbps()?.takeIf { it > 0 } ?: 320)
    val currentQualityLabel = QUICK_QUALITY_CHOICES.firstOrNull { it.key == qualityKey }?.label ?: "极高 HQ"

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(scheme.background)) {
            AmbientBackdropCanvas(accentColor = scheme.primary, intensity = 0.55f)

            ScreenScaffold(
                scrollState = listState,
                contentPadding = PaddingValues(top = 36.dp, start = 10.dp, end = 10.dp, bottom = 18.dp),
                edgeButton = {
                    EdgeButton(
                        onClick = onBack,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ),
                    ) {
                        Text(text = "返回", fontWeight = FontWeight.SemiBold)
                    }
                },
            ) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(
                                text = feedback.ifBlank { "播放选项" },
                                color = if (feedback.isNotBlank()) scheme.primary else scheme.onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (track != null && !track.isLxTrack()) {
                        item {
                            WearM3ListButton(
                                label = if (isLiked) "已加入汽水喜欢" else "红心喜欢",
                                secondaryLabel = "同步至汽水账号",
                                highlighted = isLiked,
                                onClick = {
                                    LikedTrackStore.toggleLike(track) { msg -> feedback = msg }
                                },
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

                    if (track != null) {
                        item {
                            WearM3ListButton(
                                label = when {
                                    isDownloading -> "正在离线下载..."
                                    isDownloaded -> "已保存离线"
                                    else -> "离线下载当前曲目"
                                },
                                secondaryLabel = track.name,
                                highlighted = isDownloaded,
                                onClick = {
                                    if (isDownloaded) {
                                        feedback = "已在离线音乐库中"
                                    } else if (!isDownloading) {
                                        DownloadManager.enqueueTrack(track) { msg -> feedback = msg }
                                    }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = {
                                    when {
                                        isDownloading -> QishuiLoadingRing(size = 15.dp, strokeWidth = 2.dp, color = scheme.primary)
                                        isDownloaded -> VectorCheckIcon(color = scheme.primary, size = 17.dp)
                                        else -> VectorDownloadIcon(color = scheme.onSurface, size = 17.dp)
                                    }
                                },
                            )
                        }
                    }

                    if (canSwitchVersion) {
                        item {
                            WearM3ListButton(
                                label = "切换落雪版本 / 换源",
                                secondaryLabel = "当前 #${state.candidateRank + 1}",
                                onClick = {
                                    PlaybackManager.switchLxCandidate { msg -> feedback = msg }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorSwapIcon(color = scheme.primary, size = 17.dp) },
                            )
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "播放队列",
                            secondaryLabel = "${state.queue.size} 首待播",
                            onClick = onOpenQueue,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorQueueIcon(color = scheme.onSurface, size = 17.dp) },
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
                                    withContext(Dispatchers.IO) {
                                        NativeBridge.setPreferences(next, signerModeKey)
                                    }
                                    PlaybackManager.preferredQualityKey = next
                                    onQualityChanged(next)
                                    feedback = "音质已切换"
                                }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.onSurface, size = 17.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "播放倍速",
                            secondaryLabel = "${state.playbackSpeed}x",
                            onClick = {
                                val idx = PLAYBACK_SPEEDS.indexOfFirst { kotlin.math.abs(it - state.playbackSpeed) < 0.05f }
                                    .coerceAtLeast(0)
                                val next = PLAYBACK_SPEEDS[(idx + 1) % PLAYBACK_SPEEDS.size]
                                PlaybackManager.setPlaybackSpeed(next)
                                feedback = "倍速 ${next}x"
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorMusicNoteIcon(color = scheme.onSurface, size = 17.dp) },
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
                            leadingIcon = { VectorTuneIcon(color = scheme.secondary, size = 17.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "歌词显示设置",
                            secondaryLabel = "字号 · 景深模糊 · 逐字高亮",
                            onClick = onOpenLyricsSettings,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorMusicNoteIcon(color = scheme.primary, size = 17.dp) },
                        )
                    }

                    if (track != null) {
                        item {
                            WearM3ListButton(
                                label = "清缓存并重新直连",
                                secondaryLabel = "遇到异常卡顿时点此重拉",
                                onClick = {
                                    PlaybackManager.clearCurrentCacheAndReplay { msg -> feedback = msg }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorRefreshIcon(color = scheme.onSurface, size = 17.dp) },
                            )
                        }
                    }

                    if (track != null) {
                        item { WearM3ListSubHeader(title = "当前流信息") }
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
