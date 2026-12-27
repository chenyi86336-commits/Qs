package com.qishui.watch.state

import com.qishui.watch.bridge.DownloadOneResult
import com.qishui.watch.bridge.DownloadedTrackItem
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.lx.LxRoutePolicy
import com.qishui.watch.lx.LxSearchClient
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.lx.LxTrackMatcher
import com.qishui.watch.player.PlaybackManager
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

data class DownloadManagerState(
    val tracks: List<DownloadedTrackItem> = emptyList(),
    val downloadedIds: Set<String> = emptySet(),
    val queuedIds: Set<String> = emptySet(),
    val activeTrackId: String? = null,
    val totalBytes: Long = 0L,
    val statusNote: String = "",
) {
    fun formattedTotalSize(): String {
        val mb = totalBytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) "%.1f MB".format(mb) else "${totalBytes / 1024L} KB"
    }
}

/**
 * 独立离线下载队列管理器（v8 双引擎合流）：
 * - 单线程串行静默下载，绝不抢占当前正在播歌的网络带宽；
 * - 落雪搜到的歌、以及汽水 VIP 自动换源后的完整版均可落盘至 downloads/ 并附带封面与逐字/LRC 歌词；
 * - 与播放缓存完全隔离，清理缓存绝不会误删已下载曲目。
 */
object DownloadManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(DownloadManagerState())
    val state: StateFlow<DownloadManagerState> = _state.asStateFlow()

    private val pendingQueue = ArrayDeque<TrackItem>()
    private var workerJob: Job? = null
    private var initialized = false

    fun refresh() {
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeBridge.getDownloadedTracks() }
            if (res.ok) {
                initialized = true
                _state.update {
                    it.copy(
                        tracks = res.tracks,
                        downloadedIds = res.tracks.map { t -> t.id }.toSet(),
                        totalBytes = res.totalBytes,
                    )
                }
            }
        }
    }

    fun ensureLoaded() {
        if (!initialized) {
            refresh()
        }
    }

    fun enqueueTrack(track: TrackItem, onFeedback: ((String) -> Unit)? = null) {
        val id = track.id.trim()
        if (id.isEmpty()) return
        val cur = _state.value
        if (id in cur.downloadedIds) {
            onFeedback?.invoke("已在离线库中")
            return
        }
        if (id == cur.activeTrackId || id in cur.queuedIds) {
            onFeedback?.invoke("已在下载队列中")
            return
        }
        pendingQueue.addLast(track)
        _state.update {
            it.copy(
                queuedIds = it.queuedIds + id,
                statusNote = "已加入下载: ${track.name}",
            )
        }
        onFeedback?.invoke("开始离线下载...")
        kickWorker()
    }

    fun enqueueBatch(tracks: List<TrackItem>, maxCount: Int = 20): Int {
        val cur = _state.value
        var added = 0
        for (track in tracks) {
            if (added >= maxCount) break
            val id = track.id.trim()
            if (id.isEmpty() || id in cur.downloadedIds || id == cur.activeTrackId || id in cur.queuedIds) {
                continue
            }
            if (pendingQueue.any { it.id == id }) continue
            pendingQueue.addLast(track)
            added += 1
        }
        if (added > 0) {
            _state.update {
                it.copy(
                    queuedIds = pendingQueue.map { t -> t.id }.toSet(),
                    statusNote = "已排队离线下载 $added 首",
                )
            }
            kickWorker()
        }
        return added
    }

    fun deleteTrack(trackId: String, onFeedback: ((String) -> Unit)? = null) {
        val id = trackId.trim()
        if (id.isEmpty()) return
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeBridge.deleteDownload(id) }
            if (res.ok) {
                refresh()
                onFeedback?.invoke("已移除离线文件")
            } else {
                onFeedback?.invoke(res.error.ifBlank { "删除失败" })
            }
        }
    }

    private fun kickWorker() {
        if (workerJob?.isActive == true) return
        workerJob = scope.launch {
            while (pendingQueue.isNotEmpty()) {
                val next = pendingQueue.removeFirst()
                _state.update {
                    it.copy(
                        activeTrackId = next.id,
                        queuedIds = pendingQueue.map { t -> t.id }.toSet(),
                        statusNote = "下载中: ${next.name}",
                    )
                }
                val res = withContext(Dispatchers.IO) { downloadOneSmart(next) }
                if (res.ok) {
                    val refreshed = withContext(Dispatchers.IO) { NativeBridge.getDownloadedTracks() }
                    _state.update {
                        it.copy(
                            tracks = if (refreshed.ok) refreshed.tracks else it.tracks,
                            downloadedIds = if (refreshed.ok) refreshed.tracks.map { t -> t.id }.toSet() else it.downloadedIds + next.id,
                            totalBytes = if (refreshed.ok) refreshed.totalBytes else it.totalBytes,
                            activeTrackId = null,
                            statusNote = "已离线保存: ${next.name}",
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            activeTrackId = null,
                            statusNote = res.error.ifBlank { "下载失败: ${next.name}" },
                        )
                    }
                }
            }
        }
    }

    private fun downloadOneSmart(track: TrackItem): DownloadOneResult {
        val preferredQuality = PlaybackManager.preferredQualityKey

        // 1. 落雪搜索曲目：通过 QuickJS 音源拿真实直链 + 平台歌词直接离线落盘
        if (track.isLxTrack()) {
            val meta = track.parseLxMeta()
                ?: return DownloadOneResult(ok = false, error = "落雪曲目元数据缺失")
            val resolved = LxSourceManager.resolveMusicUrl(meta, preferredQuality)
            if (!resolved.ok || resolved.url.isBlank()) {
                return DownloadOneResult(ok = false, error = resolved.error.ifBlank { "落雪音源取链失败" })
            }
            val rawLyrics = LxSearchClient.fetchPlatformLyrics(meta)
            return NativeBridge.downloadDirectTrack(
                track = track,
                audioUrl = resolved.url,
                headers = resolved.headers,
                format = resolved.format,
                quality = resolved.quality,
                bitrate = resolved.bitrate,
                isLossless = resolved.isLossless,
                rawLyrics = rawLyrics,
            )
        }

        // 2. 汽水曲目：根据策略在「落雪优先」或「VIP 自动换源」时先尝试落雪完整版，并附带汽水官方逐字歌词
        val policy = LxSourceManager.state.value.routePolicy
        val canUseLx = LxSourceManager.hasActiveSources() && policy != LxRoutePolicy.SODA_ONLY
        val shouldTryLxFirst = canUseLx && (policy == LxRoutePolicy.LX_FIRST || track.isVip)

        if (shouldTryLxFirst) {
            val matched = LxTrackMatcher.matchTrack(
                sodaTrackId = track.id,
                name = track.name,
                artist = track.artist,
                durationMs = track.durationMs,
                allowedPlatforms = LxSourceManager.activePlatformCodes(),
                candidateRank = 0,
            )
            val cand = matched.selected
            if (cand != null) {
                val resolved = LxSourceManager.resolveMusicUrl(cand, preferredQuality)
                if (resolved.ok && resolved.url.isNotBlank()) {
                    val directRes = NativeBridge.downloadDirectTrack(
                        track = track,
                        audioUrl = resolved.url,
                        headers = resolved.headers,
                        format = resolved.format,
                        quality = resolved.quality,
                        bitrate = resolved.bitrate,
                        isLossless = resolved.isLossless,
                        sodaTrackId = track.id,
                    )
                    if (directRes.ok) return directRes
                }
            }
        }

        // 3. 常规汽水官方下载
        return NativeBridge.downloadTrack(track)
    }
}
