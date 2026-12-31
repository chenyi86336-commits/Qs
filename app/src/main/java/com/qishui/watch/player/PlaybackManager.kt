package com.qishui.watch.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.qishui.watch.bridge.FeedScene
import com.qishui.watch.bridge.LyricLine
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlayedMediaRecord
import com.qishui.watch.bridge.PreparedAudio
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.lx.LxRoutePolicy
import com.qishui.watch.lx.LxSearchClient
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.lx.LxTrackMatcher
import com.qishui.watch.lx.LxTrackMeta
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PlayMode(val label: String, val shortLabel: String) {
    LIST_LOOP("列表循环", "循环"),
    SINGLE_LOOP("单曲循环", "单曲"),
    SHUFFLE("随机播放", "随机"),
}

data class SleepTimerInfo(
    val active: Boolean = false,
    val endAtElapsedMs: Long = 0L,
    val remainingMinutes: Int = 0,
    val finishCurrentTrack: Boolean = false,
    val waitingTrackEnd: Boolean = false,
)

data class PlaybackState(
    val queue: List<TrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val playMode: PlayMode = PlayMode.LIST_LOOP,
    val eqPreset: EqPreset = EqPreset.FLAT,
    val playbackSpeed: Float = 1.0f,
    val sleepTimer: SleepTimerInfo = SleepTimerInfo(),
    val isRoaming: Boolean = false,
    val roamingScene: FeedScene = FeedScene.DEFAULT,
    val roamingFetching: Boolean = false,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L, // 仅保留兼容字段；实时高频进度请订阅 PlaybackManager.positionMs
    val durationMs: Long = 0L,
    val audioInfo: PreparedAudio? = null,
    val realSampleRateHz: Int = 0,
    val realBitrateBps: Int = 0,
    val audioDecoderLabel: String = "",
    val lastSkipDirection: Float = 0f,
    val lyrics: List<LyricLine> = emptyList(),
    val lyricsLoading: Boolean = false,
    val errorMsg: String = "",
    val candidateRank: Int = 0,
    val candidateCount: Int = 0,
) {
    val currentTrack: TrackItem?
        get() = queue.getOrNull(currentIndex)
}

object PlaybackManager {
    private const val LX_GLOBAL_BUDGET_MS = 12_000L
    private const val MAX_DIRECT_FAILOVER_RETRIES = 3
    const val LOCAL_URI_PREFIX = "local_uri:"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /** 高频进度独立流：仅进度环、歌词页与倍速页订阅，彻底杜绝主页面与列表页每秒 8 次无效重组卡顿！ */
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    @Volatile
    var preferredQualityKey: String = "high"

    private var appContext: Context? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var prepareJob: Job? = null
    private var lyricsJob: Job? = null
    private var prefetchJob: Job? = null
    private var roamingJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var prefetchedForTrackId: String = ""
    private var pendingMediaItem: MediaItem? = null
    private var eqCallback: ((EqPreset) -> Unit)? = null
    private var lastCachePrefix: String = ""
    private val playedHistory = ArrayDeque<PlayedMediaRecord>()

    private var activeLxSourceId: String = ""
    private var activeLxPlatform: String = ""
    private var activeLxQuality: String = ""
    private var activeTrackEverReady: Boolean = false
    private var directFailoverCount: Int = 0
    private val failedSourceQualitiesForTrack = HashSet<String>()
    private var activeForceLxCandidate: Boolean = false

    fun bindServiceCallbacks(onEqChanged: (EqPreset) -> Unit) {
        eqCallback = onEqChanged
        onEqChanged(_state.value.eqPreset)
    }

    fun clearServiceCallbacks() {
        eqCallback = null
    }

    private fun mapFriendlyPlayerError(error: PlaybackException): String {
        val causeMsg = error.cause?.message.orEmpty()
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                val codeMatch = Regex("""\b([45]\d{2})\b""").find(causeMsg)?.groupValues?.getOrNull(1)
                if (codeMatch != null) "音源直链拒访 (HTTP $codeMatch)" else "音源直链拒访或失效 (HTTP)"
            }
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "网络连接失败，请检查 Wi-Fi/蓝牙"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "音频流连接超时，点播放重试"
            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "系统拦截了明文音频链接"
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "本地缓存或离线文件缺失"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> "音频封装不受支持或返回了网页"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "音频流数据损坏或不完整"
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "系统音频解码器初始化失败"
            PlaybackException.ERROR_CODE_DECODING_FAILED -> "音频解码异常"
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> "音频输出轨道初始化异常"
            else -> "播放异常 (${error.errorCodeName})"
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val ctrl = controller
            val activeId = _state.value.currentTrack?.id
            if (activeId != null && ctrl?.currentMediaItem?.mediaId == activeId) {
                if (_state.value.isPlaying != isPlaying) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val ctrl = controller
            val activeId = _state.value.currentTrack?.id
            if (activeId == null || ctrl?.currentMediaItem?.mediaId != activeId) return
            if (playbackState == Player.STATE_READY) {
                activeTrackEverReady = true
            }
            val dur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
            val buffering = playbackState == Player.STATE_BUFFERING
            if (_state.value.isBuffering != buffering || _state.value.durationMs != dur) {
                _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
            }
            if (playbackState == Player.STATE_ENDED) {
                val timer = _state.value.sleepTimer
                if (timer.active && timer.waitingTrackEnd) {
                    cancelSleepTimer()
                    controller?.pause()
                    _state.update { it.copy(isPlaying = false) }
                    return
                }
                skipNext(autoAdvance = true)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val ctrl = controller ?: return
            val activeId = _state.value.currentTrack?.id ?: return
            if (ctrl.currentMediaItem?.mediaId != activeId) return
            for (group in tracks.groups) {
                if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) {
                            val fmt = group.getTrackFormat(i)
                            val sr = fmt.sampleRate.takeIf { it > 0 } ?: 0
                            val br = fmt.bitrate.takeIf { it > 0 } ?: 0
                            val mime = fmt.sampleMimeType.orEmpty()
                            val decoderName = inferDecoderName(mime)
                            _state.update {
                                it.copy(
                                    realSampleRateHz = sr,
                                    realBitrateBps = br,
                                    audioDecoderLabel = decoderName,
                                )
                            }
                            return
                        }
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val friendly = mapFriendlyPlayerError(error)
            val prefixToClear = lastCachePrefix
            if (prefixToClear.isNotBlank()) {
                scope.launch(Dispatchers.IO) {
                    NativeBridge.invalidateTrackCache(prefixToClear)
                }
            }
            if (error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
            ) {
                appContext?.let { ctx ->
                    if (AudioFxController.isFloatPcmEnabled(ctx)) {
                        AudioFxController.setFloatPcmEnabled(ctx, false)
                    }
                }
            }

            if (activeLxSourceId.isNotBlank() && !activeTrackEverReady && directFailoverCount < MAX_DIRECT_FAILOVER_RETRIES) {
                val failedKey = "$activeLxSourceId:$activeLxPlatform:$activeLxQuality"
                failedSourceQualitiesForTrack.add(failedKey)
                LxSourceManager.reportPlaybackFailure(activeLxSourceId, friendly)
                directFailoverCount += 1
                LxSourceManager.appendLog("直连异常($friendly)，自动顺延重试 #$directFailoverCount")
                val cur = _state.value
                loadAndPlayCurrent(
                    candidateRank = cur.candidateRank,
                    forceLxCandidate = activeForceLxCandidate,
                    resetFailoverState = false,
                )
                return
            }

            LxSourceManager.appendLog("播放器错误: $friendly (${error.errorCodeName})")
            _state.update {
                it.copy(
                    isPlaying = false,
                    isPreparing = false,
                    isBuffering = false,
                    errorMsg = friendly,
                )
            }
        }
    }

    private fun inferDecoderName(mime: String): String {
        return when {
            mime.contains("flac", ignoreCase = true) -> "FLAC 软解 (无损)"
            mime.contains("mp4a", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> "AAC 软解"
            mime.contains("mpeg", ignoreCase = true) || mime.contains("mp3", ignoreCase = true) -> "MP3 软解"
            mime.contains("opus", ignoreCase = true) -> "Opus 软解"
            mime.contains("vorbis", ignoreCase = true) -> "Vorbis 软解"
            mime.isNotBlank() -> mime
            else -> "Media3 PCM"
        }
    }

    fun ensureConnected(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (controller != null || controllerFuture != null) return
        val token = SessionToken(ctx, ComponentName(ctx, QishuiMediaService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val ctrl = future.get()
                    controller = ctrl
                    ctrl.addListener(playerListener)
                    ctrl.setPlaybackSpeed(_state.value.playbackSpeed)
                    pendingMediaItem?.let { item ->
                        pendingMediaItem = null
                        startMediaItemOnController(ctrl, item)
                    }
                    syncPosition()
                }.onFailure { err ->
                    controllerFuture = null
                    _state.update { it.copy(errorMsg = "后台播放服务连接失败: ${err.message}") }
                }
            },
            ContextCompat.getMainExecutor(ctx),
        )
    }

    fun startSleepTimer(minutes: Int, finishCurrentTrack: Boolean) {
        sleepTimerJob?.cancel()
        val safeMin = minutes.coerceIn(1, 240)
        val endMs = System.currentTimeMillis() + safeMin * 60_000L
        _state.update {
            it.copy(
                sleepTimer = SleepTimerInfo(
                    active = true,
                    endAtElapsedMs = endMs,
                    remainingMinutes = safeMin,
                    finishCurrentTrack = finishCurrentTrack,
                    waitingTrackEnd = false,
                )
            )
        }
        sleepTimerJob = scope.launch {
            while (true) {
                val leftMs = endMs - System.currentTimeMillis()
                if (leftMs <= 0L) {
                    if (finishCurrentTrack && _state.value.isPlaying) {
                        _state.update {
                            it.copy(sleepTimer = it.sleepTimer.copy(remainingMinutes = 0, waitingTrackEnd = true))
                        }
                    } else {
                        controller?.pause()
                        _state.update { it.copy(isPlaying = false, sleepTimer = SleepTimerInfo()) }
                    }
                    break
                }
                val remMin = ((leftMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                _state.update {
                    it.copy(sleepTimer = it.sleepTimer.copy(remainingMinutes = remMin))
                }
                delay(15_000L)
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update { it.copy(sleepTimer = SleepTimerInfo()) }
    }

    fun playQueue(tracks: List<TrackItem>, startIndex: Int) {
        if (tracks.isEmpty()) return
        roamingJob?.cancel()
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIndex,
                isRoaming = false,
                roamingFetching = false,
                lastSkipDirection = 0f,
                errorMsg = "",
            )
        }
        loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
    }

    fun playSelectedLxAlternative(meta: LxTrackMeta) {
        val altTrack = TrackItem.fromLxMeta(meta)
        val cur = _state.value
        val currentTrack = cur.currentTrack
        if (currentTrack != null && !currentTrack.isLxTrack()) {
            LxTrackMatcher.pinCandidate(currentTrack.id, meta)
        }
        if (cur.queue.isNotEmpty() && cur.currentIndex in cur.queue.indices) {
            val updatedQueue = cur.queue.toMutableList()
            updatedQueue[cur.currentIndex] = altTrack
            _state.update { it.copy(queue = updatedQueue, errorMsg = "") }
            LxSourceManager.clearCooldowns()
            loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
        } else {
            playQueue(listOf(altTrack), 0)
        }
    }

    fun addPlayNext(track: TrackItem) {
        val cur = _state.value
        if (cur.queue.isEmpty() || cur.currentIndex !in cur.queue.indices) {
            playQueue(listOf(track), 0)
            return
        }
        val list = cur.queue.toMutableList()
        val insertAt = (cur.currentIndex + 1).coerceIn(0, list.size)
        list.add(insertAt, track)
        _state.update { it.copy(queue = list) }
    }

    fun removeQueueItem(index: Int) {
        val cur = _state.value
        if (index !in cur.queue.indices) return
        val list = cur.queue.toMutableList()
        list.removeAt(index)
        if (list.isEmpty()) {
            stopAndReset()
            return
        }
        when {
            index < cur.currentIndex -> {
                _state.update { it.copy(queue = list, currentIndex = cur.currentIndex - 1) }
            }
            index == cur.currentIndex -> {
                val nextIdx = index.coerceIn(0, list.lastIndex)
                _state.update { it.copy(queue = list, currentIndex = nextIdx, errorMsg = "") }
                loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
            }
            else -> {
                _state.update { it.copy(queue = list) }
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        controller?.setPlaybackSpeed(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun startRoaming(scene: FeedScene = LibraryStateStore.selectedRoamingScene) {
        LibraryStateStore.selectedRoamingScene = scene
        roamingJob?.cancel()
        prepareJob?.cancel()
        lyricsJob?.cancel()
        controller?.pause()
        _positionMs.value = 0L
        _state.update {
            it.copy(
                isRoaming = true,
                roamingScene = scene,
                roamingFetching = true,
                isPreparing = true,
                isPlaying = false,
                lastSkipDirection = 1f,
                errorMsg = "",
            )
        }
        roamingJob = scope.launch {
            val recentPlayed = playedHistory.toList()
            val page = withContext(Dispatchers.IO) {
                NativeBridge.fetchRoamingTracks(
                    sceneModeId = scene.sceneModeId,
                    subQueueType = scene.subQueueType,
                    played = recentPlayed,
                )
            }
            if (page.ok && page.tracks.isNotEmpty()) {
                _state.update {
                    it.copy(
                        queue = page.tracks,
                        currentIndex = 0,
                        isRoaming = true,
                        roamingScene = scene,
                        roamingFetching = false,
                        errorMsg = "",
                    )
                }
                loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
            } else {
                _state.update {
                    it.copy(
                        isPreparing = false,
                        roamingFetching = false,
                        errorMsg = page.error.ifBlank { "漫游曲目拉取失败，请重试" },
                    )
                }
            }
        }
    }

    fun playIndexInQueue(index: Int) {
        val q = _state.value.queue
        if (index !in q.indices) return
        if (index == _state.value.currentIndex && _state.value.errorMsg.isBlank()) {
            if (!_state.value.isPlaying && !_state.value.isPreparing) {
                togglePlayPause()
            }
            return
        }
        val dir = if (index > _state.value.currentIndex) 1f else -1f
        recordCurrentAsPlayed()
        _state.update { it.copy(currentIndex = index, lastSkipDirection = dir, errorMsg = "") }
        loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
        maybeAppendRoamingQueue()
    }

    fun switchLxCandidate(onFeedback: (String) -> Unit) {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        if (!LxSourceManager.hasActiveSources()) {
            onFeedback("请先导入并启用落雪 .js 音源")
            return
        }
        LxSourceManager.clearCooldowns()
        val nextRank = if (cur.candidateCount > 1) {
            (cur.candidateRank + 1) % cur.candidateCount
        } else {
            (cur.candidateRank + 1) % 3
        }
        onFeedback("正在切换落雪版本 #${nextRank + 1}...")
        loadAndPlayCurrent(candidateRank = nextRank, forceLxCandidate = true, resetFailoverState = true)
    }

    fun clearCurrentCacheAndReplay(onFeedback: (String) -> Unit) {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        onFeedback("正在清缓存并重新直连...")
        LxSourceManager.clearCooldowns()
        scope.launch {
            withContext(Dispatchers.IO) {
                if (lastCachePrefix.isNotBlank()) {
                    NativeBridge.invalidateTrackCache(lastCachePrefix)
                }
                NativeBridge.invalidateTrackCache(track.id)
                track.parseLxMeta()?.let { meta ->
                    NativeBridge.invalidateTrackCache("lx_${meta.platform}_${meta.songmid}")
                }
            }
            loadAndPlayCurrent(candidateRank = cur.candidateRank, forceLxCandidate = false, resetFailoverState = true)
        }
    }

    fun togglePlayPause() {
        val ctrl = controller
        if (ctrl == null) {
            appContext?.let { ensureConnected(it) }
            if (_state.value.currentTrack != null && !_state.value.isPreparing) {
                loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
            } else if (_state.value.isRoaming && !_state.value.roamingFetching) {
                startRoaming(_state.value.roamingScene)
            }
            return
        }
        if (ctrl.isPlaying) {
            ctrl.pause()
        } else {
            val currentId = _state.value.currentTrack?.id
            if (currentId != null && (ctrl.playbackState == Player.STATE_IDLE || ctrl.currentMediaItem?.mediaId != currentId)) {
                loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
            } else {
                if (ctrl.playbackState == Player.STATE_ENDED) {
                    ctrl.seekTo(0L)
                    _positionMs.value = 0L
                }
                ctrl.play()
            }
        }
    }

    fun skipNext(autoAdvance: Boolean = false) {
        val current = _state.value
        val size = current.queue.size
        if (size == 0) {
            if (current.isRoaming && !current.roamingFetching) {
                startRoaming(current.roamingScene)
            }
            return
        }
        recordCurrentAsPlayed()
        if (current.isRoaming) {
            if (current.currentIndex + 1 < size) {
                _state.update { it.copy(currentIndex = current.currentIndex + 1, lastSkipDirection = 1f, errorMsg = "") }
                loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
                maybeAppendRoamingQueue()
            } else {
                startRoaming(current.roamingScene)
            }
            return
        }
        val nextIdx = computeNextIndex(current, autoAdvance)
        _state.update { it.copy(currentIndex = nextIdx, lastSkipDirection = 1f, errorMsg = "") }
        loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
    }

    fun skipPrevious() {
        val current = _state.value
        val size = current.queue.size
        if (size == 0) return
        val prevIdx = if (current.currentIndex <= 0) size - 1 else current.currentIndex - 1
        _state.update { it.copy(currentIndex = prevIdx, lastSkipDirection = -1f, errorMsg = "") }
        loadAndPlayCurrent(candidateRank = 0, forceLxCandidate = false, resetFailoverState = true)
    }

    fun cyclePlayMode() {
        _state.update { current ->
            val next = when (current.playMode) {
                PlayMode.LIST_LOOP -> PlayMode.SINGLE_LOOP
                PlayMode.SINGLE_LOOP -> PlayMode.SHUFFLE
                PlayMode.SHUFFLE -> PlayMode.LIST_LOOP
            }
            current.copy(playMode = next)
        }
    }

    fun cycleEqPreset() {
        val next = _state.value.eqPreset.next()
        _state.update { it.copy(eqPreset = next) }
        eqCallback?.invoke(next)
    }

    fun seekTo(positionMs: Long) {
        val ctrl = controller ?: return
        val currentId = _state.value.currentTrack?.id ?: return
        if (ctrl.currentMediaItem?.mediaId != currentId) return
        val maxDur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val target = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        ctrl.seekTo(target)
        _positionMs.value = target
    }

    fun seekBy(deltaMs: Long) {
        val curPos = controller?.currentPosition ?: _positionMs.value
        seekTo((curPos + deltaMs).coerceAtLeast(0L))
    }

    /**
     * 高性能进度同步：仅更新独立的 `positionMs` Flow，绝不触碰 `PlaybackState`（除非时长或播放态真实变化）！
     */
    fun syncPosition() {
        val ctrl = controller ?: return
        val cur = _state.value
        val currentTrackId = cur.currentTrack?.id.orEmpty()
        if (currentTrackId.isBlank() || ctrl.currentMediaItem?.mediaId != currentTrackId) {
            return
        }
        val pos = ctrl.currentPosition.coerceAtLeast(0L)
        if (_positionMs.value != pos) {
            _positionMs.value = pos
        }
        val dur = ctrl.duration.takeIf { it > 0L } ?: cur.durationMs
        val playing = ctrl.isPlaying
        if (dur != cur.durationMs || playing != cur.isPlaying) {
            _state.update { it.copy(durationMs = dur, isPlaying = playing) }
        }
        if (playing && pos >= 15_000L && prefetchedForTrackId != currentTrackId) {
            prefetchedForTrackId = currentTrackId
            triggerNextTrackPrefetch()
        }
    }

    fun retryCurrent() {
        LxSourceManager.clearCooldowns()
        val cur = _state.value
        if (cur.currentTrack != null) {
            loadAndPlayCurrent(candidateRank = cur.candidateRank, forceLxCandidate = false, resetFailoverState = true)
        } else if (cur.isRoaming) {
            startRoaming(cur.roamingScene)
        }
    }

    fun stopAndReset() {
        prepareJob?.cancel()
        lyricsJob?.cancel()
        prefetchJob?.cancel()
        roamingJob?.cancel()
        cancelSleepTimer()
        prefetchedForTrackId = ""
        lastCachePrefix = ""
        activeLxSourceId = ""
        activeLxPlatform = ""
        activeLxQuality = ""
        activeTrackEverReady = false
        directFailoverCount = 0
        failedSourceQualitiesForTrack.clear()
        pendingMediaItem = null
        playedHistory.clear()
        controller?.stop()
        controller?.clearMediaItems()
        _positionMs.value = 0L
        _state.value = PlaybackState(eqPreset = _state.value.eqPreset, playbackSpeed = _state.value.playbackSpeed)
    }

    private fun recordCurrentAsPlayed() {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        if (track.id.isBlank() || track.isLxTrack() || track.id.startsWith(LOCAL_URI_PREFIX)) return
        val durSec = (cur.durationMs / 1000L).coerceAtLeast(0L)
        playedHistory.addLast(
            PlayedMediaRecord(
                mediaId = track.id,
                durationSeconds = durSec,
                playedMs = _positionMs.value.coerceAtLeast(0L),
            )
        )
        while (playedHistory.size > 30) {
            playedHistory.removeFirst()
        }
    }

    private fun maybeAppendRoamingQueue() {
        val cur = _state.value
        if (!cur.isRoaming || cur.roamingFetching) return
        if (cur.queue.size - 1 - cur.currentIndex > 2) return
        val scene = cur.roamingScene
        _state.update { it.copy(roamingFetching = true) }
        roamingJob = scope.launch {
            val recentPlayed = playedHistory.toList() + cur.queue.takeLast(10).map {
                PlayedMediaRecord(it.id, (it.durationMs / 1000L).coerceAtLeast(0L), 0L)
            }
            val page = withContext(Dispatchers.IO) {
                NativeBridge.fetchRoamingTracks(
                    sceneModeId = scene.sceneModeId,
                    subQueueType = scene.subQueueType,
                    played = recentPlayed,
                )
            }
            _state.update { stateNow ->
                if (!stateNow.isRoaming || stateNow.roamingScene != scene) {
                    stateNow.copy(roamingFetching = false)
                } else if (page.ok && page.tracks.isNotEmpty()) {
                    val existing = stateNow.queue.map { it.id }.toHashSet()
                    val fresh = page.tracks.filter { it.id.isNotBlank() && it.id !in existing }
                    val merged = (stateNow.queue + fresh).takeLast(60)
                    val trimmedCount = (stateNow.queue.size + fresh.size) - merged.size
                    val adjustedIndex = (stateNow.currentIndex - trimmedCount).coerceIn(0, (merged.lastIndex).coerceAtLeast(0))
                    stateNow.copy(
                        queue = merged,
                        currentIndex = adjustedIndex,
                        roamingFetching = false,
                    )
                } else {
                    stateNow.copy(roamingFetching = false)
                }
            }
        }
    }

    private fun computeNextIndex(current: PlaybackState, autoAdvance: Boolean): Int {
        val size = current.queue.size
        if (size == 0) return -1
        return when {
            autoAdvance && current.playMode == PlayMode.SINGLE_LOOP -> current.currentIndex.coerceIn(0, size - 1)
            current.playMode == PlayMode.SHUFFLE && size > 1 -> {
                var candidate = Random.nextInt(size)
                if (candidate == current.currentIndex) {
                    candidate = (candidate + 1) % size
                }
                candidate
            }
            else -> (current.currentIndex + 1) % size
        }
    }

    private fun triggerNextTrackPrefetch() {
        val current = _state.value
        if (current.queue.size <= 1) return
        if (!current.isRoaming && current.playMode == PlayMode.SINGLE_LOOP) return
        val nextIdx = (current.currentIndex + 1) % current.queue.size
        val nextTrack = current.queue.getOrNull(nextIdx) ?: return
        if (nextTrack.id == current.currentTrack?.id || nextTrack.isLxTrack() || nextTrack.id.startsWith(LOCAL_URI_PREFIX)) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            NativeBridge.prefetchTrack(nextTrack.id)
            NativeBridge.getLyrics(nextTrack.id)
        }
    }

    private fun loadAndPlayCurrent(
        candidateRank: Int,
        forceLxCandidate: Boolean,
        resetFailoverState: Boolean,
    ) {
        val track = _state.value.currentTrack ?: return
        appContext?.let { ensureConnected(it) }
        prepareJob?.cancel()
        if (resetFailoverState) {
            lyricsJob?.cancel()
            failedSourceQualitiesForTrack.clear()
            directFailoverCount = 0
        }
        activeTrackEverReady = false
        activeLxSourceId = ""
        activeLxPlatform = ""
        activeLxQuality = ""
        activeForceLxCandidate = forceLxCandidate
        prefetchedForTrackId = ""
        controller?.pause()
        _positionMs.value = 0L

        val initialDurationMs = if (track.durationMs > 0L) track.durationMs else 0L
        _state.update {
            it.copy(
                isPlaying = false,
                isPreparing = true,
                isBuffering = false,
                durationMs = initialDurationMs,
                audioInfo = null,
                realSampleRateHz = 0,
                realBitrateBps = 0,
                audioDecoderLabel = "",
                lyrics = if (resetFailoverState) emptyList() else it.lyrics,
                lyricsLoading = if (resetFailoverState) true else it.lyricsLoading,
                errorMsg = "",
                candidateRank = candidateRank,
            )
        }

        val failedSnapshot = failedSourceQualitiesForTrack.toSet()
        prepareJob = scope.launch {
            val (prepared, candCount) = withContext(Dispatchers.IO) {
                resolveTrackAudioSmart(track, candidateRank, forceLxCandidate, failedSnapshot)
            }
            if (_state.value.currentTrack?.id != track.id) return@launch
            if (!prepared.ok || prepared.playUri.isBlank()) {
                _state.update {
                    it.copy(
                        isPreparing = false,
                        isPlaying = false,
                        candidateCount = candCount,
                        errorMsg = prepared.error.ifBlank { "音频准备失败，点播放重试" },
                    )
                }
                return@launch
            }
            val resolvedDurMs = if (prepared.durationSec > 1.0) {
                (prepared.durationSec * 1000.0).toLong()
            } else {
                _state.value.durationMs
            }
            _state.update {
                it.copy(
                    isPreparing = false,
                    audioInfo = prepared,
                    durationMs = resolvedDurMs,
                    candidateCount = candCount,
                    errorMsg = "",
                )
            }

            val metadataBuilder = MediaMetadata.Builder()
                .setTitle(track.name)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
            if (track.cover.isNotBlank() && track.cover.startsWith("http")) {
                val secureCover = if (track.cover.startsWith("http://")) {
                    "https://" + track.cover.removePrefix("http://")
                } else {
                    track.cover
                }
                metadataBuilder.setArtworkUri(Uri.parse(secureCover))
            }

            val mediaItem = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(Uri.parse(prepared.playUri))
                .setMediaMetadata(metadataBuilder.build())
                .build()

            val ctrl = controller
            if (ctrl != null) {
                startMediaItemOnController(ctrl, mediaItem)
            } else {
                pendingMediaItem = mediaItem
            }
        }

        if (resetFailoverState) {
            lyricsJob = scope.launch {
                val lines = withContext(Dispatchers.IO) { resolveTrackLyricsSmart(track) }
                if (_state.value.currentTrack?.id == track.id) {
                    _state.update {
                        it.copy(
                            lyrics = lines,
                            lyricsLoading = false,
                        )
                    }
                }
            }
        }
    }

    private fun resolveTrackAudioSmart(
        track: TrackItem,
        candidateRank: Int,
        forceLxCandidate: Boolean,
        failedSourceQualities: Set<String>,
    ): Pair<PreparedAudio, Int> {
        if (track.id.startsWith(LOCAL_URI_PREFIX)) {
            val rawUri = track.id.removePrefix(LOCAL_URI_PREFIX)
            val ext = rawUri.substringAfterLast('.', "mp3").lowercase().take(5)
            return PreparedAudio(
                ok = true,
                trackId = track.id,
                playUri = rawUri,
                format = ext,
                quality = "local",
                durationSec = if (track.durationMs > 0L) track.durationMs / 1000.0 else 0.0,
                isLossless = ext == "flac" || ext == "wav",
                isDirect = true,
                fromCache = true,
                sourceLabel = "本地音乐",
            ) to 0
        }

        val isDownloaded = track.id in DownloadManager.state.value.downloadedIds
        if (isDownloaded && !forceLxCandidate) {
            val offline = NativeBridge.prepareTrackAudio(track.id)
            if (offline.ok && offline.playUri.isNotBlank()) {
                lastCachePrefix = track.id
                return offline to LxTrackMatcher.getCachedCandidates(track.id).size
            }
        }

        val lxDeadlineMs = System.currentTimeMillis() + LX_GLOBAL_BUDGET_MS

        if (track.isLxTrack()) {
            val meta = track.parseLxMeta()
            if (meta == null) {
                return PreparedAudio(ok = false, trackId = track.id, error = "落雪曲目元数据无效") to 0
            }
            val directRes = resolveViaLxDirect(
                trackId = track.id,
                meta = meta,
                durationMs = track.durationMs,
                failedSourceQualities = failedSourceQualities,
                deadlineMs = lxDeadlineMs,
            )
            if (directRes.ok && directRes.playUri.isNotBlank()) {
                return directRes to 1
            }
            val remainingMs = lxDeadlineMs - System.currentTimeMillis()
            val hasHealthySource = LxSourceManager.state.value.enabledSources().any { !LxSourceManager.isInCooldown(it.id) }
            if (remainingMs > 2500L && hasHealthySource) {
                val otherPlatforms = LxSourceManager.activePlatformCodes().filterNot { it.equals(meta.platform, ignoreCase = true) }
                if (otherPlatforms.isNotEmpty()) {
                    val fallbackMatch = LxTrackMatcher.matchTrack(
                        sodaTrackId = "",
                        name = track.name,
                        artist = track.artist,
                        durationMs = track.durationMs,
                        allowedPlatforms = otherPlatforms,
                        candidateRank = 0,
                        forceRefresh = true,
                    )
                    for (altMeta in fallbackMatch.candidates) {
                        if (System.currentTimeMillis() >= lxDeadlineMs) break
                        val altAudio = resolveViaLxDirect(
                            trackId = track.id,
                            meta = altMeta,
                            durationMs = altMeta.durationMs.takeIf { it > 0L } ?: track.durationMs,
                            failedSourceQualities = failedSourceQualities,
                            deadlineMs = lxDeadlineMs,
                        )
                        if (altAudio.ok && altAudio.playUri.isNotBlank()) {
                            return altAudio to (fallbackMatch.candidates.size + 1)
                        }
                    }
                }
            }
            return directRes to 1
        }

        val policy = LxSourceManager.state.value.routePolicy
        val canUseLx = LxSourceManager.hasActiveSources() && policy != LxRoutePolicy.SODA_ONLY

        if (forceLxCandidate || (canUseLx && policy == LxRoutePolicy.LX_FIRST)) {
            val (lxAudio, candCount) = tryResolveSodaViaLxMultiCandidate(
                track = track,
                startRank = candidateRank,
                pinChoice = forceLxCandidate,
                failedSourceQualities = failedSourceQualities,
                deadlineMs = lxDeadlineMs,
            )
            if (lxAudio.ok && lxAudio.playUri.isNotBlank()) {
                return lxAudio to candCount
            }
            if (forceLxCandidate) {
                return lxAudio to candCount
            }
            val fallback = NativeBridge.prepareTrackAudio(track.id)
            lastCachePrefix = track.id
            activeLxSourceId = ""
            return fallback to candCount
        }

        val sodaAudio = NativeBridge.prepareTrackAudio(track.id)
        lastCachePrefix = track.id
        if (!canUseLx) {
            return sodaAudio to 0
        }
        val needLxFallback = !sodaAudio.ok || sodaAudio.playUri.isBlank() || sodaAudio.isPreview
        if (!needLxFallback) {
            return sodaAudio to LxTrackMatcher.getCachedCandidates(track.id).size
        }

        val (lxAudio, candCount) = tryResolveSodaViaLxMultiCandidate(
            track = track,
            startRank = candidateRank,
            pinChoice = false,
            failedSourceQualities = failedSourceQualities,
            deadlineMs = lxDeadlineMs,
        )
        if (lxAudio.ok && lxAudio.playUri.isNotBlank()) {
            return lxAudio to candCount
        }
        activeLxSourceId = ""
        return if (sodaAudio.ok && sodaAudio.playUri.isNotBlank()) {
            sodaAudio to candCount
        } else {
            lxAudio to candCount
        }
    }

    private fun tryResolveSodaViaLxMultiCandidate(
        track: TrackItem,
        startRank: Int,
        pinChoice: Boolean,
        failedSourceQualities: Set<String>,
        deadlineMs: Long,
    ): Pair<PreparedAudio, Int> {
        val enabledSources = LxSourceManager.state.value.enabledSources()
        if (enabledSources.isEmpty()) {
            return PreparedAudio(ok = false, trackId = track.id, error = "未启用支持播歌的落雪音源") to 0
        }
        if (enabledSources.all { LxSourceManager.isInCooldown(it.id) }) {
            return PreparedAudio(ok = false, trackId = track.id, error = "落雪音源均冷却中（已秒切回退）") to 0
        }

        val allowed = LxSourceManager.activePlatformCodes()
        if (allowed.isEmpty()) {
            return PreparedAudio(ok = false, trackId = track.id, error = "未启用支持播歌的落雪音源") to 0
        }
        val match = LxTrackMatcher.matchTrack(
            sodaTrackId = track.id,
            name = track.name,
            artist = track.artist,
            durationMs = track.durationMs,
            allowedPlatforms = allowed,
            candidateRank = startRank,
            forceRefresh = false,
        )
        if (match.candidates.isEmpty()) {
            return PreparedAudio(ok = false, trackId = track.id, error = "落雪跨平台未匹配到同版原曲") to 0
        }

        val order = buildList {
            val firstIdx = startRank.coerceIn(0, match.candidates.lastIndex)
            add(match.candidates[firstIdx])
            for (i in match.candidates.indices) {
                if (i != firstIdx) add(match.candidates[i])
            }
        }

        var lastAudio = PreparedAudio(ok = false, trackId = track.id, error = "所有落雪候选均无法播放")
        for (cand in order) {
            if (System.currentTimeMillis() >= deadlineMs) break
            if (LxSourceManager.state.value.enabledSources().all { LxSourceManager.isInCooldown(it.id) }) break
            val audio = resolveViaLxDirect(
                trackId = track.id,
                meta = cand,
                durationMs = cand.durationMs.takeIf { it > 0L } ?: track.durationMs,
                failedSourceQualities = failedSourceQualities,
                deadlineMs = deadlineMs,
            )
            if (audio.ok && audio.playUri.isNotBlank()) {
                if (pinChoice) {
                    LxTrackMatcher.pinCandidate(track.id, cand)
                }
                return audio to match.candidates.size
            }
            lastAudio = audio
        }
        return lastAudio to match.candidates.size
    }

    private fun resolveViaLxDirect(
        trackId: String,
        meta: LxTrackMeta,
        durationMs: Long,
        failedSourceQualities: Set<String>,
        deadlineMs: Long,
    ): PreparedAudio {
        val resolved = LxSourceManager.resolveDirectMusicUrl(
            meta = meta,
            preferredQualityKey = preferredQualityKey,
            failedSourceQualities = failedSourceQualities,
            deadlineMs = deadlineMs,
        )
        if (!resolved.ok || resolved.url.isBlank()) {
            return PreparedAudio(
                ok = false,
                trackId = trackId,
                error = resolved.error.ifBlank { "落雪音源解析失败" },
            )
        }
        activeLxSourceId = resolved.sourceId
        activeLxPlatform = resolved.platform
        activeLxQuality = resolved.quality
        lastCachePrefix = ""

        val platformShort = LxPlatform.labelOf(resolved.platform)
        val label = "落雪 · $platformShort ${resolved.quality}"
        return PreparedAudio(
            ok = true,
            trackId = trackId,
            playUri = resolved.url,
            format = resolved.format,
            quality = resolved.quality,
            bitrate = resolved.bitrate,
            durationSec = if (durationMs > 0L) durationMs / 1000.0 else 0.0,
            isPreview = false,
            isLossless = resolved.isLossless,
            isDirect = true,
            note = "直连音源: ${resolved.sourceName}",
            fromCache = false,
            sourceLabel = label,
        )
    }

    private fun resolveTrackLyricsSmart(track: TrackItem): List<LyricLine> {
        if (track.id.startsWith(LOCAL_URI_PREFIX)) return emptyList()
        val localOrSoda = if (!track.isLxTrack() || track.id in DownloadManager.state.value.downloadedIds) {
            NativeBridge.getLyrics(track.id)
        } else {
            null
        }
        if (localOrSoda != null && localOrSoda.ok && localOrSoda.lines.isNotEmpty()) {
            return localOrSoda.lines
        }
        if (track.isLxTrack()) {
            val meta = track.parseLxMeta() ?: return emptyList()
            val raw = LxSearchClient.fetchPlatformLyrics(meta)
            if (raw.isNotBlank()) {
                val parsed = NativeBridge.parseLyricsText(raw, track.id)
                if (parsed.ok) return parsed.lines
            }
        }
        return emptyList()
    }

    private fun startMediaItemOnController(ctrl: MediaController, mediaItem: MediaItem) {
        ctrl.setPlaybackSpeed(_state.value.playbackSpeed)
        ctrl.setMediaItem(mediaItem)
        ctrl.prepare()
        ctrl.play()
    }
}
