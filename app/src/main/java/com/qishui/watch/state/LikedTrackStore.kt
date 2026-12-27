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
 * v6 轻量红心同步器：
 * 1. 启动瞬间读本地 liked_ids.json（零网络阻塞），再异步发 1 次轻量请求拉取最近 50 条增量；
 * 2. 彻底砍掉 503 首全量扫描；用户浏览「我喜欢的音乐」时零额外网络成本自动增量补全本地表；
 * 3. 点击红心 0 延迟乐观亮灯 + 异步写云端，失败自动回滚。
 */
object LikedTrackStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _likedIds = MutableStateFlow<Set<String>>(emptySet())
    val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private var warmedUp = false

    fun warmUp(playlists: List<PlaylistItem>) {
        LibraryStateStore.detectLikedPlaylistId(playlists)
        if (warmedUp) return
        warmedUp = true

        scope.launch {
            // 第一步：零延迟加载本地持久化红心缓存
            val local = withContext(Dispatchers.IO) {
                NativeBridge.getLikedTrackIds(syncRemote = false)
            }
            if (local.ok && local.ids.isNotEmpty()) {
                _likedIds.update { it + local.ids }
            }

            // 第二步：单次轻量拉取最近 50 条收藏记录合并，不再全量扫描 503 首
            val remote = withContext(Dispatchers.IO) {
                NativeBridge.getLikedTrackIds(syncRemote = true)
            }
            if (remote.ok && remote.ids.isNotEmpty()) {
                _likedIds.update { it + remote.ids }
            }
        }
    }

    fun recordKnownLikedTracks(tracks: List<TrackItem>) {
        if (tracks.isEmpty()) return
        val newIds = tracks.mapNotNull { it.id.trim().takeIf { s -> s.isNotEmpty() } }
        if (newIds.isEmpty()) return
        _likedIds.update { it + newIds }
        scope.launch(Dispatchers.IO) {
            NativeBridge.mergeLocalLikedIds(newIds)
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

        _likedIds.update { current ->
            if (targetLiked) current + id else current - id
        }
        onFeedback(if (targetLiked) "已加入我喜欢" else "已取消喜欢")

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
