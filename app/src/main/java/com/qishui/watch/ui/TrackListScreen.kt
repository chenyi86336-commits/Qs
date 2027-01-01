package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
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
import com.qishui.watch.ui.components.VectorChecklistIcon
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSelectableTrackRow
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

    var selectMode by remember(playlist.id) { mutableStateOf(false) }
    var selectedIds by remember(playlist.id) { mutableStateOf<Set<String>>(emptySet()) }

    DisposableEffect(playlist.id) {
        onDispose {
            TrackListMemoryCache.updateAnchor(playlist.id, listState.anchorItemIndex)
        }
    }

    LaunchedEffect(toastMsg) {
        if (toastMsg.isNotBlank()) {
            delay(1700L)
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
                errorMsg = page.error.ifBlank { "拉取曲目失败" }
            }
        }
    }

    LaunchedEffect(playlist.id) {
        if (cached == null) loadPage(0, false)
    }

    val downloadableTracks = remember(tracks, dlState.downloadedIds) {
        tracks.filter { it.id !in dlState.downloadedIds }
    }
    val showDownloadEdge = selectMode && selectedIds.isNotEmpty()

    val listBody: @Composable (PaddingValues) -> Unit = { contentPadding ->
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
                    val header = when {
                        selectMode && selectedIds.isNotEmpty() -> "已选 ${selectedIds.size} 首"
                        selectMode -> "选择下载曲目"
                        toastMsg.isNotBlank() -> toastMsg
                        else -> playlist.name
                    }
                    Text(text = header, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (selectMode) {
                item {
                    val allSelected = downloadableTracks.isNotEmpty() && selectedIds.size >= downloadableTracks.size
                    Row(
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WearM3ListButton(
                            label = if (allSelected) "取消全选" else "全选未下",
                            highlighted = allSelected,
                            enabled = downloadableTracks.isNotEmpty(),
                            onClick = {
                                selectedIds = if (allSelected) emptySet() else downloadableTracks.map { it.id }.toSet()
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.weight(1f),
                        )
                        WearM3ListButton(
                            label = "退出",
                            onClick = {
                                selectMode = false
                                selectedIds = emptySet()
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.weight(0.75f),
                        )
                    }
                }
            } else {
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
                            leadingIcon = { VectorPlayIcon(color = scheme.primary, size = 18.dp) },
                        )
                        FilledTonalIconButton(
                            onClick = {
                                if (tracks.isNotEmpty()) {
                                    selectMode = true
                                    selectedIds = emptySet()
                                }
                            },
                            enabled = tracks.isNotEmpty(),
                            modifier = Modifier.size(46.dp),
                        ) {
                            VectorChecklistIcon(color = scheme.primary, size = 19.dp)
                        }
                        FilledTonalIconButton(
                            onClick = { loadPage(0, true) },
                            modifier = Modifier.size(46.dp),
                        ) {
                            VectorRefreshIcon(color = scheme.onSurface, size = 18.dp)
                        }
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
                    val isOffline = track.id in dlState.downloadedIds
                    if (selectMode) {
                        val isQueued = track.id == dlState.activeTrackId || track.id in dlState.queuedIds
                        val disabledTag = when {
                            isOffline -> "已离线"
                            isQueued -> "队列中"
                            else -> null
                        }
                        val isSelected = track.id in selectedIds
                        WearSelectableTrackRow(
                            track = track,
                            selected = isSelected,
                            disabledTag = disabledTag,
                            onToggle = {
                                selectedIds = if (isSelected) selectedIds - track.id else selectedIds + track.id
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    } else {
                        val isCurrent = playback.currentTrack?.id == track.id
                        WearTrackRow(
                            track = track,
                            onClick = {
                                TrackListMemoryCache.updateAnchor(playlist.id, listState.anchorItemIndex)
                                onPlayTrack(tracks, index)
                            },
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && playback.isPlaying,
                            isOffline = isOffline,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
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

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = {
            if (selectMode) {
                selectMode = false
                selectedIds = emptySet()
            } else {
                onBack()
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            if (showDownloadEdge) {
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = {
                                val chosen = tracks.filter { it.id in selectedIds }
                                for (t in chosen) {
                                    DownloadManager.enqueueTrack(t) {}
                                }
                                toastMsg = "已加入 ${chosen.size} 首下载"
                                selectMode = false
                                selectedIds = emptySet()
                            },
                            buttonSize = EdgeButtonSize.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary,
                            ),
                        ) {
                            Text(text = "下载 (${selectedIds.size})")
                        }
                    },
                ) { contentPadding ->
                    listBody(contentPadding)
                }
            } else {
                ScreenScaffold(scrollState = listState) { contentPadding ->
                    listBody(contentPadding)
                }
            }
        }
    }
}
