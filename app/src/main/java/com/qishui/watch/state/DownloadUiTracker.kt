package com.qishui.watch.state

import com.qishui.watch.bridge.TrackItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FailedDownloadEntry(
    val track: TrackItem,
    val reason: String,
)

data class DownloadUiTrackerState(
    val trackMetaById: Map<String, TrackItem> = emptyMap(),
    val failedEntries: List<FailedDownloadEntry> = emptyList(),
)

/**
 * UI 侧轻量下载元数据与失败重试追踪器：
 * 在不改动底层 DownloadManager 实现的前提下，为下载页提供真实曲目名展示与失败项一键重试。
 */
object DownloadUiTracker {
    private val _state = MutableStateFlow(DownloadUiTrackerState())
    val state: StateFlow<DownloadUiTrackerState> = _state.asStateFlow()

    @Synchronized
    fun recordEnqueued(track: TrackItem) {
        val cur = _state.value
        val nextMap = LinkedHashMap(cur.trackMetaById)
        nextMap[track.id] = track
        while (nextMap.size > 60) {
            val oldest = nextMap.keys.firstOrNull() ?: break
            nextMap.remove(oldest)
        }
        val nextFailed = cur.failedEntries.filterNot { it.track.id == track.id }
        _state.value = DownloadUiTrackerState(trackMetaById = nextMap, failedEntries = nextFailed)
    }

    @Synchronized
    fun handleEnqueueCallback(track: TrackItem, message: String) {
        val lower = message.lowercase()
        val isFail = message.contains("失败") || message.contains("错误") || message.contains("无法") ||
            message.contains("超时") || lower.contains("error") || lower.contains("fail")
        if (isFail) {
            val cur = _state.value
            val filtered = cur.failedEntries.filterNot { it.track.id == track.id }
            _state.value = cur.copy(
                failedEntries = (listOf(FailedDownloadEntry(track, message)) + filtered).take(15),
            )
        } else if (message.contains("完成") || message.contains("已离线")) {
            clearFailure(track.id)
        }
    }

    @Synchronized
    fun clearFailure(trackId: String) {
        val cur = _state.value
        val filtered = cur.failedEntries.filterNot { it.track.id == trackId }
        if (filtered.size != cur.failedEntries.size) {
            _state.value = cur.copy(failedEntries = filtered)
        }
    }

    @Synchronized
    fun syncDownloaded(downloadedIds: Set<String>) {
        val cur = _state.value
        val filtered = cur.failedEntries.filterNot { it.track.id in downloadedIds }
        if (filtered.size != cur.failedEntries.size) {
            _state.value = cur.copy(failedEntries = filtered)
        }
    }
}
