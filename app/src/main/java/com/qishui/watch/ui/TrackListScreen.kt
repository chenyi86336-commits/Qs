package com.qishui.watch.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.CachedPlaylistTracks
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.CoverThumbnail
import com.qishui.watch.ui.components.NowPlayingMiniCard
import com.qishui.watch.ui.components.ObsidianGlassCard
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
    val scope = rememberCoroutineScope()
    val playbackState by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()

    var tracks by remember(playlist.id) { mutableStateOf(cached.tracks) }
    var totalCount by remember(playlist.id) { mutableIntStateOf(if (cached.loaded) cached.total else playlist.trackCount.toInt()) }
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

    val playlistCoverBmp = rememberCoverBitmap(playlist.cover, maxSizePx = 120)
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

    val primary = MaterialTheme.colorScheme.primary

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackdropCanvas(
                accentColor = primary,
                secondaryColor = MaterialTheme.colorScheme.secondary,
                intensity = 0.95f,
            )

            ScreenScaffold(
                scrollState = listState,
                contentPadding = PaddingValues(
                    top = 36.dp,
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
                            containerColor = primary,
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
                    // 歌单封面海报头图 Banner
                    item {
                        val heroShape = RoundedCornerShape(22.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                                .clip(heroShape)
                                .background(Color(0xFF171C26))
                                .border(0.8.dp, Color(0x30FFFFFF), heroShape),
                        ) {
                            if (playlistCoverBmp != null) {
                                Image(
                                    bitmap = playlistCoverBmp.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .alpha(0.35f),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(Color(0xCC0D1119), Color(0x88131926), primary.copy(alpha = 0.20f)),
                                        )
                                    ),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                CoverThumbnail(
                                    bitmap = playlistCoverBmp,
                                    fallbackText = "♪",
                                    size = 46.dp,
                                    cornerRadius = 12.dp,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        color = Color.White,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = batchNote.ifBlank { "共 $totalCount 首曲目" },
                                        color = if (batchNote.isNotBlank()) primary else Color(0xFFC2CEDE),
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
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
                                        fontSize = 10.sp,
                                        color = Color(0xFF9AA4B2),
                                    )
                                }
                            }
                        }
                    } else if (errorMsg.isNotBlank() && tracks.isEmpty()) {
                        item {
                            ObsidianGlassCard(
                                onClick = { loadPage(0, true) },
                                highlighted = true,
                                accentGlow = MaterialTheme.colorScheme.error,
                            ) {
                                Text(
                                    text = "曲目加载失败（点此重试）",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = errorMsg,
                                    color = Color(0xFFD6DEE9),
                                    fontSize = 10.sp,
                                    maxLines = 2,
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

                            ObsidianGlassCard(
                                onClick = { onPlayTrack(tracks, index) },
                                highlighted = isCurrentTrack,
                                accentGlow = primary,
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 7.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    CoverThumbnail(
                                        bitmap = trackCoverBmp,
                                        fallbackText = "${index + 1}",
                                        size = 36.dp,
                                        cornerRadius = 10.dp,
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
                                                color = if (track.isInvalid) Color(0xFF8C97A8) else Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = if (isCurrentTrack) FontWeight.Bold else FontWeight.SemiBold,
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
                                        Spacer(modifier = Modifier.height(1.dp))
                                        val dur = formatTrackDuration(track.durationMs)
                                        val sub = if (dur.isNotBlank()) "${track.artist} · $dur" else track.artist
                                        Text(
                                            text = sub,
                                            fontSize = 10.sp,
                                            color = Color(0xFF9AA4B2),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        if (hasMore) {
                            item {
                                ObsidianGlassCard(
                                    onClick = { if (!loadingMore) loadPage(tracks.size, false) },
                                    cornerRadius = 18.dp,
                                ) {
                                    Text(
                                        text = if (loadingMore) "正在加载..." else "加载更多 (${tracks.size}/$totalCount)",
                                        color = primary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        item {
                            ObsidianGlassCard(
                                onClick = {
                                    val count = DownloadManager.enqueueBatch(tracks, maxCount = 20)
                                    batchNote = if (count > 0) "已排队离线下载 $count 首" else "已加载曲目均已离线"
                                },
                                cornerRadius = 18.dp,
                            ) {
                                Text(
                                    text = "离线下载已加载曲目",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        item {
                            ObsidianGlassCard(
                                onClick = { loadPage(0, true) },
                                cornerRadius = 18.dp,
                            ) {
                                Text(
                                    text = "强制刷新本歌单",
                                    color = Color(0xFFAAB4C4),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
