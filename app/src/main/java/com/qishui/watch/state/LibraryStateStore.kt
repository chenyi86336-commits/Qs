package com.qishui.watch.state

import com.qishui.watch.bridge.FeedScene
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.bridge.TrackItem

data class CachedPlaylistTracks(
    val tracks: List<TrackItem> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
    val loaded: Boolean = false,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0,
)

object LibraryStateStore {
    var myPlaylists: List<PlaylistItem> = emptyList()
    var myPlaylistsLoaded: Boolean = false
    var myPlaylistsHasMore: Boolean = false
    var myPlaylistsNextCursor: String = ""
    var homeScrollIndex: Int = 0
    var homeScrollOffset: Int = 0

    var discoverRadios: List<PlaylistItem> = emptyList()
    var recommendPlaylists: List<PlaylistItem> = emptyList()
    var discoverLoaded: Boolean = false

    var feedScenes: List<FeedScene> = emptyList()
    var feedScenesLoaded: Boolean = false
    var selectedRoamingScene: FeedScene = FeedScene.DEFAULT

    var likedPlaylistId: String = ""

    // 双引擎左页搜索状态记忆（lx_all / soda / tx / wy / kw / kg / mg）
    var searchEngineKey: String = "lx_all"
    var searchQuery: String = ""
    var searchResults: List<TrackItem> = emptyList()

    private val playlistTracksMap = LinkedHashMap<String, CachedPlaylistTracks>()

    fun detectLikedPlaylistId(playlists: List<PlaylistItem>): String {
        val matched = playlists.firstOrNull { pl ->
            pl.name.contains("我喜欢") || pl.name.contains("喜欢的音乐") || pl.name.contains("喜欢")
        }
        if (matched != null) {
            likedPlaylistId = matched.id
        }
        return likedPlaylistId
    }

    fun isLikedPlaylist(playlistId: String, playlistName: String): Boolean {
        if (likedPlaylistId.isNotBlank() && playlistId == likedPlaylistId) return true
        return playlistName.contains("我喜欢") || playlistName.contains("喜欢的音乐")
    }

    fun getPlaylistTracks(playlistId: String): CachedPlaylistTracks {
        return playlistTracksMap[playlistId] ?: CachedPlaylistTracks()
    }

    fun updatePlaylistTracks(playlistId: String, state: CachedPlaylistTracks) {
        if (playlistTracksMap.size >= 12 && !playlistTracksMap.containsKey(playlistId)) {
            val oldest = playlistTracksMap.keys.firstOrNull()
            if (oldest != null) {
                playlistTracksMap.remove(oldest)
            }
        }
        playlistTracksMap[playlistId] = state
    }

    fun savePlaylistScroll(playlistId: String, index: Int, offset: Int) {
        val current = playlistTracksMap[playlistId] ?: return
        playlistTracksMap[playlistId] = current.copy(
            scrollIndex = index.coerceAtLeast(0),
            scrollOffset = offset,
        )
    }

    fun syncLikedPlaylistCache(track: TrackItem, liked: Boolean) {
        val pid = likedPlaylistId
        if (pid.isBlank()) return
        val cached = playlistTracksMap[pid] ?: return
        if (!cached.loaded) return
        val updatedTracks = if (liked) {
            if (cached.tracks.any { it.id == track.id }) cached.tracks else listOf(track) + cached.tracks
        } else {
            cached.tracks.filterNot { it.id == track.id }
        }
        val delta = updatedTracks.size - cached.tracks.size
        playlistTracksMap[pid] = cached.copy(
            tracks = updatedTracks,
            total = (cached.total + delta).coerceAtLeast(updatedTracks.size),
        )
    }

    fun clearAll() {
        myPlaylists = emptyList()
        myPlaylistsLoaded = false
        myPlaylistsHasMore = false
        myPlaylistsNextCursor = ""
        homeScrollIndex = 0
        homeScrollOffset = 0
        discoverRadios = emptyList()
        recommendPlaylists = emptyList()
        discoverLoaded = false
        feedScenes = emptyList()
        feedScenesLoaded = false
        selectedRoamingScene = FeedScene.DEFAULT
        likedPlaylistId = ""
        searchQuery = ""
        searchResults = emptyList()
        playlistTracksMap.clear()
    }
}
