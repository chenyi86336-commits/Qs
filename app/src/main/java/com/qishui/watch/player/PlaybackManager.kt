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
import com.qishui.watch.bridge.LyricLine
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PreparedAudio
import com.qishui.watch.bridge.TrackItem
import java.io.File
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

enum class PlayMode(val label: String) {
    LIST_LOOP("列表循环"),
    SINGLE_LOOP("单曲循环"),
    SHUFFLE("随机播放"),
}

data class PlaybackState(
    val queue: List<TrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val playMode: PlayMode = PlayMode.LIST_LOOP,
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
    private var pendingMediaItem: MediaItem? = null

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
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIndex,
                errorMsg = "",
            )
        }
        loadAndPlayCurrent()
    }

    fun togglePlayPause() {
        val ctrl = controller
        if (ctrl == null) {
            appContext?.let { ensureConnected(it) }
            if (_state.value.currentTrack != null && !_state.value.isPreparing) {
                loadAndPlayCurrent()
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
        if (size == 0) return

        val nextIdx = when {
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
        _state.update {
            it.copy(
                positionMs = pos,
                durationMs = dur,
                isPlaying = ctrl.isPlaying,
            )
        }
    }

    fun retryCurrent() {
        if (_state.value.currentTrack != null) {
            loadAndPlayCurrent()
        }
    }

    fun stopAndReset() {
        prepareJob?.cancel()
        lyricsJob?.cancel()
        pendingMediaItem = null
        controller?.stop()
        controller?.clearMediaItems()
        _state.value = PlaybackState()
    }

    private fun loadAndPlayCurrent() {
        val track = _state.value.currentTrack ?: return
        appContext?.let { ensureConnected(it) }

        prepareJob?.cancel()
        lyricsJob?.cancel()

        val initialDuration = if (track.durationMs > 36000L) track.durationMs else track.durationMs * 1000L

        _state.update {
            it.copy(
                isPreparing = true,
                isBuffering = false,
                positionMs = 0L,
                durationMs = initialDuration.coerceAtLeast(0L),
                audioInfo = null,
                lyrics = emptyList(),
                lyricsLoading = true,
                errorMsg = "",
            )
        }

        // 并行拉取并解析当前曲目歌词（不阻塞音频起播）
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

        // 拉取并本地解密当前音频流
        prepareJob = scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                NativeBridge.prepareTrackAudio(track.id)
            }
            if (_state.value.currentTrack?.id != track.id) return@launch

            if (!prepared.ok || prepared.filePath.isBlank()) {
                _state.update {
                    it.copy(
                        isPreparing = false,
                        isPlaying = false,
                        errorMsg = prepared.error.ifBlank { "音频准备失败，请重试" },
                    )
                }
                return@launch
            }

            val file = File(prepared.filePath)
            if (!file.isFile || file.length() <= 0L) {
                _state.update {
                    it.copy(
                        isPreparing = false,
                        isPlaying = false,
                        errorMsg = "本地解密音频文件缺失",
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
                .setUri(Uri.fromFile(file))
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
