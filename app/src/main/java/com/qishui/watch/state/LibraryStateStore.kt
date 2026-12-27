package com.qishui.watch.state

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

/**
 * 全局进程内歌单与滚动锚点缓存：
 * 彻底杜绝「歌单深滑点歌 -> 右滑退出播放页 -> 重新加载并弹回顶部」的问题。
 */
object LibraryStateStore {
    var myPlaylists: List<PlaylistItem> = emptyList()
    var myPlaylistsLoaded: Boolean = false
    var myPlaylistsHasMore: Boolean = false
    var myPlaylistsNextCursor: String = ""
    var homeScrollIndex: Int = 0
    var homeScrollOffset: Int = 0

    var recommendPlaylists: List<PlaylistItem> = emptyList()
    var recommendLoaded: Boolean = false

    var searchQuery: String = ""
    var searchResults: List<TrackItem> = emptyList()

    private val playlistTracksMap = LinkedHashMap<String, CachedPlaylistTracks>()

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

    fun clearAll() {
        myPlaylists = emptyList()
        myPlaylistsLoaded = false
        myPlaylistsHasMore = false
        myPlaylistsNextCursor = ""
        homeScrollIndex = 0
        homeScrollOffset = 0
        recommendPlaylists = emptyList()
        recommendLoaded = false
        searchQuery = ""
        searchResults = emptyList()
        playlistTracksMap.clear()
    }
}
