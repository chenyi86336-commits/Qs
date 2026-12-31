package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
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
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearSwipeActionRow
import com.qishui.watch.ui.components.WearTrackRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TrackListScreen(
    playlist: PlaylistItem,
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val playback by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()

    var tracks by remember(playlist.id) { mutableStateOf<List<TrackItem>>(emptyList()) }
    var total by remember(playlist.id) { mutableIntStateOf(0) }
    var hasMore by remember(playlist.id) { mutableStateOf(false) }
    var loading by remember(playlist.id) { mutableStateOf(true) }
    var loadingMore by remember(playlist.id) { mutableStateOf(false) }
    var errorMsg by remember(playlist.id) { mutableStateOf("") }
    var toastMsg by remember(playlist.id) { mutableStateOf("") }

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
                tracks = if (offset == 0) page.tracks else tracks + page.tracks
                total = page.total
                hasMore = page.hasMore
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
        loadPage(0, false)
    }

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(scheme.background)) {
            AmbientBackdropCanvas(accentColor = scheme.primary, intensity = 0.55f)

            ScreenScaffold(
                scrollState = listState,
                contentPadding = PaddingValues(top = 36.dp, start = 10.dp, end = 10.dp, bottom = 18.dp),
                edgeButton = {
                    EdgeButton(
                        onClick = onBack,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ),
                    ) {
                        Text(text = "返回", fontWeight = FontWeight.SemiBold)
                    }
                },
            ) { contentPadding ->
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
                                color = if (toastMsg.isNotBlank()) scheme.primary else scheme.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // 顶部快捷操作栏（对齐 lx-music-compose PlaylistDetailScreen：播放全部 + 下载 + 刷新）
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WearM3ListButton(
                                label = if (total > 0) "播放全部 ($total)" else "播放全部",
                                highlighted = true,
                                enabled = tracks.isNotEmpty(),
                                onClick = { if (tracks.isNotEmpty()) onPlayTrack(tracks, 0) },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                                leadingIcon = { VectorPlayIcon(color = scheme.primary, size = 15.dp) },
                            )
                            TactileGlassButton(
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
                                shape = CircleShape,
                                containerColor = scheme.surfaceContainer,
                                pressedColor = scheme.surfaceContainerHigh,
                                borderColor = Color.Transparent,
                                modifier = Modifier.size(44.dp),
                            ) {
                                VectorDownloadIcon(color = scheme.onSurface, size = 16.dp)
                            }
                            TactileGlassButton(
                                onClick = { loadPage(0, true) },
                                shape = CircleShape,
                                containerColor = scheme.surfaceContainer,
                                pressedColor = scheme.surfaceContainerHigh,
                                borderColor = Color.Transparent,
                                modifier = Modifier.size(44.dp),
                            ) {
                                VectorRefreshIcon(color = scheme.onSurface, size = 16.dp)
                            }
                        }
                    }

                    if (loading && tracks.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                QishuiLoadingRing(size = 24.dp, color = scheme.primary)
                            }
                        }
                    } else if (errorMsg.isNotBlank() && tracks.isEmpty()) {
                        item {
                            Text(
                                text = errorMsg,
                                color = scheme.error,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                            )
                        }
                    } else {
                        itemsIndexed(tracks, key = { idx, item -> "${item.id}_$idx" }) { index, track ->
                            val isCurrent = playback.currentTrack?.id == track.id
                            WearSwipeActionRow(
                                actionLabel = "下一首",
                                actionContainerColor = scheme.primary,
                                actionContentColor = scheme.onPrimary,
                                onAction = {
                                    PlaybackManager.addPlayNext(track)
                                    toastMsg = "已加入下一首播放"
                                },
                                modifier = Modifier.transformedHeight(this, spec),
                            ) {
                                WearTrackRow(
                                    track = track,
                                    onClick = { onPlayTrack(tracks, index) },
                                    isCurrent = isCurrent,
                                    isPlaying = isCurrent && playback.isPlaying,
                                    isOffline = track.id in dlState.downloadedIds,
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                        }

                        if (hasMore) {
                            item {
                                WearM3ListButton(
                                    label = if (loadingMore) "正在加载更多..." else "加载更多 (${tracks.size}/$total)",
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
