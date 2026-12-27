package com.qishui.watch.state

import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.bridge.TrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 红心收藏内存表 + 乐观更新云端双向同步器：
 * 切歌 O(1) 判定红心状态，点击 0 延迟亮灯并异步同步至汽水云端，失败自动回滚。
 */
object LikedTrackStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _likedIds = MutableStateFlow<Set<String>>(emptySet())
    val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private var warmedUp = false

    fun warmUp(playlists: List<PlaylistItem>) {
        val likedPlId = LibraryStateStore.detectLikedPlaylistId(playlists)
        if (warmedUp && likedPlId.isBlank()) return
        warmedUp = true

        scope.launch {
            val res = withContext(Dispatchers.IO) {
                NativeBridge.getLikedTrackIds(likedPlId)
            }
            if (res.ok && res.ids.isNotEmpty()) {
                _likedIds.update { it + res.ids }
            }
        }
    }

    fun toggleLike(
        track: TrackItem,
        onFeedback: (String) -> Unit,
    ) {
        val id = track.id.trim()
        if (id.isEmpty()) return

        val wasLiked = id in _likedIds.value
        val targetLiked = !wasLiked

        // 1. 乐观更新：界面零延迟响应
        _likedIds.update { current ->
            if (targetLiked) current + id else current - id
        }
        onFeedback(if (targetLiked) "已加入我喜欢" else "已取消喜欢")

        // 2. 异步写云端，失败自动回滚
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                NativeBridge.setTrackLiked(id, targetLiked)
            }
            if (res.ok) {
                LibraryStateStore.syncLikedPlaylistCache(track, targetLiked)
            } else {
                _likedIds.update { current ->
                    if (wasLiked) current + id else current - id
                }
                onFeedback(res.error.ifBlank { "红心同步失败，请重试" })
            }
        }
    }

    fun clear() {
        warmedUp = false
        _likedIds.value = emptySet()
    }
}
