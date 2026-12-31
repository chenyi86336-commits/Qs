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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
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
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorFolderIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorPlaylistIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorQueueIcon
import com.qishui.watch.ui.components.VectorRadioIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearCompactBadge
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearTrackCover
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 1:1 复刻 lx-music-compose `WearHomeBrowseScreen.kt`（顶层三屏 Pager 的左页 Page 0）：
 * 极简清爽的 Wear MD3 弧形缩放主菜单，将汽水音乐（歌单/漫游）与落雪（发现搜歌/自定义音源/本地文件）无缝合为一体。
 */
@Composable
fun WearBrowseHomeScreen(
    account: AccountInfo?,
    isLoggedIn: Boolean,
    onOpenDiscoverSearch: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onStartRoaming: () -> Unit,
    onOpenRoamingScenes: () -> Unit,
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

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(top = 34.dp, start = 10.dp, end = 10.dp, bottom = 26.dp),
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(
                        text = "浏览",
                        color = scheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (!isLoggedIn) {
                item {
                    WearM3ListButton(
                        label = "扫码登录汽水音乐",
                        secondaryLabel = "同步歌单 · 私人漫游 · 红心",
                        highlighted = true,
                        onClick = onOpenQrLogin,
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorPersonIcon(color = scheme.primary, size = 18.dp) },
                    )
                }
            }

            item {
                WearM3ListButton(
                    label = "发现与搜索",
                    secondaryLabel = if (activeSource != null) "落雪多平台 · 汽水搜歌" else "汽水全库搜索",
                    onClick = onOpenDiscoverSearch,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorSearchIcon(color = scheme.onSurface, size = 18.dp) },
                )
            }

            item {
                val sub = when {
                    !isLoggedIn -> "需先登录汽水账号"
                    playlistCount > 0 -> "$playlistCount 个歌单${if (account?.isVip == true) " · VIP" else ""}"
                    else -> account?.nickname?.ifBlank { "汽水我的歌单与电台" } ?: "汽水我的歌单与电台"
                }
                WearM3ListButton(
                    label = "汽水歌单",
                    secondaryLabel = sub,
                    onClick = { if (isLoggedIn) onOpenPlaylists() else onOpenQrLogin() },
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorPlaylistIcon(color = scheme.onSurface, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "私人漫游",
                    secondaryLabel = if (playback.isRoaming && playback.isPlaying) {
                        "正在漫游 · ${playback.roamingScene.text}"
                    } else {
                        "当前场景 · ${roamingScene.text}"
                    },
                    highlighted = playback.isRoaming,
                    onClick = { if (isLoggedIn) onStartRoaming() else onOpenQrLogin() },
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = {
                        VectorRadioIcon(
                            color = if (playback.isRoaming) scheme.primary else scheme.onSurface,
                            size = 18.dp,
                        )
                    },
                )
            }

            if (isLoggedIn) {
                item {
                    WearM3ListButton(
                        label = "切换漫游场景",
                        secondaryLabel = "助眠 · 运动 · 专注 · 欧美等",
                        onClick = onOpenRoamingScenes,
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorTuneIcon(color = scheme.onSurfaceVariant, size = 17.dp) },
                    )
                }
            }

            item {
                WearM3ListButton(
                    label = "离线下载",
                    secondaryLabel = if (dlState.tracks.isNotEmpty()) "${dlState.tracks.size} 首 · ${dlState.formattedTotalSize()}" else "暂无离线歌曲",
                    onClick = onOpenDownloads,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorDownloadIcon(color = scheme.onSurface, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "播放队列",
                    secondaryLabel = if (playback.queue.isNotEmpty()) "${playback.queue.size} 首" else "队列为空",
                    onClick = onOpenQueue,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorQueueIcon(color = scheme.onSurface, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "自定义音源",
                    secondaryLabel = activeSource?.name ?: "尚未导入落雪 .js 音源",
                    onClick = onOpenLxSources,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorPluginIcon(color = scheme.primary, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "本地文件",
                    secondaryLabel = "浏览手表目录导入 .js",
                    onClick = onOpenLocalFilePicker,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorFolderIcon(color = scheme.onSurface, size = 18.dp) },
                )
            }

            item {
                WearM3ListButton(
                    label = "设置",
                    secondaryLabel = "音质 · 路由 · 外观 · 账号",
                    onClick = onOpenSettings,
                    transformation = SurfaceTransformation(spec),
                    modifier = Modifier.transformedHeight(this, spec),
                    leadingIcon = { VectorTuneIcon(color = scheme.onSurface, size = 18.dp) },
                )
            }
        }
    }
}

/**
 * 汽水歌单与发现电台页（原生 Wear MD3 风格，支持封面与电台切换）
 */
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

    var activeTab by remember { mutableIntStateOf(0) } // 0 = 我的歌单, 1 = 发现电台
    var playlists by remember { mutableStateOf(LibraryStateStore.myPlaylists) }
    var radios by remember { mutableStateOf(LibraryStateStore.discoverRadios) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    fun loadData(force: Boolean) {
        scope.launch {
            if (activeTab == 0) {
                if (!force && LibraryStateStore.myPlaylistsLoaded && playlists.isNotEmpty()) return@launch
                loading = true
                errorMsg = ""
                val res = withContext(Dispatchers.IO) { NativeBridge.getMyPlaylists("", 40) }
                loading = false
                if (res.ok) {
                    playlists = res.playlists
                    LibraryStateStore.myPlaylists = res.playlists
                    LibraryStateStore.myPlaylistsLoaded = true
                } else {
                    errorMsg = res.error.ifBlank { "拉取歌单失败" }
                }
            } else {
                if (!force && LibraryStateStore.discoverLoaded && radios.isNotEmpty()) return@launch
                loading = true
                errorMsg = ""
                val res = withContext(Dispatchers.IO) {
                    val r = NativeBridge.getDiscoverRadios()
                    if (r.ok && r.playlists.isNotEmpty()) r else NativeBridge.getRecommendPlaylists()
                }
                loading = false
                if (res.ok) {
                    radios = res.playlists
                    LibraryStateStore.discoverRadios = res.playlists
                    LibraryStateStore.discoverLoaded = true
                } else {
                    errorMsg = res.error.ifBlank { "拉取发现电台失败" }
                }
            }
        }
    }

    LaunchedEffect(activeTab) {
        loadData(force = false)
    }

    val showingList = if (activeTab == 0) playlists else radios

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
                        onClick = { loadData(force = true) },
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ),
                    ) {
                        Text(text = if (loading) "刷新中" else "刷新", fontWeight = FontWeight.SemiBold)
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = account?.nickname?.ifBlank { "汽水歌单" } ?: "汽水歌单",
                                    color = scheme.onSurface,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (account?.isVip == true) {
                                    WearCompactBadge("VIP", scheme.primaryContainer, scheme.primary)
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WearM3ListButton(
                                label = "我的歌单",
                                highlighted = activeTab == 0,
                                onClick = { activeTab = 0 },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                            )
                            WearM3ListButton(
                                label = "精选电台",
                                highlighted = activeTab == 1,
                                onClick = { activeTab = 1 },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (loading && showingList.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                QishuiLoadingRing(size = 24.dp, color = scheme.primary)
                            }
                        }
                    } else if (errorMsg.isNotBlank() && showingList.isEmpty()) {
                        item {
                            Text(
                                text = errorMsg,
                                color = scheme.error,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                            )
                        }
                    } else if (showingList.isEmpty()) {
                        item {
                            Text(
                                text = "暂无歌单，点底部刷新重试",
                                color = scheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            )
                        }
                    } else {
                        items(showingList, key = { "${activeTab}_${it.id}" }) { pl ->
                            val bmp = rememberCoverBitmap(pl.cover, maxSizePx = 80)
                            val sub = buildString {
                                if (pl.trackCount > 0) append("${pl.trackCount} 首")
                                if (pl.creator.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(pl.creator)
                                }
                            }.ifBlank { "汽水歌单" }
                            WearM3ListButton(
                                label = pl.name,
                                secondaryLabel = sub,
                                onClick = { onOpenPlaylist(pl) },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = {
                                    WearTrackCover(bitmap = bmp, size = 32.dp)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
