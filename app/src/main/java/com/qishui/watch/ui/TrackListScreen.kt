package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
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
import com.qishui.watch.state.CachedPlaylistTracks
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.CoverThumbnail
import com.qishui.watch.ui.components.NowPlayingMiniCard
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.formatTrackDuration
import com.qishui.watch.ui.theme.DynamicColorExtractor
import com.qishui.watch.ui.theme.ThemePreset
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TrackListScreen(
    playlist: PlaylistItem,
    currentPreset: ThemePreset,
    onCoverColorExtracted: (Color, List<Color>) -> Unit,
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onOpenPlayer: () -> Unit,
    onBack: () -> Unit,
) {
    val cached = remember(playlist.id) { LibraryStateStore.getPlaylistTracks(playlist.id) }
    val listState = rememberTransformingLazyColumnState(
        initialAnchorItemIndex = cached.scrollIndex,
        initialAnchorItemScrollOffset = cached.scrollOffset,
    )
    val transformationSpec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val playbackState by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()

    var tracks by remember(playlist.id) { mutableStateOf(cached.tracks) }
    var totalCount by remember(playlist.id) {
        mutableIntStateOf(if (cached.loaded) cached.total else playlist.trackCount.toInt())
    }
    var hasMore by remember(playlist.id) { mutableStateOf(cached.hasMore) }
    var loading by remember(playlist.id) { mutableStateOf(!cached.loaded) }
    var loadingMore by remember(playlist.id) { mutableStateOf(false) }
    var errorMsg by remember(playlist.id) { mutableStateOf("") }
    var batchNote by remember(playlist.id) { mutableStateOf("") }

    DisposableEffect(playlist.id, listState) {
        onDispose {
            LibraryStateStore.savePlaylistScroll(
                playlistId = playlist.id,
                index = listState.anchorItemIndex,
                offset = listState.anchorItemScrollOffset,
            )
        }
    }

    val playlistCoverBmp = rememberCoverBitmap(playlist.cover)
    LaunchedEffect(playlistCoverBmp, currentPreset, playbackState.currentTrack) {
        if (currentPreset == ThemePreset.DYNAMIC_COVER &&
            playbackState.currentTrack == null &&
            playlistCoverBmp != null
        ) {
            val (seed, pal) = withContext(Dispatchers.Default) {
                val p = DynamicColorExtractor.extractSixColorPalette(playlistCoverBmp, ThemePreset.MINT_SODA.previewPrimary)
                DynamicColorExtractor.normalizeAmoledAccent(p.first()) to p
            }
            onCoverColorExtracted(seed, pal)
        }
    }

    fun loadPage(offset: Int, forceRefresh: Boolean) {
        scope.launch {
            if (offset == 0) {
                loading = true
                errorMsg = ""
            } else {
                loadingMore = true
            }
            val page = withContext(Dispatchers.IO) {
                NativeBridge.getPlaylistTracks(
                    playlistId = playlist.id,
                    offset = offset,
                    limit = 30,
                    forceRefresh = forceRefresh,
                )
            }
            loading = false
            loadingMore = false
            if (page.ok) {
                val updatedList = if (offset == 0) page.tracks else tracks + page.tracks
                tracks = updatedList
                totalCount = page.total
                hasMore = page.hasMore
                LibraryStateStore.updatePlaylistTracks(
                    playlist.id,
                    CachedPlaylistTracks(
                        tracks = updatedList,
                        total = page.total,
                        hasMore = page.hasMore,
                        loaded = true,
                        scrollIndex = listState.anchorItemIndex,
                        scrollOffset = listState.anchorItemScrollOffset,
                    ),
                )
                if (LibraryStateStore.isLikedPlaylist(playlist.id, playlist.name)) {
                    LikedTrackStore.recordKnownLikedTracks(page.tracks)
                }
            } else {
                errorMsg = page.error.ifBlank { "拉取歌曲列表失败" }
            }
        }
    }

    LaunchedEffect(playlist.id) {
        if (!cached.loaded) {
            loadPage(offset = 0, forceRefresh = false)
        } else if (LibraryStateStore.isLikedPlaylist(playlist.id, playlist.name) && cached.tracks.isNotEmpty()) {
            LikedTrackStore.recordKnownLikedTracks(cached.tracks)
        }
    }

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            ScreenScaffold(
                scrollState = listState,
                contentPadding = PaddingValues(
                    top = 38.dp,
                    start = 10.dp,
                    end = 10.dp,
                    bottom = 18.dp,
                ),
                edgeButton = {
                    EdgeButton(
                        onClick = {
                            if (tracks.isNotEmpty()) {
                                onPlayTrack(tracks, 0)
                            } else {
                                onBack()
                            }
                        },
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = if (tracks.isNotEmpty()) "播放全部" else "返回歌单",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
            ) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = playlist.name,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = batchNote.ifBlank { "共 $totalCount 首曲目" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (batchNote.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    playbackState.currentTrack?.let { playingTrack ->
                        item {
                            NowPlayingMiniCard(
                                track = playingTrack,
                                isPlaying = playbackState.isPlaying,
                                isPreparing = playbackState.isPreparing,
                                isRoaming = playbackState.isRoaming,
                                onOpenPlayer = onOpenPlayer,
                                onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                            )
                        }
                    }

                    if (loading) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    QishuiLoadingRing(size = 26.dp)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "正在加载歌曲...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else if (errorMsg.isNotBlank() && tracks.isEmpty()) {
                        item {
                            Card(
                                onClick = { loadPage(0, true) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                            ) {
                                Text(
                                    text = "曲目加载失败（点此重试）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = tracks,
                            key = { index, t -> "${t.id}_$index" },
                        ) { index, track ->
                            val isCurrentTrack = playbackState.currentTrack?.id == track.id
                            val isOffline = track.id in dlState.downloadedIds
                            val trackCoverBmp = rememberCoverBitmap(track.cover, maxSizePx = 72)
                            Card(
                                onClick = { onPlayTrack(tracks, index) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isCurrentTrack) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    CoverThumbnail(
                                        bitmap = trackCoverBmp,
                                        fallbackText = "${index + 1}",
                                        size = 34.dp,
                                        cornerRadius = 9.dp,
                                        isPlayingOverlay = isCurrentTrack && playbackState.isPlaying,
                                    )
                                    Spacer(modifier = Modifier.width(9.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = track.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = if (isCurrentTrack) FontWeight.Bold else FontWeight.Medium,
                                                color = if (track.isInvalid) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (isOffline) {
                                                AccentBadge(label = "离线")
                                            } else if (track.isVip) {
                                                AccentBadge(label = "VIP")
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        val dur = formatTrackDuration(track.durationMs)
                                        val sub = if (dur.isNotBlank()) "${track.artist} · $dur" else track.artist
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        if (hasMore) {
                            item {
                                Button(
                                    onClick = { loadPage(tracks.size, false) },
                                    enabled = !loadingMore,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .transformedHeight(this, transformationSpec),
                                    transformation = SurfaceTransformation(transformationSpec),
                                    colors = ButtonDefaults.filledTonalButtonColors(),
                                ) {
                                    Text(if (loadingMore) "正在加载..." else "加载更多 (${tracks.size}/$totalCount)")
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = {
                                    val count = DownloadManager.enqueueBatch(tracks, maxCount = 20)
                                    batchNote = if (count > 0) "已排队离线下载 $count 首" else "当前已加载曲目均已离线"
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = ButtonDefaults.filledTonalButtonColors(),
                            ) {
                                Text("离线下载已加载曲目")
                            }
                        }

                        item {
                            Button(
                                onClick = { loadPage(0, true) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = ButtonDefaults.filledTonalButtonColors(),
                            ) {
                                Text("强制刷新本歌单")
                            }
                        }
                    }
                }
            }
        }
    }
}
