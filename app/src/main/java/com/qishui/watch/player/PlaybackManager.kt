package com.qishui.watch.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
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
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val ctrl = controller
            val dur = ctrl?.duration?.takeIf { it > 0L } ?: _state.value.durationMs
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
                errorMsg = "",
            )
        }
        loadAndPlayCurrent()
    }

    /**
     * 启动汽水「私人漫游」无线电台（支持指定官方场景，自动无限续拉队列）
     */
    fun startRoaming(scene: FeedScene = LibraryStateStore.selectedRoamingScene) {
        LibraryStateStore.selectedRoamingScene = scene
        roamingJob?.cancel()
        prepareJob?.cancel()
        lyricsJob?.cancel()

        _state.update {
            it.copy(
                isRoaming = true,
                roamingScene = scene,
                roamingFetching = true,
                isPreparing = true,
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
        recordCurrentAsPlayed()
        _state.update { it.copy(currentIndex = index, errorMsg = "") }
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
            if (ctrl.playbackState == Player.STATE_IDLE && _state.value.currentTrack != null) {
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
                _state.update { it.copy(currentIndex = current.currentIndex + 1, errorMsg = "") }
                loadAndPlayCurrent()
                maybeAppendRoamingQueue()
            } else {
                // 已在漫游队尾：直接拉取下一批新歌无缝续播
                startRoaming(current.roamingScene)
            }
            return
        }

        val nextIdx = computeNextIndex(current, autoAdvance)
        _state.update { it.copy(currentIndex = nextIdx, errorMsg = "") }
        loadAndPlayCurrent()
    }

    fun skipPrevious() {
        val current = _state.value
        val size = current.queue.size
        if (size == 0) return

        val prevIdx = if (current.currentIndex <= 0) size - 1 else current.currentIndex - 1
        _state.update { it.copy(currentIndex = prevIdx, errorMsg = "") }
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
        val maxDur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val target = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        ctrl.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun syncPosition() {
        val ctrl = controller ?: return
        val pos = ctrl.currentPosition.coerceAtLeast(0L)
        val dur = ctrl.duration.takeIf { it > 0L } ?: _state.value.durationMs
        val currentTrackId = _state.value.currentTrack?.id.orEmpty()

        _state.update {
            it.copy(
                positionMs = pos,
                durationMs = dur,
                isPlaying = ctrl.isPlaying,
            )
        }

        if (ctrl.isPlaying && pos >= 15_000L && currentTrackId.isNotBlank() && prefetchedForTrackId != currentTrackId) {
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

        val initialDurationMs = if (track.durationMs > 0L) track.durationMs else 0L

        _state.update {
            it.copy(
                isPreparing = true,
                isBuffering = false,
                positionMs = 0L,
                durationMs = initialDurationMs,
                audioInfo = null,
                lyrics = emptyList(),
                lyricsLoading = true,
                errorMsg = "",
            )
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
    }

    private fun startMediaItemOnController(ctrl: MediaController, mediaItem: MediaItem) {
        ctrl.setMediaItem(mediaItem)
        ctrl.prepare()
        ctrl.play()
    }
}
