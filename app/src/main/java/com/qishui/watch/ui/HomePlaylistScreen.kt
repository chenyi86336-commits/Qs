package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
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
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.ui.components.CoverFlowEntry
import com.qishui.watch.ui.components.MiniEqualizerBars
import com.qishui.watch.ui.components.VectorCoverFlowIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorPlaylistIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorQueueIcon
import com.qishui.watch.ui.components.VectorRadioIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.VectorSettingsIcon
import com.qishui.watch.ui.components.VectorWaveformIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearCompactBadge
import com.qishui.watch.ui.components.WearCoverFlowCarousel
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSegmentedTabRow
import com.qishui.watch.ui.components.WearTrackCover
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WearBrowseHomeScreen(
    account: AccountInfo?,
    isLoggedIn: Boolean,
    onOpenNowPlaying: () -> Unit,
    onOpenDiscoverSearch: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onStartRoaming: () -> Unit,
    onOpenRoamingScenes: () -> Unit,
    onOpenLocalAudio: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLxSources: () -> Unit,
    onOpenLocalFilePicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenQrLogin: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val playback by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val lxState by LxSourceManager.state.collectAsState()
    val activeSource = lxState.enabledSources().firstOrNull()
    val roamingScene = LibraryStateStore.selectedRoamingScene
    val playlistCount = LibraryStateStore.myPlaylists.size
    val currentTrack = playback.currentTrack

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
                ) { Text(text = "音乐") }
            }

            if (currentTrack != null) {
                item {
                    WearM3ListButton(
                        label = currentTrack.name,
                        secondaryLabel = currentTrack.artist.ifBlank { if (playback.isPlaying) "播放中" else "已暂停" },
                        highlighted = true,
                        showChevron = true,
                        onClick = onOpenNowPlaying,
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { MiniEqualizerBars(playback.isPlaying, scheme.primary, 15.dp, 13.dp) },
                    )
                }
            }

            if (!isLoggedIn) {
                item {
                    WearM3ListButton(
                        label = "登录汽水",
                        highlighted = currentTrack == null,
                        showChevron = true,
                        onClick = onOpenQrLogin,
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorPersonIcon(color = scheme.primary, size = 19.dp) },
                    )
                }
            }

            item {
                WearM3ListButton(
                    label = "搜索",
                    showChevron = true,
                    onClick = onOpenDiscoverSearch,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorSearchIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "歌单",
                    secondaryLabel = if (isLoggedIn && playlistCount > 0) "$playlistCount 个" else null,
                    showChevron = true,
                    onClick = { if (isLoggedIn) onOpenPlaylists() else onOpenQrLogin() },
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorPlaylistIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "私人漫游",
                    secondaryLabel = if (playback.isRoaming) playback.roamingScene.text else roamingScene.text.takeIf { it != "默认推荐" },
                    highlighted = playback.isRoaming,
                    showChevron = true,
                    onClick = { if (isLoggedIn) onStartRoaming() else onOpenQrLogin() },
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorRadioIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "离线音乐",
                    secondaryLabel = dlState.tracks.size.takeIf { it > 0 }?.let { "$it 首" },
                    showChevron = true,
                    onClick = onOpenDownloads,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorDownloadIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "本地与 CUE",
                    showChevron = true,
                    onClick = onOpenLocalAudio,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorWaveformIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "播放队列",
                    secondaryLabel = playback.queue.size.takeIf { it > 0 }?.let { "$it 首" },
                    showChevron = true,
                    onClick = onOpenQueue,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorQueueIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "音源",
                    secondaryLabel = activeSource?.name,
                    showChevron = true,
                    onClick = onOpenLxSources,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorPluginIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "设置",
                    showChevron = true,
                    onClick = onOpenSettings,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorSettingsIcon(color = scheme.primary, size = 19.dp) },
                )
            }
        }
    }
}

@Composable
fun QishuiPlaylistsScreen(
    account: AccountInfo?,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val appearance by AppearanceSettingsStore.state.collectAsState()

    var activeTab by remember { mutableIntStateOf(0) }
    var useCoverFlow by remember(appearance.coverFlowEnabled) { mutableStateOf(appearance.coverFlowEnabled) }
    var playlists by remember { mutableStateOf(LibraryStateStore.myPlaylists) }
    var radios by remember { mutableStateOf(LibraryStateStore.discoverRadios) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    fun loadData(force: Boolean) {
        scope.launch {
            if (activeTab == 0) {
                if (!force && LibraryStateStore.myPlaylistsLoaded && playlists.isNotEmpty()) return@launch
                loading = true; errorMsg = ""
                val res = withContext(Dispatchers.IO) { NativeBridge.getMyPlaylists("", 40) }
                loading = false
                if (res.ok) {
                    playlists = res.playlists
                    LibraryStateStore.myPlaylists = res.playlists
                    LibraryStateStore.myPlaylistsLoaded = true
                } else errorMsg = res.error.ifBlank { "拉取歌单失败" }
            } else {
                if (!force && LibraryStateStore.discoverLoaded && radios.isNotEmpty()) return@launch
                loading = true; errorMsg = ""
                val res = withContext(Dispatchers.IO) {
                    val r = NativeBridge.getDiscoverRadios()
                    if (r.ok && r.playlists.isNotEmpty()) r else NativeBridge.getRecommendPlaylists()
                }
                loading = false
                if (res.ok) {
                    radios = res.playlists
                    LibraryStateStore.discoverRadios = res.playlists
                    LibraryStateStore.discoverLoaded = true
                } else errorMsg = res.error.ifBlank { "拉取电台失败" }
            }
        }
    }

    LaunchedEffect(activeTab) { loadData(force = false) }
    val showingList = if (activeTab == 0) playlists else radios

    // 3D 封面流模式时仅从左缘右滑返回，避免干扰横向封面滑动！
    val isCoverFlowActive = useCoverFlow && showingList.isNotEmpty() && !loading

    WatchSwipeDismissContainer(edgeOnly = isCoverFlowActive, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isCoverFlowActive) {
                val flowEntries = remember(showingList) {
                    showingList.map { pl ->
                        val sub = buildString {
                            if (pl.creator.isNotBlank()) append(pl.creator)
                            if (pl.trackCount > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("${pl.trackCount} 首")
                            }
                        }.ifBlank { "歌单" }
                        CoverFlowEntry(pl.id, pl.name, sub, pl.cover)
                    }
                }
                WearCoverFlowCarousel(
                    items = flowEntries,
                    onSelectIndex = { idx -> showingList.getOrNull(idx)?.let(onOpenPlaylist) },
                    onSwitchToList = { useCoverFlow = false },
                )
            } else {
                WearPageSurfaceBackdrop()
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = { loadData(force = true) },
                            buttonSize = EdgeButtonSize.Small,
                            colors = ButtonDefaults.buttonColors(scheme.primary, scheme.onPrimary),
                        ) { Text(text = if (loading) "刷新中" else "刷新") }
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
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(text = account?.nickname?.ifBlank { "歌单" } ?: "歌单", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (account?.isVip == true) WearCompactBadge("VIP", scheme.primaryContainer, scheme.primary)
                                }
                            }
                        }

                        // 固定高度防变形双段切换胶囊 + 封面流切换键（绝不随滚动压扁变形！）
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WearSegmentedTabRow(
                                    leftLabel = "我的歌单",
                                    rightLabel = "精选电台",
                                    selectedIndex = activeTab,
                                    onSelect = { activeTab = it },
                                    modifier = Modifier.weight(1f),
                                )
                                if (showingList.isNotEmpty()) {
                                    FilledTonalIconButton(
                                        onClick = { useCoverFlow = true },
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        VectorCoverFlowIcon(color = scheme.primary, size = 18.dp)
                                    }
                                }
                            }
                        }

                        if (loading && showingList.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                }
                            }
                        } else if (errorMsg.isNotBlank() && showingList.isEmpty()) {
                            item {
                                Text(text = errorMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(14.dp))
                            }
                        } else if (showingList.isEmpty()) {
                            item {
                                Text(text = "暂无歌单", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp))
                            }
                        } else {
                            items(showingList, key = { "${activeTab}_${it.id}" }) { pl ->
                                val bmp = rememberCoverBitmap(pl.cover, maxSizePx = 80)
                                WearM3ListButton(
                                    label = pl.name,
                                    secondaryLabel = pl.trackCount.takeIf { it > 0 }?.let { "$it 首" },
                                    showChevron = true,
                                    onClick = { onOpenPlaylist(pl) },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { WearTrackCover(bitmap = bmp, size = 34.dp) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
