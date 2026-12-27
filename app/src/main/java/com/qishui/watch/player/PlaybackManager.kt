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
import com.qishui.watch.state.LibraryStateStore
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

data class PlaybackState(
    val queue: List<TrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val playMode: PlayMode = PlayMode.LIST_LOOP,
    val eqPreset: EqPreset = EqPreset.FLAT,
    val isRoaming: Boolean = false,
    val roamingScene: FeedScene = FeedScene.DEFAULT,
    val roamingFetching: Boolean = false,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val audioInfo: PreparedAudio? = null,
    val realSampleRateHz: Int = 0,
    val realBitrateBps: Int = 0,
    val audioDecoderLabel: String = "",
    /** 供 6 色 AGSL 流体背景执行切歌水墨波浪冲刷：+1f 下一首(右向左)，-1f 上一首(左向右)，0f 渐变 */
    val lastSkipDirection: Float = 0f,
    val lyrics: List<LyricLine> = emptyList(),
    val lyricsLoading: Boolean = false,
    val errorMsg: String = "",
) {
    val currentTrack: TrackItem?
        get() = queue.getOrNull(currentIndex)
}

object PlaybackManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var prepareJob: Job? = null
    private var lyricsJob: Job? = null
    private var prefetchJob: Job? = null
    private var roamingJob: Job? = null
    private var prefetchedForTrackId: String = ""
    private var pendingMediaItem: MediaItem? = null
    private var eqCallback: ((EqPreset) -> Unit)? = null

    private val playedHistory = ArrayDeque<PlayedMediaRecord>()

    fun bindServiceCallbacks(onEqChanged: (EqPreset) -> Unit) {
        eqCallback = onEqChanged
        onEqChanged(_state.value.eqPreset)
    }

    fun clearServiceCallbacks() {
        eqCallback = null
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val ctrl = controller
            val activeId = _state.value.currentTrack?.id
            if (activeId != null && ctrl?.currentMediaItem?.mediaId == activeId) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val ctrl = controller
            val activeId = _state.value.currentTrack?.id
            if (activeId == null || ctrl?.currentMediaItem?.mediaId != activeId) return

            val dur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = dur,
                )
            }
            if (playbackState == Player.STATE_ENDED) {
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
            _state.update {
                it.copy(
                    isPlaying = false,
                    isPreparing = false,
                    isBuffering = false,
                    errorMsg = "播放解码失败: ${error.errorCodeName}",
                )
            }
        }
    }

    private fun inferDecoderName(mime: String): String {
        return when {
            mime.contains("flac", ignoreCase = true) -> "c2.android.flac.decoder（软件解码）"
            mime.contains("mp4a", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> "c2.android.aac.decoder（软件解码）"
            mime.contains("mpeg", ignoreCase = true) || mime.contains("mp3", ignoreCase = true) -> "c2.android.mp3.decoder（软件解码）"
            mime.contains("opus", ignoreCase = true) -> "c2.android.opus.decoder（软件解码）"
            mime.contains("vorbis", ignoreCase = true) -> "c2.android.vorbis.decoder（软件解码）"
            mime.isNotBlank() -> mime
            else -> "Media3 AudioSink"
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
                    pendingMediaItem?.let { item ->
                        pendingMediaItem = null
                        startMediaItemOnController(ctrl, item)
                    }
                    syncPosition()
                }.onFailure { err ->
                    controllerFuture = null
                    _state.update {
                        it.copy(errorMsg = "后台播放服务连接失败: ${err.message}")
                    }
                }
            },
            ContextCompat.getMainExecutor(ctx),
        )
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
        loadAndPlayCurrent()
    }

    fun startRoaming(scene: FeedScene = LibraryStateStore.selectedRoamingScene) {
        LibraryStateStore.selectedRoamingScene = scene
        roamingJob?.cancel()
        prepareJob?.cancel()
        lyricsJob?.cancel()
        controller?.pause()

        _state.update {
            it.copy(
                isRoaming = true,
                roamingScene = scene,
                roamingFetching = true,
                isPreparing = true,
                isPlaying = false,
                positionMs = 0L,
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
                loadAndPlayCurrent()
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
        loadAndPlayCurrent()
        maybeAppendRoamingQueue()
    }

    fun togglePlayPause() {
        val ctrl = controller
        if (ctrl == null) {
            appContext?.let { ensureConnected(it) }
            if (_state.value.currentTrack != null && !_state.value.isPreparing) {
                loadAndPlayCurrent()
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
                loadAndPlayCurrent()
            } else {
                if (ctrl.playbackState == Player.STATE_ENDED) {
                    ctrl.seekTo(0L)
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
                _state.update {
                    it.copy(currentIndex = current.currentIndex + 1, lastSkipDirection = 1f, errorMsg = "")
                }
                loadAndPlayCurrent()
                maybeAppendRoamingQueue()
            } else {
                startRoaming(current.roamingScene)
            }
            return
        }

        val nextIdx = computeNextIndex(current, autoAdvance)
        _state.update { it.copy(currentIndex = nextIdx, lastSkipDirection = 1f, errorMsg = "") }
        loadAndPlayCurrent()
    }

    fun skipPrevious() {
        val current = _state.value
        val size = current.queue.size
        if (size == 0) return

        val prevIdx = if (current.currentIndex <= 0) size - 1 else current.currentIndex - 1
        _state.update { it.copy(currentIndex = prevIdx, lastSkipDirection = -1f, errorMsg = "") }
        loadAndPlayCurrent()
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
        _state.update { it.copy(positionMs = target) }
    }

    fun syncPosition() {
        val ctrl = controller ?: return
        val currentTrackId = _state.value.currentTrack?.id.orEmpty()
        // v6 防串台：未切到新曲目 mediaId 前禁止回写上一首进度
        if (currentTrackId.isBlank() || ctrl.currentMediaItem?.mediaId != currentTrackId) {
            return
        }

        val pos = ctrl.currentPosition.coerceAtLeast(0L)
        val dur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs

        _state.update {
            it.copy(
                positionMs = pos,
                durationMs = dur,
                isPlaying = ctrl.isPlaying,
            )
        }

        if (ctrl.isPlaying && pos >= 15_000L && prefetchedForTrackId != currentTrackId) {
            prefetchedForTrackId = currentTrackId
            triggerNextTrackPrefetch()
        }
    }

    fun retryCurrent() {
        val cur = _state.value
        if (cur.currentTrack != null) {
            loadAndPlayCurrent()
        } else if (cur.isRoaming) {
            startRoaming(cur.roamingScene)
        }
    }

    fun stopAndReset() {
        prepareJob?.cancel()
        lyricsJob?.cancel()
        prefetchJob?.cancel()
        roamingJob?.cancel()
        prefetchedForTrackId = ""
        pendingMediaItem = null
        playedHistory.clear()
        controller?.stop()
        controller?.clearMediaItems()
        _state.value = PlaybackState(eqPreset = _state.value.eqPreset)
    }

    private fun recordCurrentAsPlayed() {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        if (track.id.isBlank()) return
        val durSec = (cur.durationMs / 1000L).coerceAtLeast(0L)
        playedHistory.addLast(
            PlayedMediaRecord(
                mediaId = track.id,
                durationSeconds = durSec,
                playedMs = cur.positionMs.coerceAtLeast(0L),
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
        if (nextTrack.id == current.currentTrack?.id) return

        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            NativeBridge.prefetchTrack(nextTrack.id)
            NativeBridge.getLyrics(nextTrack.id)
        }
    }

    private fun loadAndPlayCurrent() {
        val track = _state.value.currentTrack ?: return
        appContext?.let { ensureConnected(it) }

        prepareJob?.cancel()
        lyricsJob?.cancel()
        prefetchedForTrackId = ""

        // v6 防串台：切歌瞬间立刻暂停旧曲，清空旧时间、旧音质、旧解码器信息
        controller?.pause()

        val initialDurationMs = if (track.durationMs > 0L) track.durationMs else 0L

        _state.update {
            it.copy(
                isPlaying = false,
                isPreparing = true,
                isBuffering = false,
                positionMs = 0L,
                durationMs = initialDurationMs,
                audioInfo = null,
                realSampleRateHz = 0,
                realBitrateBps = 0,
                audioDecoderLabel = "",
                lyrics = emptyList(),
                lyricsLoading = true,
                errorMsg = "",
            )
        }

        // 先启动音频取流（高优先级独占带宽），歌词紧随其后并行拉取
        prepareJob = scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                NativeBridge.prepareTrackAudio(track.id)
            }
            if (_state.value.currentTrack?.id != track.id) return@launch

            if (!prepared.ok || prepared.playUri.isBlank()) {
                _state.update {
                    it.copy(
                        isPreparing = false,
                        isPlaying = false,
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
                    errorMsg = "",
                )
            }

            val metadataBuilder = MediaMetadata.Builder()
                .setTitle(track.name)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)

            if (track.cover.isNotBlank()) {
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

        lyricsJob = scope.launch {
            val lrcRes = withContext(Dispatchers.IO) {
                NativeBridge.getLyrics(track.id)
            }
            if (_state.value.currentTrack?.id == track.id) {
                _state.update {
                    it.copy(
                        lyrics = if (lrcRes.ok) lrcRes.lines else emptyList(),
                        lyricsLoading = false,
                    )
                }
            }
        }
    }

    private fun startMediaItemOnController(ctrl: MediaController, mediaItem: MediaItem) {
        ctrl.setMediaItem(mediaItem)
        ctrl.prepare()
        ctrl.play()
    }
}
