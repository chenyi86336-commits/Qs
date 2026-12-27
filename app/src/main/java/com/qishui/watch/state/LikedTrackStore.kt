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
            val local = withContext(Dispatchers.IO) {
                NativeBridge.getLikedTrackIds(syncRemote = false)
            }
            if (local.ok && local.ids.isNotEmpty()) {
                _likedIds.update { it + local.ids }
            }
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
