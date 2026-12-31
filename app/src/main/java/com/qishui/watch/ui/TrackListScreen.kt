package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearTrackRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class CachedPlaylistSnapshot(
    val tracks: List<TrackItem>,
    val total: Int,
    val hasMore: Boolean,
    val anchorIndex: Int = 0,
)

private object TrackListMemoryCache {
    private val map = LinkedHashMap<String, CachedPlaylistSnapshot>(8, 0.75f, true)

    @Synchronized
    fun get(playlistId: String): CachedPlaylistSnapshot? = map[playlistId]

    @Synchronized
    fun put(playlistId: String, snapshot: CachedPlaylistSnapshot) {
        map[playlistId] = snapshot
        while (map.size > 6) {
            val oldest = map.keys.firstOrNull() ?: break
            map.remove(oldest)
        }
    }

    @Synchronized
    fun updateAnchor(playlistId: String, anchorIndex: Int) {
        val prev = map[playlistId] ?: return
        map[playlistId] = prev.copy(anchorIndex = anchorIndex.coerceAtLeast(0))
    }
}

@Composable
fun TrackListScreen(
    playlist: PlaylistItem,
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val cached = remember(playlist.id) { TrackListMemoryCache.get(playlist.id) }
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState(
        initialAnchorItemIndex = cached?.anchorIndex ?: 0,
    )
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val playback by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()

    var tracks by remember(playlist.id) { mutableStateOf(cached?.tracks ?: emptyList()) }
    var total by remember(playlist.id) { mutableIntStateOf(cached?.total ?: 0) }
    var hasMore by remember(playlist.id) { mutableStateOf(cached?.hasMore ?: false) }
    var loading by remember(playlist.id) { mutableStateOf(cached == null) }
    var loadingMore by remember(playlist.id) { mutableStateOf(false) }
    var errorMsg by remember(playlist.id) { mutableStateOf("") }
    var toastMsg by remember(playlist.id) { mutableStateOf("") }

    DisposableEffect(playlist.id) {
        onDispose {
            TrackListMemoryCache.updateAnchor(playlist.id, listState.anchorItemIndex)
        }
    }

    LaunchedEffect(toastMsg) {
        if (toastMsg.isNotBlank()) {
            delay(1600L)
            toastMsg = ""
        }
    }

    fun loadPage(offset: Int, forceRefresh: Boolean) {
        scope.launch {
            if (offset == 0) loading = true else loadingMore = true
            errorMsg = ""
            val page = withContext(Dispatchers.IO) {
                NativeBridge.getPlaylistTracks(playlist.id, offset, 35, forceRefresh)
            }
            if (offset == 0) loading = false else loadingMore = false
            if (page.ok) {
                val merged = if (offset == 0) page.tracks else tracks + page.tracks
                tracks = merged
                total = page.total
                hasMore = page.hasMore
                TrackListMemoryCache.put(
                    playlist.id,
                    CachedPlaylistSnapshot(
                        tracks = merged,
                        total = page.total,
                        hasMore = page.hasMore,
                        anchorIndex = listState.anchorItemIndex,
                    ),
                )
                if (playlist.name.contains("我喜欢") || playlist.name.contains("红心")) {
                    if (page.tracks.isNotEmpty()) {
                        LikedTrackStore.recordKnownLikedTracks(page.tracks)
                    }
                }
            } else {
                errorMsg = page.error.ifBlank { "拉取歌单曲目失败" }
            }
        }
    }

    LaunchedEffect(playlist.id) {
        if (cached == null) {
            loadPage(0, false)
        }
    }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(
                                text = toastMsg.ifBlank { playlist.name },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WearM3ListButton(
                                label = if (total > 0) "播放 ($total)" else "播放全部",
                                highlighted = true,
                                enabled = tracks.isNotEmpty(),
                                onClick = {
                                    if (tracks.isNotEmpty()) {
                                        TrackListMemoryCache.updateAnchor(playlist.id, listState.anchorItemIndex)
                                        onPlayTrack(tracks, 0)
                                    }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                                leadingIcon = { VectorPlayIcon(color = scheme.primary, size = 15.dp) },
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    val batch = tracks.take(12)
                                    if (batch.isNotEmpty()) {
                                        var added = 0
                                        for (t in batch) {
                                            if (t.id !in dlState.downloadedIds) {
                                                DownloadManager.enqueueTrack(t) {}
                                                added += 1
                                            }
                                        }
                                        toastMsg = if (added > 0) "已加入 $added 首下载" else "前12首均已离线"
                                    }
                                },
                                modifier = Modifier.size(46.dp),
                            ) {
                                VectorDownloadIcon(color = scheme.onSurface, size = 16.dp)
                            }
                            FilledTonalIconButton(
                                onClick = { loadPage(0, true) },
                                modifier = Modifier.size(46.dp),
                            ) {
                                VectorRefreshIcon(color = scheme.onSurface, size = 16.dp)
                            }
                        }
                    }

                    if (loading && tracks.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    } else if (errorMsg.isNotBlank() && tracks.isEmpty()) {
                        item {
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                            )
                        }
                    } else {
                        itemsIndexed(tracks, key = { idx, item -> "${item.id}_$idx" }) { index, track ->
                            val isCurrent = playback.currentTrack?.id == track.id
                            WearTrackRow(
                                track = track,
                                onClick = {
                                    TrackListMemoryCache.updateAnchor(playlist.id, listState.anchorItemIndex)
                                    onPlayTrack(tracks, index)
                                },
                                isCurrent = isCurrent,
                                isPlaying = isCurrent && playback.isPlaying,
                                isOffline = track.id in dlState.downloadedIds,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }

                        if (hasMore) {
                            item {
                                WearM3ListButton(
                                    label = if (loadingMore) "加载中..." else "加载更多 (${tracks.size}/$total)",
                                    enabled = !loadingMore,
                                    onClick = { loadPage(tracks.size, false) },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
