package com.qishui.watch.ui

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.provider.Settings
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CircularProgressIndicator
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
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorCheckIcon
import com.qishui.watch.ui.components.VectorDecoderIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorHeartIcon
import com.qishui.watch.ui.components.VectorLoopIcon
import com.qishui.watch.ui.components.VectorLyricsIcon
import com.qishui.watch.ui.components.VectorMoreDotsIcon
import com.qishui.watch.ui.components.VectorPlusIcon
import com.qishui.watch.ui.components.VectorQueueIcon
import com.qishui.watch.ui.components.VectorRadioIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.VectorSpeedIcon
import com.qishui.watch.ui.components.VectorSwapIcon
import com.qishui.watch.ui.components.VectorTimerIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.components.VectorVolumeIcon
import com.qishui.watch.ui.components.VectorWatchDeviceIcon
import com.qishui.watch.ui.components.WatchCurvedVolumeHud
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

    var volumeHudRatio by remember { mutableFloatStateOf(0.5f) }
    var volumeHudTick by remember { mutableIntStateOf(0) }
    var volumeHudVisible by remember { mutableStateOf(false) }

    val scheme = MaterialTheme.colorScheme
    val track = state.currentTrack
    val emptyPlayer = track == null && !state.isRoaming

    LaunchedEffect(isPageActive) {
        if (isPageActive) runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(transientToast) {
        if (transientToast.isNotBlank()) {
            delay(1500L)
            transientToast = ""
        }
    }
    LaunchedEffect(showTimeSubtitle) {
        if (showTimeSubtitle) {
            delay(3200L)
            showTimeSubtitle = false
        }
    }
    LaunchedEffect(volumeHudTick) {
        if (volumeHudTick > 0) {
            volumeHudVisible = true
            delay(1400L)
            volumeHudVisible = false
        }
    }

    val hasError = state.errorMsg.isNotBlank() && transientToast.isBlank()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compact = maxWidth < 205.dp
        val bottomPillW = if (compact) 44.dp else 48.dp
        val bottomPillH = if (compact) 36.dp else 38.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .onRotaryScrollEvent { event ->
                    rotaryAccum += event.verticalScrollPixels
                    val threshold = 40f
                    if (rotaryAccum >= threshold) {
                        rotaryAccum = 0f
                        audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                        val maxV = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                        val curV = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                        volumeHudRatio = (curV.toFloat() / maxV.toFloat()).coerceIn(0f, 1f)
                        volumeHudTick += 1
                    } else if (rotaryAccum <= -threshold) {
                        rotaryAccum = 0f
                        audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                        val maxV = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                        val curV = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                        volumeHudRatio = (curV.toFloat() / maxV.toFloat()).coerceIn(0f, 1f)
                        volumeHudTick += 1
                    }
                    true
                }
                .pointerInput(track?.id) {
                    detectVerticalDragGestures(
                        onDragStart = { verticalDragAccum = 0f },
                        onVerticalDrag = { _, dragAmount -> verticalDragAccum += dragAmount },
                        onDragEnd = {
                            if (verticalDragAccum < -72f && track != null) onOpenSongDetail()
                            verticalDragAccum = 0f
                        },
                    )
                }
                .focusRequester(focusRequester)
                .focusable()
                .padding(top = 28.dp, bottom = 16.dp, start = 6.dp, end = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            AnimatedContent(
                targetState = track?.id.orEmpty() to (track?.name ?: if (state.isRoaming) "私人漫游" else "未在播放"),
                transitionSpec = {
                    val dir = if (state.lastSkipDirection < -0.5f) -1 else 1
                    (slideInHorizontally(tween(200)) { w -> dir * (w / 4) } + fadeIn(tween(160))) togetherWith
                        (slideOutHorizontally(tween(150)) { w -> -dir * (w / 4) } + fadeOut(tween(130)))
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
                            .fillMaxWidth(0.76f)
                            .height(23.dp)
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
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = displayTitle,
                            color = Color(0xFFEAEFF7),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                initialDelayMillis = 1200,
                                repeatDelayMillis = 1800,
                            ),
                        )
                    }
                    Spacer(modifier = Modifier.height(1.5.dp))
                    if (hasError) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.76f)
                                .clip(RoundedCornerShape(50))
                                .background(scheme.errorContainer)
                                .clickable { PlaybackManager.retryCurrent() }
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = state.errorMsg,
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
                            if (showTimeSubtitle && transientToast.isBlank()) {
                                LiveTimeSubtitle(durationMs = state.durationMs, color = scheme.primary)
                            } else {
                                val subText = when {
                                    transientToast.isNotBlank() -> transientToast
                                    state.roamingFetching && track == null -> "加载漫游..."
                                    state.isPreparing -> "解析中..."
                                    state.isBuffering -> "缓冲中..."
                                    emptyPlayer -> "右滑浏览音乐"
                                    else -> track?.artist?.ifBlank { "未知歌手" } ?: state.roamingScene.text
                                }
                                Text(
                                    text = subText,
                                    color = if (transientToast.isNotBlank()) scheme.primary else Color(0xFFA2AAB8),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }

            LxExpressiveMediaControls(
                isPlaying = state.isPlaying,
                isLoading = state.isPreparing || state.isBuffering || (state.roamingFetching && track == null),
                durationMs = state.durationMs,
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

            val bottomBg = scheme.surfaceContainer.copy(alpha = 0.90f)
            val bottomBgPressed = scheme.surfaceContainerHigh
            val modeHighlighted = !emptyPlayer && (state.isRoaming || state.playMode != PlayMode.LIST_LOOP)

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TactileGlassButton(
                    onClick = onOpenVolume,
                    shape = RoundedCornerShape(50),
                    containerColor = bottomBg,
                    pressedColor = bottomBgPressed,
                    modifier = Modifier.size(width = bottomPillW, height = bottomPillH),
                ) {
                    VectorVolumeIcon(color = scheme.primary, loud = true, size = 19.dp)
                }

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
                    shape = RoundedCornerShape(50),
                    containerColor = if (modeHighlighted || emptyPlayer) scheme.secondaryContainer else bottomBg,
                    pressedColor = bottomBgPressed,
                    modifier = Modifier.size(width = bottomPillW, height = bottomPillH),
                ) {
                    when {
                        emptyPlayer -> VectorQueueIcon(color = scheme.onSecondaryContainer, size = 19.dp)
                        state.isRoaming -> VectorRadioIcon(color = scheme.onSecondaryContainer, size = 19.dp)
                        else -> VectorLoopIcon(
                            color = if (modeHighlighted) scheme.onSecondaryContainer else scheme.primary,
                            isSingle = state.playMode == PlayMode.SINGLE_LOOP,
                            isShuffle = state.playMode == PlayMode.SHUFFLE,
                            size = 19.dp,
                        )
                    }
                }

                TactileGlassButton(
                    onClick = onOpenMore,
                    shape = RoundedCornerShape(50),
                    containerColor = bottomBg,
                    pressedColor = bottomBgPressed,
                    modifier = Modifier.size(width = bottomPillW, height = bottomPillH),
                ) {
                    VectorMoreDotsIcon(color = scheme.primary, size = 20.dp)
                }
            }
        }

        WatchCurvedVolumeHud(
            visible = volumeHudVisible,
            volumeRatio = volumeHudRatio,
        )
    }
}

@Composable
private fun LiveTimeSubtitle(durationMs: Long, color: Color) {
    val posMs by PlaybackManager.positionMs.collectAsState()
    Text(
        text = "${formatMillis(posMs)} / ${if (durationMs > 0L) formatMillis(durationMs) else "--:--"}",
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        textAlign = TextAlign.Center,
    )
}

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
    var deviceLabel by remember { mutableStateOf("") }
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
            deviceLabel = bt.productName?.toString()?.takeIf { it.isNotBlank() } ?: "蓝牙设备"
        } else {
            isBluetooth = false
            deviceLabel = "选择设备"
        }
    }

    fun adjustVolume(direction: Int) {
        val am = audioManager ?: return
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        refreshAudioStatus()
    }

    fun openBluetoothOutputPicker() {
        val intents = listOf(
            Intent("com.android.settings.action.BLUETOOTH_SETTINGS"),
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
        )
        var launched = false
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) {
                launched = true
                break
            }
        }
        if (!launched) refreshAudioStatus()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            refreshAudioStatus()
            runCatching { focusRequester.requestFocus() }
        }
    }

    val animatedVol by animateFloatAsState(
        targetValue = volumeRatio,
        animationSpec = tween(140),
        label = "vol_arc_anim",
    )
    val scheme = MaterialTheme.colorScheme

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onRotaryScrollEvent { event ->
                    rotaryAccum += event.verticalScrollPixels
                    val threshold = 36f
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
                val strokePx = 5.dp.toPx()
                val inset = 6.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(
                    color = Color(0xFF232730),
                    startAngle = 142f,
                    sweepAngle = 76f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                val sweep = 76f * animatedVol
                if (sweep > 0.5f) {
                    drawArc(
                        color = Color(0xFFD5DCE8),
                        startAngle = 142f,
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
                    .padding(top = 18.dp, bottom = 18.dp, start = 20.dp, end = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                TactileGlassButton(
                    onClick = { adjustVolume(AudioManager.ADJUST_RAISE) },
                    shape = RoundedCornerShape(50),
                    containerColor = Color(0xFF1F232C),
                    pressedColor = Color(0xFF2E3442),
                    modifier = Modifier.size(width = 62.dp, height = 44.dp),
                ) {
                    VectorVolumeIcon(color = scheme.primary, loud = true, size = 21.dp)
                }

                TactileGlassButton(
                    onClick = ::openBluetoothOutputPicker,
                    shape = RoundedCornerShape(50),
                    containerColor = scheme.primary,
                    pressedColor = scheme.primaryDim,
                    modifier = Modifier.size(width = 148.dp, height = 52.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    ) {
                        if (isBluetooth) {
                            VectorWatchDeviceIcon(color = scheme.onPrimary, isBluetooth = true, size = 19.dp)
                        } else {
                            VectorPlusIcon(color = scheme.onPrimary, size = 19.dp)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = deviceLabel.ifBlank { "选择设备" },
                            color = scheme.onPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                TactileGlassButton(
                    onClick = { adjustVolume(AudioManager.ADJUST_LOWER) },
                    shape = RoundedCornerShape(50),
                    containerColor = Color(0xFF1F232C),
                    pressedColor = Color(0xFF2E3442),
                    modifier = Modifier.size(width = 62.dp, height = 44.dp),
                ) {
                    VectorVolumeIcon(color = scheme.primary, loud = false, size = 21.dp)
                }
            }
        }
    }
}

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
    onOpenRoamingScenes: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val state by PlaybackManager.state.collectAsState()
    val likedIds by LikedTrackStore.likedIds.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val track = state.currentTrack
    val info = state.audioInfo
    val isLiked = track != null && !track.isLxTrack() && !track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX) && track.id in likedIds
    val isDownloaded = track != null && track.id in dlState.downloadedIds
    val isDownloading = track != null && (track.id == dlState.activeTrackId || track.id in dlState.queuedIds)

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
        state.sleepTimer.waitingTrackEnd -> "播完本曲停止"
        state.sleepTimer.active -> "剩 ${state.sleepTimer.remainingMinutes} 分钟"
        else -> null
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
                                text = feedback.ifBlank { "更多" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // 直出高频核心操作：喜欢 + 下载（不再埋藏在深层页面）
                    if (track != null && !track.isLxTrack() && !track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX)) {
                        item {
                            WearM3ListButton(
                                label = if (isLiked) "已喜欢" else "喜欢",
                                highlighted = isLiked,
                                onClick = { LikedTrackStore.toggleLike(track) { feedback = it } },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = {
                                    VectorHeartIcon(
                                        color = if (isLiked) Color(0xFFFF6B7A) else scheme.onSurface,
                                        filled = isLiked,
                                        size = 18.dp,
                                    )
                                },
                            )
                        }
                    }

                    if (track != null && !track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX)) {
                        item {
                            WearM3ListButton(
                                label = when {
                                    isDownloading -> "下载中..."
                                    isDownloaded -> "已离线"
                                    else -> "离线下载"
                                },
                                highlighted = isDownloaded,
                                onClick = {
                                    if (isDownloaded) feedback = "已在离线音乐中"
                                    else if (!isDownloading) DownloadManager.enqueueTrack(track) { feedback = it }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = {
                                    when {
                                        isDownloading -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        isDownloaded -> VectorCheckIcon(color = scheme.primary, size = 18.dp)
                                        else -> VectorDownloadIcon(color = scheme.primary, size = 18.dp)
                                    }
                                },
                            )
                        }

                        item {
                            WearM3ListButton(
                                label = "换源",
                                onClick = onOpenSourceSwitch,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorSwapIcon(color = scheme.onSurface, size = 18.dp) },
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
                            label = "进度与倍速",
                            secondaryLabel = "${state.playbackSpeed}x",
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

                    if (state.isRoaming) {
                        item {
                            WearM3ListButton(
                                label = "漫游场景",
                                secondaryLabel = state.roamingScene.text,
                                onClick = onOpenRoamingScenes,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorRadioIcon(color = scheme.primary, size = 18.dp) },
                            )
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "音质",
                            secondaryLabel = currentQualityLabel,
                            onClick = {
                                val idx = QUICK_QUALITY_CHOICES.indexOfFirst { it.key == qualityKey }.coerceAtLeast(0)
                                val next = QUICK_QUALITY_CHOICES[(idx + 1) % QUICK_QUALITY_CHOICES.size].key
                                scope.launch {
                                    withContext(Dispatchers.IO) { NativeBridge.setPreferences(next, signerModeKey) }
                                    PlaybackManager.preferredQualityKey = next
                                    onQualityChanged(next)
                                    feedback = "已切换音质"
                                }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.onSurface, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "音效",
                            secondaryLabel = state.eqPreset.shortLabel,
                            onClick = {
                                PlaybackManager.cycleEqPreset()
                                feedback = PlaybackManager.state.value.eqPreset.shortLabel
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.secondary, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "歌词设置",
                            onClick = onOpenLyricsSettings,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorLyricsIcon(color = scheme.onSurface, size = 18.dp) },
                        )
                    }

                    if (track != null) {
                        item {
                            WearM3ListButton(
                                label = "重新拉流",
                                onClick = { PlaybackManager.clearCurrentCacheAndReplay { feedback = it } },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorRefreshIcon(color = scheme.onSurface, size = 18.dp) },
                            )
                        }
                        item {
                            val srcText = info?.sourceLabel?.ifBlank { "汽水" } ?: "就绪"
                            WearM3ListButton(
                                label = "$srcText · ${sampleRateLabel}kHz",
                                secondaryLabel = "${displayKbps}kbps · ${info?.format?.uppercase()?.ifBlank { "PCM" } ?: "PCM"}",
                                onClick = onOpenSongDetail,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorDecoderIcon(color = scheme.onSurfaceVariant, size = 17.dp) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaybackSeekSpeedScreen(
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    val posMs by PlaybackManager.positionMs.collectAsState()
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
                            text = "${formatMillis(posMs)} / ${if (state.durationMs > 0L) formatMillis(state.durationMs) else "--:--"}",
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

                    item { WearM3ListSubHeader(title = "倍速", transformation = SurfaceTransformation(spec)) }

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
                                secondaryLabel = if (state.sleepTimer.waitingTrackEnd) "播完本曲停止" else "剩 ${state.sleepTimer.remainingMinutes} 分钟",
                                destructive = true,
                                onClick = { PlaybackManager.cancelSleepTimer() },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    item {
                        WearM3SwitchRow(
                            label = "播完本曲再停",
                            checked = finishTrack,
                            onCheckedChange = { finishTrack = it },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item { WearM3ListSubHeader(title = "倒计时", transformation = SurfaceTransformation(spec)) }

                    for (min in SLEEP_PRESET_MINUTES) {
                        item(key = "sleep_$min") {
                            WearM3ListButton(
                                label = "$min 分钟",
                                onClick = {
                                    PlaybackManager.startSleepTimer(min, finishTrack)
                                    onBack()
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorTimerIcon(color = scheme.primary, size = 18.dp) },
                            )
                        }
                    }
                }
            }
        }
    }
}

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
                                text = "当前未播放歌曲",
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
                                    label = if (isLiked) "已喜欢" else "喜欢",
                                    highlighted = isLiked,
                                    onClick = { LikedTrackStore.toggleLike(track) { toast = it } },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = {
                                        VectorHeartIcon(
                                            color = if (isLiked) Color(0xFFFF6B7A) else scheme.onSurface,
                                            filled = isLiked,
                                            size = 18.dp,
                                        )
                                    },
                                )
                            }
                        }

                        if (!track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX)) {
                            item {
                                WearM3ListButton(
                                    label = when {
                                        isDownloading -> "下载中..."
                                        isDownloaded -> "已离线"
                                        else -> "离线下载"
                                    },
                                    highlighted = isDownloaded,
                                    onClick = {
                                        if (isDownloaded) toast = "已在离线音乐中"
                                        else if (!isDownloading) DownloadManager.enqueueTrack(track) { toast = it }
                                    },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = {
                                        when {
                                            isDownloading -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            isDownloaded -> VectorCheckIcon(color = scheme.primary, size = 18.dp)
                                            else -> VectorDownloadIcon(color = scheme.onSurface, size = 18.dp)
                                        }
                                    },
                                )
                            }

                            item {
                                WearM3ListButton(
                                    label = "换源",
                                    onClick = onOpenSourceSwitch,
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { VectorSwapIcon(color = scheme.primary, size = 18.dp) },
                                )
                            }
                        }

                        item {
                            WearM3ListButton(
                                label = "下一首播放",
                                onClick = {
                                    PlaybackManager.addPlayNext(track)
                                    toast = "已加入下一首"
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorQueueIcon(color = scheme.onSurface, size = 18.dp) },
                            )
                        }
                    }
                }
            }
        }
    }
}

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
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                }
                            }
                        }

                        alternatives.isEmpty() -> {
                            item {
                                Text(
                                    text = "未找到其他平台候选",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                )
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
