package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.qishui.watch.state.DownloadUiTracker
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.CoverFlowEntry
import com.qishui.watch.ui.components.VectorChecklistIcon
import com.qishui.watch.ui.components.VectorCoverFlowIcon
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearCoverFlowCarousel
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSegmentedTabRow
import com.qishui.watch.ui.components.WearSelectableTrackRow
import com.qishui.watch.ui.components.WearToastHost
import com.qishui.watch.ui.components.WearTrackCover
import com.qishui.watch.ui.components.WearTrackRow
import com.qishui.watch.ui.components.rememberWearRotaryListModifier
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlinx.coroutines.Dispatchers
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

    @Synchronized fun get(playlistId: String): CachedPlaylistSnapshot? = map[playlistId]

    @Synchronized fun put(playlistId: String, snapshot: CachedPlaylistSnapshot) {
        map[playlistId] = snapshot
        while (map.size > 6) {
            val oldest = map.keys.firstOrNull() ?: break
            map.remove(oldest)
        }
    }

    @Synchronized fun updateAnchor(playlistId: String, anchorIndex: Int) {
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
    val view = LocalView.current
    val listState = rememberTransformingLazyColumnState(initialAnchorItemIndex = cached?.anchorIndex ?: 0)
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val playback by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val trackerState by DownloadUiTracker.state.collectAsState()
    val playlistCoverBmp = rememberCoverBitmap(playlist.cover, maxSizePx = 120)

    var tracks by remember(playlist.id) { mutableStateOf(cached?.tracks ?: emptyList()) }
    var total by remember(playlist.id) { mutableIntStateOf(cached?.total ?: playlist.trackCount.toInt()) }
    var hasMore by remember(playlist.id) { mutableStateOf(cached?.hasMore ?: false) }
    var loading by remember(playlist.id) { mutableStateOf(cached == null) }
    var loadingMore by remember(playlist.id) { mutableStateOf(false) }
    var errorMsg by remember(playlist.id) { mutableStateOf("") }
    var selectMode by remember(playlist.id) { mutableStateOf(false) }
    var selectedIds by remember(playlist.id) { mutableStateOf<Set<String>>(emptySet()) }
    var coverFlowMode by remember(playlist.id) { mutableStateOf(false) }

    DisposableEffect(playlist.id) {
        onDispose { TrackListMemoryCache.updateAnchor(playlist.id, listState.anchorItemIndex) }
    }

    fun loadPage(offset: Int, forceRefresh: Boolean) {
        scope.launch {
            if (offset == 0) loading = true else loadingMore = true
            errorMsg = ""
            val page = withContext(Dispatchers.IO) { NativeBridge.getPlaylistTracks(playlist.id, offset, 35, forceRefresh) }
            if (offset == 0) loading = false else loadingMore = false
            if (page.ok) {
                val merged = if (offset == 0) page.tracks else tracks + page.tracks
                tracks = merged
                total = page.total.takeIf { it > 0 } ?: merged.size
                hasMore = page.hasMore
                TrackListMemoryCache.put(playlist.id, CachedPlaylistSnapshot(merged, total, page.hasMore, listState.anchorItemIndex))
                if ((playlist.name.contains("我喜欢") || playlist.name.contains("红心")) && page.tracks.isNotEmpty()) {
                    LikedTrackStore.recordKnownLikedTracks(page.tracks)
                }
            } else errorMsg = page.error.ifBlank { "拉取曲目失败" }
        }
    }

    LaunchedEffect(playlist.id) { if (cached == null) loadPage(0, false) }

    val pendingIds = trackerState.pendingIds
    val downloadableTracks = remember(tracks, dlState.downloadedIds, pendingIds) {
        tracks.filter { it.id !in dlState.downloadedIds && it.id !in pendingIds }
    }
    val showDownloadEdge = selectMode && selectedIds.isNotEmpty()
    val showCoverFlow = coverFlowMode && !selectMode && tracks.isNotEmpty()
    val rotaryMod = rememberWearRotaryListModifier(listState, isActive = !showCoverFlow)

    val listBody: @Composable (PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(
            state = listState, contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().then(rotaryMod),
        ) {
            if (selectMode) {
                item {
                    ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        Text(text = if (selectedIds.isNotEmpty()) "已选 ${selectedIds.size} 首" else "多选下载", maxLines = 1)
                    }
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        WearTrackCover(bitmap = playlistCoverBmp, size = 44.dp)
                        Spacer(modifier = Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                color = scheme.onBackground,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val metaLine = buildString {
                                if (total > 0) append("$total 首")
                                if (playlist.creator.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(playlist.creator)
                                }
                            }
                            if (metaLine.isNotBlank()) {
                                Text(text = metaLine, color = scheme.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            if (selectMode) {
                item {
                    val allSelected = downloadableTracks.isNotEmpty() && selectedIds.size >= downloadableTracks.size
                    WearSegmentedTabRow(
                        leftLabel = if (allSelected) "取消全选" else "全选未下",
                        rightLabel = "退出多选",
                        selectedIndex = if (allSelected) 0 else -1,
                        onSelect = { idx ->
                            if (idx == 0) {
                                if (downloadableTracks.isNotEmpty()) {
                                    selectedIds = if (allSelected) emptySet() else downloadableTracks.map { it.id }.toSet()
                                }
                            } else {
                                selectMode = false; selectedIds = emptySet()
                            }
                        },
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WearM3ListButton(
                            label = "播放全部",
                            highlighted = true,
                            enabled = tracks.isNotEmpty(),
                            onClick = {
                                if (tracks.isNotEmpty()) {
                                    WearHaptics.click(view)
                                    TrackListMemoryCache.updateAnchor(playlist.id, listState.anchorItemIndex)
                                    onPlayTrack(tracks, 0)
                                }
                            },
                            modifier = Modifier.weight(1f).height(44.dp),
                            leadingIcon = { VectorPlayIcon(color = scheme.primary, size = 18.dp) },
                        )
                        FilledTonalIconButton(
                            onClick = { if (tracks.isNotEmpty()) { WearHaptics.click(view); selectMode = true; selectedIds = emptySet() } },
                            enabled = tracks.isNotEmpty(),
                            modifier = Modifier.size(44.dp),
                        ) { VectorChecklistIcon(color = scheme.primary, size = 19.dp) }
                        FilledTonalIconButton(
                            onClick = { if (tracks.isNotEmpty()) { WearHaptics.click(view); coverFlowMode = true } },
                            enabled = tracks.isNotEmpty(),
                            modifier = Modifier.size(44.dp),
                        ) { VectorCoverFlowIcon(color = scheme.onSurface, size = 18.dp) }
                    }
                }
            }

            if (loading && tracks.isEmpty()) {
                item { Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(modifier = Modifier.size(24.dp)) } }
            } else if (errorMsg.isNotBlank() && tracks.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(text = errorMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error, textAlign = TextAlign.Center)
                        WearM3ListButton("重试加载", { loadPage(0, true) }, highlighted = true, leadingIcon = { VectorRefreshIcon(scheme.primary, 17.dp) })
                    }
                }
            } else if (tracks.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(text = "歌单暂无歌曲", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        WearM3ListButton("刷新歌单", { loadPage(0, true) }, leadingIcon = { VectorRefreshIcon(scheme.primary, 17.dp) })
                    }
                }
            } else {
                itemsIndexed(tracks, key = { idx, item -> "${item.id}_$idx" }) { index, track ->
                    val isOffline = track.id in dlState.downloadedIds
                    if (selectMode) {
                        val isQueued = track.id == dlState.activeTrackId || track.id in dlState.queuedIds || track.id in pendingIds
                        val disabledTag = when { isOffline -> "已离线"; isQueued -> "队列中"; else -> null }
                        val isSelected = track.id in selectedIds
                        WearSelectableTrackRow(
                            track = track, selected = isSelected, disabledTag = disabledTag,
                            onToggle = { selectedIds = if (isSelected) selectedIds - track.id else selectedIds + track.id },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    } else {
                        val isCurrent = playback.currentTrack?.id == track.id
                        WearTrackRow(
                            track = track,
                            onClick = { TrackListMemoryCache.updateAnchor(playlist.id, listState.anchorItemIndex); onPlayTrack(tracks, index) },
                            isCurrent = isCurrent, isPlaying = isCurrent && playback.isPlaying, isOffline = isOffline,
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                }

                if (hasMore) {
                    item {
                        WearM3ListButton(
                            label = if (loadingMore) "加载中..." else "加载更多 (${tracks.size}/$total)",
                            enabled = !loadingMore,
                            onClick = { loadPage(tracks.size, false) },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                } else {
                    item {
                        WearM3ListButton(
                            label = "刷新歌单",
                            onClick = { WearHaptics.click(view); loadPage(0, true) },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorRefreshIcon(scheme.onSurfaceVariant, 17.dp) },
                        )
                    }
                }
            }
        }
    }

    WatchSwipeDismissContainer(
        edgeOnly = showCoverFlow,
        onDismiss = {
            when {
                showCoverFlow -> coverFlowMode = false
                selectMode -> { selectMode = false; selectedIds = emptySet() }
                else -> onBack()
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (showCoverFlow) {
                val flowEntries = remember(tracks) {
                    tracks.map { t -> CoverFlowEntry(t.id, t.name, t.artist.ifBlank { playlist.name }, t.cover) }
                }
                WearCoverFlowCarousel(
                    items = flowEntries,
                    onSelectIndex = { idx -> onPlayTrack(tracks, idx) },
                    onSwitchToList = { coverFlowMode = false },
                )
            } else {
                WearPageSurfaceBackdrop()
                if (showDownloadEdge) {
                    ScreenScaffold(
                        scrollState = listState,
                        edgeButton = {
                            EdgeButton(
                                onClick = {
                                    WearHaptics.confirm(view)
                                    val chosen = tracks.filter { it.id in selectedIds }
                                    for (t in chosen) DownloadUiTracker.enqueue(t)
                                    WearToastHost.show("已加入 ${chosen.size} 首下载")
                                    selectMode = false; selectedIds = emptySet()
                                },
                                buttonSize = EdgeButtonSize.Small,
                                colors = ButtonDefaults.buttonColors(scheme.primary, scheme.onPrimary),
                            ) { Text(text = "下载 (${selectedIds.size})") }
                        },
                    ) { listBody(it) }
                } else {
                    ScreenScaffold(scrollState = listState) { listBody(it) }
                }
            }
        }
    }
}
