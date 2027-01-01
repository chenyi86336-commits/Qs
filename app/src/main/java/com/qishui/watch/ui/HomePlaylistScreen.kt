package com.qishui.watch.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.qishui.watch.ui.components.VectorChevronRightIcon
import com.qishui.watch.ui.components.VectorCoverFlowIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorPlaylistIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorQueueIcon
import com.qishui.watch.ui.components.VectorRadioIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.VectorSettingsIcon
import com.qishui.watch.ui.components.VectorWaveformIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearCompactBadge
import com.qishui.watch.ui.components.WearCoverFlowCarousel
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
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
    nowPlayingCover: Bitmap?,
    onOpenNowPlaying: () -> Unit,
    onOpenDiscoverSearch: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onStartRoaming: () -> Unit,
    onOpenLocalAudio: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLxSources: () -> Unit,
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
                ) { Text(text = "汽水手表") }
            }

            if (currentTrack != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(scheme.primaryContainer)
                            .clickable(onClick = onOpenNowPlaying)
                            .padding(start = 8.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WearTrackCover(
                            bitmap = nowPlayingCover,
                            size = 42.dp,
                            isCurrent = true,
                            isPlaying = playback.isPlaying,
                        )
                        Spacer(modifier = Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                MiniEqualizerBars(playback.isPlaying, scheme.primary, 12.dp, 10.dp)
                                Text(
                                    text = if (playback.isPlaying) "正在播放" else "已暂停",
                                    color = scheme.primary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = currentTrack.name,
                                color = scheme.onPrimaryContainer,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = currentTrack.artist.ifBlank { "未知歌手" },
                                color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        VectorChevronRightIcon(color = scheme.primary, size = 16.dp)
                    }
                }
            }

            if (!isLoggedIn) {
                item {
                    WearM3ListButton(
                        label = "扫码登录汽水",
                        secondaryLabel = "同步歌单与红心",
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
                    label = "搜索发现",
                    showChevron = true,
                    onClick = onOpenDiscoverSearch,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorSearchIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "我的歌单",
                    secondaryLabel = if (isLoggedIn && playlistCount > 0) "$playlistCount 个歌单" else null,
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
                    secondaryLabel = if (playback.isRoaming) "漫游中 · ${playback.roamingScene.text}" else roamingScene.text.takeIf { it != "默认推荐" },
                    highlighted = playback.isRoaming,
                    showChevron = true,
                    onClick = { if (isLoggedIn) onStartRoaming() else onOpenQrLogin() },
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorRadioIcon(color = scheme.primary, size = 19.dp) },
                )
            }

            item { WearM3ListSubHeader("曲库与工具", transformation = SurfaceTransformation(spec)) }

            item {
                WearM3ListButton(
                    label = "离线音乐",
                    secondaryLabel = dlState.tracks.size.takeIf { it > 0 }?.let { "$it 首" },
                    onClick = onOpenDownloads,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorDownloadIcon(color = scheme.onSurfaceVariant, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "本地与 CUE",
                    onClick = onOpenLocalAudio,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorWaveformIcon(color = scheme.onSurfaceVariant, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "播放队列",
                    secondaryLabel = playback.queue.size.takeIf { it > 0 }?.let { "$it 首" },
                    onClick = onOpenQueue,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorQueueIcon(color = scheme.onSurfaceVariant, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "自定义音源",
                    secondaryLabel = activeSource?.name,
                    onClick = onOpenLxSources,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorPluginIcon(color = scheme.onSurfaceVariant, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "设置",
                    onClick = onOpenSettings,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorSettingsIcon(color = scheme.onSurfaceVariant, size = 18.dp) },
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
    val view = LocalView.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val appearance by AppearanceSettingsStore.state.collectAsState()

    var activeTab by remember { mutableIntStateOf(0) }
    var playlists by remember { mutableStateOf(LibraryStateStore.myPlaylists) }
    var radios by remember { mutableStateOf(LibraryStateStore.discoverRadios) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    fun setCoverFlowPersisted(enabled: Boolean) {
        WearHaptics.click(view)
        AppearanceSettingsStore.update { it.copy(coverFlowEnabled = enabled) }
    }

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
    val isCoverFlowActive = appearance.coverFlowEnabled && showingList.isNotEmpty() && !loading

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
                    onSwitchToList = { setCoverFlowPersisted(false) },
                )
            } else {
                WearPageSurfaceBackdrop()
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = { WearHaptics.click(view); loadData(force = true) },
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
                                        onClick = { setCoverFlowPersisted(true) },
                                        modifier = Modifier.size(44.dp),
                                    ) { VectorCoverFlowIcon(color = scheme.primary, size = 19.dp) }
                                }
                            }
                        }

                        if (loading && showingList.isEmpty()) {
                            item { Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(modifier = Modifier.size(24.dp)) } }
                        } else if (errorMsg.isNotBlank() && showingList.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(text = errorMsg, style = MaterialTheme.typography.bodySmall, color = scheme.error, textAlign = TextAlign.Center)
                                    WearM3ListButton(
                                        label = "重新加载", highlighted = true, onClick = { loadData(force = true) },
                                        leadingIcon = { VectorRefreshIcon(scheme.primary, 17.dp) },
                                    )
                                }
                            }
                        } else if (showingList.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(text = "暂无歌单", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                                    WearM3ListButton(
                                        label = "点此刷新", onClick = { loadData(force = true) },
                                        leadingIcon = { VectorRefreshIcon(scheme.primary, 17.dp) },
                                    )
                                }
                            }
                        } else {
                            items(showingList, key = { "${activeTab}_${it.id}" }) { pl ->
                                val bmp = rememberCoverBitmap(pl.cover, maxSizePx = 80)
                                // 修复封面槽错位：leadingSlotSize = 36.dp 与 36.dp 封面严格 1:1 匹配！
                                WearM3ListButton(
                                    label = pl.name,
                                    secondaryLabel = pl.trackCount.takeIf { it > 0 }?.let { "$it 首" },
                                    showChevron = true,
                                    leadingSlotSize = 36.dp,
                                    onClick = { onOpenPlaylist(pl) },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { WearTrackCover(bitmap = bmp, size = 36.dp) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
