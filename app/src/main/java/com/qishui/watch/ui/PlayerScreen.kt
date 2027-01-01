package com.qishui.watch.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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
import com.qishui.watch.player.CueSheetParser
import com.qishui.watch.player.PlayMode
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.PlaybackState
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.DownloadUiTracker
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.state.PowerSaverStore
import com.qishui.watch.ui.components.LxExpressiveMediaControls
import com.qishui.watch.ui.components.MotionTokens
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorBatterySaverIcon
import com.qishui.watch.ui.components.VectorCheckIcon
import com.qishui.watch.ui.components.VectorDecoderIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorHeartIcon
import com.qishui.watch.ui.components.VectorHqBadgeIcon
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
import com.qishui.watch.ui.components.WatchRhythmVisualizer
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearCompactBadge
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearToastHost
import com.qishui.watch.ui.components.WearTrackCover
import com.qishui.watch.ui.components.WearTrackRow
import com.qishui.watch.ui.components.formatMillis
import com.qishui.watch.ui.components.rememberWearRotaryListModifier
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
    coverBitmap: Bitmap?,
    isPageActive: Boolean,
    onOpenVolume: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenMore: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenRoamingScenes: () -> Unit,
    onOpenPowerSaver: () -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val appearance by AppearanceSettingsStore.state.collectAsState()
    val power by PowerSaverStore.state.collectAsState()
    val audioCfg by AudioFxController.config.collectAsState()
    val likedIds by LikedTrackStore.likedIds.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val trackerState by DownloadUiTracker.state.collectAsState()
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val focusRequester = remember { FocusRequester() }

    var rotaryAccum by remember { mutableFloatStateOf(0f) }
    var atVolumeBoundary by remember { mutableStateOf(false) }
    var volumeHudRatio by remember { mutableFloatStateOf(0.5f) }
    var volumeHudTick by remember { mutableIntStateOf(0) }
    var volumeHudVisible by remember { mutableStateOf(false) }

    val scheme = MaterialTheme.colorScheme
    val effectivePowerSaver = power.isEffectivePowerSaver
    val track = state.currentTrack
    val emptyPlayer = track == null && !state.isRoaming
    val isLocalOrCue = track != null && (track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX) || track.id.startsWith(CueSheetParser.CUE_URI_PREFIX))
    val canLike = track != null && !track.isLxTrack() && !isLocalOrCue
    val isLiked = canLike && track != null && track.id in likedIds
    val isDownloaded = track != null && track.id in dlState.downloadedIds
    val isDownloading = track != null && (track.id == dlState.activeTrackId || track.id in dlState.queuedIds || track.id in trackerState.pendingIds)

    LaunchedEffect(isPageActive) {
        if (isPageActive) runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(volumeHudTick) {
        if (volumeHudTick > 0) {
            volumeHudVisible = true
            delay(1400L)
            volumeHudVisible = false
        }
    }

    val hiResTag = remember(appearance.hiResBadgeEnabled, state.audioInfo, state.realSampleRateHz, audioCfg) {
        if (!appearance.hiResBadgeEnabled || track == null) ""
        else {
            val info = state.audioInfo
            val targetHz = AudioFxController.effectiveTargetSampleRateHz()
            val effectiveHz = maxOf(state.realSampleRateHz, targetHz)
            when {
                effectiveHz >= 96_000 || (info?.isLossless == true && audioCfg.floatPcmEnabled) -> "Hi-Res"
                info?.isLossless == true -> "SQ"
                info != null -> "HQ"
                else -> ""
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compact = maxWidth < 205.dp
        val bottomPillW = if (compact) 46.dp else 50.dp
        val bottomPillH = if (compact) 42.dp else 44.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .onRotaryScrollEvent { event ->
                    rotaryAccum += event.verticalScrollPixels
                    val threshold = 42f
                    val am = audioManager
                    if (am != null && (rotaryAccum >= threshold || rotaryAccum <= -threshold)) {
                        val raise = rotaryAccum >= threshold
                        rotaryAccum = 0f
                        val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val beforeV = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val hitLimit = (raise && beforeV >= maxV) || (!raise && beforeV <= 0)
                        if (hitLimit) {
                            if (!atVolumeBoundary) { atVolumeBoundary = true; WearHaptics.limit(view) }
                        } else {
                            atVolumeBoundary = false
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
                            WearHaptics.tick(view)
                        }
                        val afterV = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                        volumeHudRatio = (afterV.toFloat() / maxV.toFloat()).coerceIn(0f, 1f)
                        volumeHudTick += 1
                    }
                    true
                }
                .focusRequester(focusRequester)
                .focusable()
                .padding(top = 24.dp, bottom = 12.dp, start = 6.dp, end = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            AnimatedContent(
                targetState = track?.id.orEmpty() to (track?.name ?: if (state.isRoaming) "私人漫游" else "未在播放"),
                transitionSpec = {
                    val dir = if (state.lastSkipDirection < -0.5f) -1 else 1
                    (slideInHorizontally(MotionTokens.decelTween(MotionTokens.MICRO_MS)) { w -> dir * (w / 4) } + fadeIn(tween(MotionTokens.NAV_FADE_OUT_MS))) togetherWith
                        (slideOutHorizontally(tween(MotionTokens.TITLE_OUT_MS)) { w -> -dir * (w / 4) } + fadeOut(tween(MotionTokens.TITLE_FADE_OUT_MS)))
                },
                label = "now_playing_title",
                modifier = Modifier.fillMaxWidth(),
            ) { (_, displayTitle) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.70f)
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.horizontalGradient(0.00f to Color.Transparent, 0.10f to Color.Black, 0.90f to Color.Black, 1.00f to Color.Transparent),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = displayTitle,
                            color = scheme.onBackground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = if (effectivePowerSaver) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1400, repeatDelayMillis = 2200),
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (state.errorMsg.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .clip(RoundedCornerShape(50))
                                .background(scheme.errorContainer)
                                .clickable { WearHaptics.click(view); PlaybackManager.retryCurrent() }
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(text = state.errorMsg, color = scheme.onErrorContainer, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(0.74f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        ) {
                            if (effectivePowerSaver) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(scheme.primaryContainer)
                                        .clickable { WearHaptics.click(view); onOpenPowerSaver() }
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    VectorBatterySaverIcon(color = scheme.primary, size = 10.dp)
                                    Text(text = "省电", color = scheme.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            } else if (hiResTag.isNotBlank()) {
                                val isGold = hiResTag == "Hi-Res"
                                WearCompactBadge(
                                    label = hiResTag,
                                    containerColor = if (isGold) Color(0x36FFD06B) else scheme.primaryContainer,
                                    contentColor = if (isGold) Color(0xFFFFD479) else scheme.primary,
                                )
                            }
                            val subText = when {
                                state.roamingFetching && track == null -> "加载漫游..."
                                state.isPreparing -> "解析中..."
                                state.isBuffering -> "缓冲中..."
                                emptyPlayer -> "右滑浏览音乐"
                                else -> track?.artist?.ifBlank { "未知歌手" } ?: state.roamingScene.text
                            }
                            Text(
                                text = subText,
                                color = scheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }

                        if (!emptyPlayer) {
                            LiveTimeSubtitle(durationMs = state.durationMs, color = scheme.primary.copy(alpha = 0.88f))
                        }
                    }

                    if (appearance.rhythmVisualizerEnabled && !effectivePowerSaver && !emptyPlayer) {
                        WatchRhythmVisualizer(
                            enabled = isPageActive && appearance.rhythmVisualizerEnabled && !effectivePowerSaver,
                            isPlaying = state.isPlaying,
                            color = scheme.primary,
                        )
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
                coverBitmap = coverBitmap,
                petalRotateEnabled = appearance.petalRotateEnabled,
                powerSaverEnabled = effectivePowerSaver,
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

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    canLike && track != null -> {
                        TactileGlassButton(
                            onClick = {
                                if (isLiked) WearHaptics.toggleOff(view) else WearHaptics.toggleOn(view)
                                LikedTrackStore.toggleLike(track) { msg -> WearToastHost.show(msg) }
                            },
                            enableHaptic = false,
                            contentDescriptionText = if (isLiked) "取消喜欢" else "喜欢",
                            shape = RoundedCornerShape(50),
                            containerColor = if (isLiked) Color(0x33FF6B7A) else bottomBg,
                            pressedColor = bottomBgPressed,
                            modifier = Modifier.size(width = bottomPillW, height = bottomPillH),
                        ) {
                            VectorHeartIcon(color = if (isLiked) Color(0xFFFF6B7A) else scheme.primary, filled = isLiked, size = 19.dp)
                        }
                    }

                    track != null && !isLocalOrCue -> {
                        TactileGlassButton(
                            onClick = {
                                when {
                                    isDownloaded -> WearToastHost.show("已在离线音乐中")
                                    isDownloading -> WearToastHost.show("正在下载队列中")
                                    else -> {
                                        WearHaptics.confirm(view)
                                        DownloadUiTracker.enqueue(track) { msg -> WearToastHost.show(msg) }
                                    }
                                }
                            },
                            enableHaptic = false,
                            contentDescriptionText = if (isDownloaded) "已离线" else "离线下载",
                            shape = RoundedCornerShape(50),
                            containerColor = if (isDownloaded) scheme.primaryContainer else bottomBg,
                            pressedColor = bottomBgPressed,
                            modifier = Modifier.size(width = bottomPillW, height = bottomPillH),
                        ) {
                            when {
                                isDownloading -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                isDownloaded -> VectorCheckIcon(color = scheme.primary, size = 19.dp)
                                else -> VectorDownloadIcon(color = scheme.primary, size = 19.dp)
                            }
                        }
                    }

                    else -> {
                        TactileGlassButton(
                            onClick = onOpenVolume,
                            contentDescriptionText = "音量与蓝牙设备",
                            shape = RoundedCornerShape(50),
                            containerColor = bottomBg,
                            pressedColor = bottomBgPressed,
                            modifier = Modifier.size(width = bottomPillW, height = bottomPillH),
                        ) { VectorVolumeIcon(color = scheme.primary, loud = true, size = 19.dp) }
                    }
                }

                TactileGlassButton(
                    onClick = {
                        when {
                            emptyPlayer -> onOpenLibrary()
                            state.isRoaming -> onOpenRoamingScenes()
                            else -> onOpenQueue()
                        }
                    },
                    contentDescriptionText = when {
                        emptyPlayer -> "浏览音乐"
                        state.isRoaming -> "切换漫游场景"
                        else -> "播放队列"
                    },
                    shape = RoundedCornerShape(50),
                    containerColor = if (state.isRoaming) scheme.primaryContainer else bottomBg,
                    pressedColor = bottomBgPressed,
                    modifier = Modifier.size(width = bottomPillW, height = bottomPillH),
                ) {
                    if (state.isRoaming) VectorRadioIcon(color = scheme.primary, size = 19.dp)
                    else VectorQueueIcon(color = scheme.primary, size = 19.dp)
                }

                TactileGlassButton(
                    onClick = onOpenMore,
                    contentDescriptionText = "更多选项",
                    shape = RoundedCornerShape(50),
                    containerColor = bottomBg,
                    pressedColor = bottomBgPressed,
                    modifier = Modifier.size(width = bottomPillW, height = bottomPillH),
                ) { VectorMoreDotsIcon(color = scheme.primary, size = 20.dp) }
            }
        }

        WatchCurvedVolumeHud(visible = volumeHudVisible, volumeRatio = volumeHudRatio)
    }
}

@Composable
private fun LiveTimeSubtitle(durationMs: Long, color: Color) {
    val posMs by PlaybackManager.positionMs.collectAsState()
    Text(
        text = "${formatMillis(posMs)} / ${if (durationMs > 0L) formatMillis(durationMs) else "--:--"}",
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        textAlign = TextAlign.Center,
    )
}

@Composable
fun PlayerVolumeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val focusRequester = remember { FocusRequester() }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }
    var atBoundary by remember { mutableStateOf(false) }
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
            d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || d.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER || d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
        if (bt != null) { isBluetooth = true; deviceLabel = bt.productName?.toString()?.takeIf { it.isNotBlank() } ?: "蓝牙设备" }
        else { isBluetooth = false; deviceLabel = "选择设备" }
    }

    fun adjustVolume(direction: Int) {
        val am = audioManager ?: return
        val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curV = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val hitLimit = (direction == AudioManager.ADJUST_RAISE && curV >= maxV) || (direction == AudioManager.ADJUST_LOWER && curV <= 0)
        if (hitLimit) {
            if (!atBoundary) { atBoundary = true; WearHaptics.limit(view) }
        } else {
            atBoundary = false
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
            WearHaptics.tick(view)
        }
        refreshAudioStatus()
    }

    fun openBluetoothOutputPicker() {
        for (intent in listOf(Intent("com.android.settings.action.BLUETOOTH_SETTINGS"), Intent(Settings.ACTION_BLUETOOTH_SETTINGS))) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        refreshAudioStatus()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            refreshAudioStatus()
            runCatching { focusRequester.requestFocus() }
        }
    }

    val animatedVol by animateFloatAsState(volumeRatio, tween(MotionTokens.FAST_FADE_MS), label = "vol_arc_anim")
    val scheme = MaterialTheme.colorScheme

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(
            modifier = Modifier
                .fillMaxSize().background(Color.Black)
                .onRotaryScrollEvent { event ->
                    rotaryAccum += event.verticalScrollPixels
                    if (rotaryAccum >= 38f) { rotaryAccum = 0f; adjustVolume(AudioManager.ADJUST_RAISE) }
                    else if (rotaryAccum <= -38f) { rotaryAccum = 0f; adjustVolume(AudioManager.ADJUST_LOWER) }
                    true
                }
                .focusRequester(focusRequester).focusable(),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 5.dp.toPx(); val inset = 6.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(Color(0xFF232730), 142f, 76f, false, Offset(inset, inset), arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                val sweep = 76f * animatedVol
                if (sweep > 0.5f) drawArc(Color(0xFFD5DCE8), 142f, sweep, false, Offset(inset, inset), arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
            }

            Column(
                modifier = Modifier.fillMaxSize().padding(top = 18.dp, bottom = 18.dp, start = 20.dp, end = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
            ) {
                TactileGlassButton(
                    onClick = { adjustVolume(AudioManager.ADJUST_RAISE) }, enableHaptic = false, contentDescriptionText = "增大音量",
                    shape = RoundedCornerShape(50), containerColor = Color(0xFF1F232C), pressedColor = Color(0xFF2E3442),
                    modifier = Modifier.size(62.dp, 44.dp),
                ) { VectorVolumeIcon(color = scheme.primary, loud = true, size = 21.dp) }

                TactileGlassButton(
                    onClick = ::openBluetoothOutputPicker, contentDescriptionText = "选择蓝牙输出设备",
                    shape = RoundedCornerShape(50), containerColor = scheme.primary, pressedColor = scheme.primaryDim,
                    modifier = Modifier.size(148.dp, 52.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                        if (isBluetooth) VectorWatchDeviceIcon(scheme.onPrimary, true, 19.dp) else VectorPlusIcon(scheme.onPrimary, 19.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = deviceLabel.ifBlank { "选择设备" }, color = scheme.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                TactileGlassButton(
                    onClick = { adjustVolume(AudioManager.ADJUST_LOWER) }, enableHaptic = false, contentDescriptionText = "减小音量",
                    shape = RoundedCornerShape(50), containerColor = Color(0xFF1F232C), pressedColor = Color(0xFF2E3442),
                    modifier = Modifier.size(62.dp, 44.dp),
                ) { VectorVolumeIcon(color = scheme.primary, loud = false, size = 21.dp) }
            }
        }
    }
}

@Composable
fun PlayerOptionsScreen(
    qualityKey: String,
    signerModeKey: String,
    onQualityChanged: (String) -> Unit,
    onOpenVolume: () -> Unit,
    onOpenSeekSpeed: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenSourceSwitch: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onOpenAudioEngine: () -> Unit,
    onOpenRoamingScenes: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val state by PlaybackManager.state.collectAsState()
    val audioCfg by AudioFxController.config.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val trackerState by DownloadUiTracker.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val rotaryMod = rememberWearRotaryListModifier(listState)
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val track = state.currentTrack
    val info = state.audioInfo
    val coverBmp = rememberCoverBitmap(track?.cover.orEmpty(), maxSizePx = 120)
    val isLocalOrCue = track != null && (track.id.startsWith(PlaybackManager.LOCAL_URI_PREFIX) || track.id.startsWith(CueSheetParser.CUE_URI_PREFIX))
    val isDownloaded = track != null && track.id in dlState.downloadedIds
    val isDownloading = track != null && (track.id == dlState.activeTrackId || track.id in dlState.queuedIds || track.id in trackerState.pendingIds)

    val sampleRateHz = maxOf(state.realSampleRateHz.takeIf { it > 0 } ?: 44_100, AudioFxController.effectiveTargetSampleRateHz())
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
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().then(rotaryMod),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "更多") } }

                    if (track != null) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(scheme.surfaceContainerLow).padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                WearTrackCover(bitmap = coverBmp, size = 40.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = track.name, color = scheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "未知歌手" },
                                        color = scheme.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    item { WearM3ListSubHeader("常用", transformation = SurfaceTransformation(spec)) }
                    item { WearM3ListButton("音量与蓝牙设备", onOpenVolume, showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorVolumeIcon(scheme.primary, true, 18.dp) }) }

                    if (state.isRoaming) {
                        item { WearM3ListButton("漫游场景", onOpenRoamingScenes, secondaryLabel = state.roamingScene.text, showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorRadioIcon(scheme.primary, 18.dp) }) }
                    } else if (track != null) {
                        item {
                            WearM3ListButton(
                                label = "播放模式", secondaryLabel = state.playMode.label,
                                onClick = { WearHaptics.click(view); PlaybackManager.cyclePlayMode(); WearToastHost.show(PlaybackManager.state.value.playMode.label) },
                                transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorLoopIcon(scheme.primary, state.playMode == PlayMode.SINGLE_LOOP, state.playMode == PlayMode.SHUFFLE, 18.dp) },
                            )
                        }
                    }

                    if (track != null && !isLocalOrCue) {
                        item {
                            WearM3ListButton(
                                label = when { isDownloading -> "下载中..."; isDownloaded -> "已离线"; else -> "离线下载" },
                                highlighted = isDownloaded,
                                onClick = {
                                    if (isDownloaded) WearToastHost.show("已在离线音乐中")
                                    else if (!isDownloading) {
                                        WearHaptics.confirm(view)
                                        DownloadUiTracker.enqueue(track) { msg -> WearToastHost.show(msg) }
                                    }
                                },
                                transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = {
                                    when {
                                        isDownloading -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        isDownloaded -> VectorCheckIcon(scheme.primary, 18.dp)
                                        else -> VectorDownloadIcon(scheme.primary, 18.dp)
                                    }
                                },
                            )
                        }
                        item { WearM3ListButton("换源", onOpenSourceSwitch, showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorSwapIcon(scheme.primary, 18.dp) }) }
                    }

                    if (track != null) {
                        item {
                            WearM3ListButton("下一首播放", { WearHaptics.confirm(view); PlaybackManager.addPlayNext(track); WearToastHost.show("已加入下一首") }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorQueueIcon(scheme.primary, 18.dp) })
                        }
                    }

                    item { WearM3ListButton("睡眠定时", onOpenSleepTimer, secondaryLabel = sleepSub, highlighted = state.sleepTimer.active, showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorTimerIcon(scheme.primary, 18.dp) }) }
                    item { WearM3ListButton("进度与倍速", onOpenSeekSpeed, secondaryLabel = "${state.playbackSpeed}x", showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorSpeedIcon(scheme.primary, 18.dp) }) }

                    item { WearM3ListSubHeader("音频与工程", transformation = SurfaceTransformation(spec)) }
                    item { WearM3ListButton("播放内核与重采样", onOpenAudioEngine, secondaryLabel = "${audioCfg.engineMode.shortLabel} · ${audioCfg.resampleTarget.shortLabel}", showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorHqBadgeIcon(scheme.onSurfaceVariant, 18.dp) }) }
                    item {
                        WearM3ListButton(
                            label = "偏好音质", secondaryLabel = currentQualityLabel,
                            onClick = {
                                WearHaptics.click(view)
                                val idx = QUICK_QUALITY_CHOICES.indexOfFirst { it.key == qualityKey }.coerceAtLeast(0)
                                val next = QUICK_QUALITY_CHOICES[(idx + 1) % QUICK_QUALITY_CHOICES.size].key
                                scope.launch {
                                    withContext(Dispatchers.IO) { NativeBridge.setPreferences(next, signerModeKey) }
                                    PlaybackManager.preferredQualityKey = next; onQualityChanged(next)
                                    WearToastHost.show("已切至 ${QUICK_QUALITY_CHOICES.first { it.key == next }.label}")
                                }
                            },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorHqBadgeIcon(scheme.onSurfaceVariant, 18.dp) },
                        )
                    }
                    item {
                        WearM3ListButton(
                            label = "声学音效", secondaryLabel = state.eqPreset.shortLabel,
                            onClick = { WearHaptics.click(view); PlaybackManager.cycleEqPreset(); WearToastHost.show("音效: ${PlaybackManager.state.value.eqPreset.shortLabel}") },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(scheme.onSurfaceVariant, 18.dp) },
                        )
                    }
                    item { WearM3ListButton("歌词设置", onOpenLyricsSettings, showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorLyricsIcon(scheme.onSurfaceVariant, 18.dp) }) }
                    if (track != null) {
                        item {
                            WearM3ListButton("重新拉流", { WearHaptics.click(view); PlaybackManager.clearCurrentCacheAndReplay { WearToastHost.show(it) } }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorRefreshIcon(scheme.onSurfaceVariant, 18.dp) })
                        }
                        item {
                            val srcText = info?.sourceLabel?.ifBlank { "汽水" } ?: "就绪"
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(scheme.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                VectorDecoderIcon(scheme.onSurfaceVariant, 16.dp)
                                Column {
                                    Text(text = "$srcText · ${sampleRateLabel}kHz", color = scheme.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                    Text(text = "${displayKbps}kbps · ${if (audioCfg.floatPcmEnabled) "32-bit 浮点" else "16-bit PCM"}", color = scheme.onSurfaceVariant.copy(alpha = 0.72f), fontSize = 10.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaybackSeekSpeedScreen(onBack: () -> Unit) {
    val view = LocalView.current
    val state by PlaybackManager.state.collectAsState()
    val posMs by PlaybackManager.positionMs.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val rotaryMod = rememberWearRotaryListModifier(listState)
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().then(rotaryMod),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "进度与倍速") } }
                    item {
                        Text(
                            text = "${formatMillis(posMs)} / ${if (state.durationMs > 0L) formatMillis(state.durationMs) else "--:--"}",
                            style = MaterialTheme.typography.labelMedium, color = scheme.primary, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        )
                    }
                    item {
                        Row(modifier = Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WearM3ListButton("-15 秒", { WearHaptics.click(view); PlaybackManager.seekBy(-15_000L) }, modifier = Modifier.weight(1f).height(44.dp))
                            WearM3ListButton("+15 秒", { WearHaptics.click(view); PlaybackManager.seekBy(15_000L) }, modifier = Modifier.weight(1f).height(44.dp))
                        }
                    }
                    item { WearM3ListSubHeader("倍速", transformation = SurfaceTransformation(spec)) }
                    for (spd in PLAYBACK_SPEEDS) {
                        item(key = "spd_$spd") {
                            WearM3RadioRow("${spd}x${if (abs(spd - 1.0f) < 0.01f) " (默认)" else ""}", abs(state.playbackSpeed - spd) < 0.05f, { PlaybackManager.setPlaybackSpeed(spd) }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SleepTimerScreen(onBack: () -> Unit) {
    val view = LocalView.current
    val state by PlaybackManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val rotaryMod = rememberWearRotaryListModifier(listState)
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    var finishTrack by remember { mutableStateOf(state.sleepTimer.finishCurrentTrack) }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().then(rotaryMod),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "睡眠定时") } }
                    if (state.sleepTimer.active) {
                        item {
                            WearM3ListButton(
                                label = "取消定时",
                                secondaryLabel = if (state.sleepTimer.waitingTrackEnd) "播完本曲停止" else "剩 ${state.sleepTimer.remainingMinutes} 分钟",
                                destructive = true,
                                onClick = { WearHaptics.toggleOff(view); PlaybackManager.cancelSleepTimer(); WearToastHost.show("已取消定时") },
                                transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }
                    item { WearM3SwitchRow("播完本曲再停", finishTrack, { finishTrack = it }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec)) }
                    item { WearM3ListSubHeader("倒计时", transformation = SurfaceTransformation(spec)) }
                    for (min in SLEEP_PRESET_MINUTES) {
                        item(key = "sleep_$min") {
                            WearM3ListButton(
                                label = "$min 分钟",
                                onClick = { WearHaptics.confirm(view); PlaybackManager.startSleepTimer(min, finishTrack); WearToastHost.show("${min}分钟后停止播放"); onBack() },
                                transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorTimerIcon(scheme.primary, 18.dp) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SourceSwitchScreen(onSelectedAndPop: () -> Unit, onBack: () -> Unit) {
    val view = LocalView.current
    val state by PlaybackManager.state.collectAsState()
    val lxState by LxSourceManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val rotaryMod = rememberWearRotaryListModifier(listState)
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val origin = state.currentTrack
    var alternatives by remember(origin?.id) { mutableStateOf<List<LxTrackMeta>>(emptyList()) }
    var loading by remember(origin?.id) { mutableStateOf(true) }

    LaunchedEffect(origin?.id) {
        if (origin == null) { loading = false; return@LaunchedEffect }
        loading = true
        val platforms = lxState.activePlatformCodes().ifEmpty { LxPlatform.DEFAULT_PRIORITY }
        val keyword = listOf(origin.name, origin.artist).filter { it.isNotBlank() }.joinToString(" ").trim()
        alternatives = withContext(Dispatchers.IO) { LxSearchClient.searchAggregated(keyword, platforms, 5) }
        loading = false
    }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().then(rotaryMod),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "换源") } }
                    if (origin != null) {
                        item { Text(text = origin.name, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) }
                    }
                    when {
                        loading -> item { Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(modifier = Modifier.size(24.dp)) } }
                        alternatives.isEmpty() -> item { Text(text = "未找到其他平台候选", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp)) }
                        else -> items(alternatives, key = { "${it.platform}_${it.songmid}_${it.id}" }) { meta ->
                            WearTrackRow(
                                track = TrackItem.fromLxMeta(meta), sourceBadge = LxPlatform.labelOf(meta.platform),
                                onClick = { WearHaptics.confirm(view); PlaybackManager.playSelectedLxAlternative(meta); WearToastHost.show("已切至 ${LxPlatform.labelOf(meta.platform)}"); onSelectedAndPop() },
                                transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }
                }
            }
        }
    }
}
