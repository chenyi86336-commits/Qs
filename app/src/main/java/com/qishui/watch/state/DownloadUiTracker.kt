package com.qishui.watch.state

import com.qishui.watch.bridge.TrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FailedDownloadEntry(
    val track: TrackItem,
    val reason: String,
)

data class DownloadUiTrackerState(
    val trackMetaById: Map<String, TrackItem> = emptyMap(),
    val pendingQueue: List<TrackItem> = emptyList(),
    val failedEntries: List<FailedDownloadEntry> = emptyList(),
) {
    val pendingIds: Set<String>
        get() = pendingQueue.mapTo(HashSet()) { it.id }
}

object DownloadUiTracker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(DownloadUiTrackerState())
    val state: StateFlow<DownloadUiTrackerState> = _state.asStateFlow()

    @Volatile
    private var observerStarted = false

    @Volatile
    private var dispatching = false

    fun ensureObserving() {
        if (observerStarted) return
        synchronized(this) {
            if (observerStarted) return
            observerStarted = true
        }
        scope.launch {
            DownloadManager.state.collect { dlState ->
                syncDownloaded(dlState.downloadedIds)
                if (dlState.activeTrackId == null && dlState.queuedIds.isEmpty()) {
                    dispatching = false
                    pumpNext()
                }
            }
        }
    }

    @Synchronized
    fun enqueue(track: TrackItem, onFeedback: ((String) -> Unit)? = null) {
        ensureObserving()
        val dl = DownloadManager.state.value
        if (track.id in dl.downloadedIds) {
            onFeedback?.invoke("已在离线音乐中")
            return
        }
        val cur = _state.value
        val nextMap = LinkedHashMap(cur.trackMetaById)
        nextMap[track.id] = track
        while (nextMap.size > 80) {
            val oldest = nextMap.keys.firstOrNull() ?: break
            nextMap.remove(oldest)
        }
        val nextFailed = cur.failedEntries.filterNot { it.track.id == track.id }
        val alreadyActive = dl.activeTrackId == track.id || track.id in dl.queuedIds
        val alreadyPending = cur.pendingQueue.any { it.id == track.id }
        val nextPending = if (alreadyActive || alreadyPending) cur.pendingQueue else cur.pendingQueue + track

        _state.value = DownloadUiTrackerState(
            trackMetaById = nextMap,
            pendingQueue = nextPending,
            failedEntries = nextFailed,
        )
        if (alreadyActive || alreadyPending) {
            onFeedback?.invoke("已在下载队列中")
        } else {
            pumpNext(onFeedback)
        }
    }

    @Synchronized
    fun cancelQueued(trackId: String): Boolean {
        val cur = _state.value
        val filtered = cur.pendingQueue.filterNot { it.id == trackId }
        if (filtered.size == cur.pendingQueue.size) return false
        _state.value = cur.copy(pendingQueue = filtered)
        return true
    }

    @Synchronized
    fun clearPendingQueue(): Int {
        val cur = _state.value
        val count = cur.pendingQueue.size
        if (count == 0) return 0
        _state.value = cur.copy(pendingQueue = emptyList())
        return count
    }

    @Synchronized
    private fun pumpNext(onFeedback: ((String) -> Unit)? = null) {
        val dl = DownloadManager.state.value
        if (dispatching || dl.activeTrackId != null || dl.queuedIds.isNotEmpty()) {
            onFeedback?.invoke("已加入下载排队")
            return
        }
        val cur = _state.value
        val nextTrack = cur.pendingQueue.firstOrNull { it.id !in dl.downloadedIds } ?: run {
            if (cur.pendingQueue.isNotEmpty()) _state.value = cur.copy(pendingQueue = emptyList())
            return
        }
        val remaining = cur.pendingQueue.filterNot { it.id == nextTrack.id }
        _state.value = cur.copy(pendingQueue = remaining)
        dispatching = true
        DownloadManager.enqueueTrack(nextTrack) { msg ->
            handleEnqueueCallback(nextTrack, msg)
            onFeedback?.invoke(msg)
            val afterDl = DownloadManager.state.value
            if (afterDl.activeTrackId == null && afterDl.queuedIds.isEmpty()) {
                dispatching = false
                pumpNext()
            }
        }
    }

    @Synchronized
    fun recordEnqueued(track: TrackItem) {
        val cur = _state.value
        val nextMap = LinkedHashMap(cur.trackMetaById)
        nextMap[track.id] = track
        _state.value = cur.copy(trackMetaById = nextMap, failedEntries = cur.failedEntries.filterNot { it.track.id == track.id })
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
            dispatching = false
            pumpNext()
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
        val nextFailed = cur.failedEntries.filterNot { it.track.id in downloadedIds }
        val nextPending = cur.pendingQueue.filterNot { it.id in downloadedIds }
        if (nextFailed.size != cur.failedEntries.size || nextPending.size != cur.pendingQueue.size) {
            _state.value = cur.copy(failedEntries = nextFailed, pendingQueue = nextPending)
        }
    }
}
