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
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.lx.LxSearchClient
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.SearchHistoryStore
import com.qishui.watch.ui.components.VectorCloseIcon
import com.qishui.watch.ui.components.VectorHistoryIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSwipeActionRow
import com.qishui.watch.ui.components.WearTextInputOverlay
import com.qishui.watch.ui.components.WearTrackRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SearchEngineTab(val key: String, val label: String)

private val SEARCH_ENGINE_TABS = listOf(
    SearchEngineTab("lx_all", "落雪聚合"),
    SearchEngineTab("soda", "汽水官方"),
    SearchEngineTab("tx", "QQ音乐"),
    SearchEngineTab("wy", "网易云"),
    SearchEngineTab("kw", "酷我"),
    SearchEngineTab("kg", "酷狗"),
    SearchEngineTab("mg", "咪咕"),
)

private val HOT_KEYWORDS = listOf(
    "周杰伦", "林俊杰", "陈奕迅", "邓紫棋",
    "薛之谦", "陶喆", "粤语经典", "纯音乐",
)

@Composable
fun SearchScreen(
    isEmbeddedLeftPage: Boolean = false,
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onOpenLxSources: () -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val lxState by LxSourceManager.state.collectAsState()
    val playback by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val history by SearchHistoryStore.history.collectAsState()

    var engineKey by remember { mutableStateOf(LibraryStateStore.searchEngineKey) }
    var query by remember { mutableStateOf(LibraryStateStore.searchQuery) }
    var results by remember { mutableStateOf(LibraryStateStore.searchResults) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(LibraryStateStore.searchResults.isNotEmpty()) }
    var errorMsg by remember { mutableStateOf("") }
    var toastMsg by remember { mutableStateOf("") }
    var showInputOverlay by remember { mutableStateOf(false) }

    LaunchedEffect(toastMsg) {
        if (toastMsg.isNotBlank()) {
            delay(1600L)
            toastMsg = ""
        }
    }

    val hasLxSources = lxState.enabledSources().isNotEmpty()
    val activePlatforms = lxState.activePlatformCodes()

    fun doSearch(keyword: String = query, targetEngine: String = engineKey) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        query = kw
        engineKey = targetEngine
        searched = true
        LibraryStateStore.searchQuery = kw
        LibraryStateStore.searchEngineKey = targetEngine
        SearchHistoryStore.record(kw)

        scope.launch {
            searching = true
            errorMsg = ""
            if (targetEngine == "soda") {
                val page = withContext(Dispatchers.IO) { NativeBridge.searchTracks(kw) }
                searching = false
                if (page.ok) {
                    results = page.tracks
                    LibraryStateStore.searchResults = page.tracks
                    if (page.tracks.isEmpty()) errorMsg = "汽水未找到「$kw」"
                } else {
                    errorMsg = page.error.ifBlank { "汽水搜索失败，请重试" }
                }
            } else {
                val metas = withContext(Dispatchers.IO) {
                    if (targetEngine == "lx_all") {
                        val platforms = if (activePlatforms.isNotEmpty()) activePlatforms else LxPlatform.DEFAULT_PRIORITY
                        LxSearchClient.searchAggregated(kw, platforms = platforms, perPlatformLimit = 7)
                    } else {
                        LxSearchClient.searchPlatform(targetEngine, kw, limit = 20)
                    }
                }
                val mapped = metas.map { TrackItem.fromLxMeta(it) }
                searching = false
                results = mapped
                LibraryStateStore.searchResults = mapped
                if (mapped.isEmpty()) {
                    errorMsg = "未搜索到「$kw」，可切平台重试"
                }
            }
        }
    }

    val currentTabLabel = SEARCH_ENGINE_TABS.firstOrNull { it.key == engineKey }?.label ?: "落雪聚合"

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
                            Text(text = toastMsg.ifBlank { "搜索" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // 1:1 复刻 WearSearchScreen：主色搜索按钮 + 清空按钮
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WearM3ListButton(
                                label = query.ifBlank { "点此输入歌名 / 歌手" },
                                highlighted = true,
                                onClick = { showInputOverlay = true },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                                leadingIcon = { VectorSearchIcon(color = scheme.primary, size = 17.dp) },
                            )
                            if (query.isNotBlank()) {
                                FilledTonalIconButton(
                                    onClick = {
                                        query = ""
                                        results = emptyList()
                                        searched = false
                                        errorMsg = ""
                                        LibraryStateStore.searchQuery = ""
                                        LibraryStateStore.searchResults = emptyList()
                                    },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    VectorCloseIcon(color = scheme.onSurface, size = 15.dp)
                                }
                            }
                        }
                    }

                    // 1:1 复刻 WearSearchScreen：切换搜索来源按钮
                    item {
                        WearM3ListButton(
                            label = "搜索来源: $currentTabLabel",
                            onClick = {
                                val idx = SEARCH_ENGINE_TABS.indexOfFirst { it.key == engineKey }.coerceAtLeast(0)
                                val next = SEARCH_ENGINE_TABS[(idx + 1) % SEARCH_ENGINE_TABS.size].key
                                engineKey = next
                                LibraryStateStore.searchEngineKey = next
                                if (query.isNotBlank()) doSearch(query, next)
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    if (engineKey != "soda" && !hasLxSources) {
                        item {
                            WearM3ListButton(
                                label = "导入落雪 .js 音源后可播",
                                highlighted = true,
                                onClick = onOpenLxSources,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorPluginIcon(color = scheme.primary, size = 16.dp) },
                            )
                        }
                    }

                    if (searching) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    } else if (!searched) {
                        if (history.isNotEmpty()) {
                            item { WearM3ListSubHeader(title = "搜索历史", transformation = SurfaceTransformation(spec)) }
                            items(history.take(5), key = { "hist_$it" }) { kw ->
                                WearM3ListButton(
                                    label = kw,
                                    onClick = { doSearch(kw, engineKey) },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { VectorHistoryIcon(color = scheme.onSurfaceVariant, size = 16.dp) },
                                )
                            }
                            item {
                                WearM3ListButton(
                                    label = "清空搜索历史",
                                    onClick = { SearchHistoryStore.clear() },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { VectorTrashIcon(color = scheme.onSurfaceVariant, size = 15.dp) },
                                )
                            }
                        }
                        item { WearM3ListSubHeader(title = "热门搜索", transformation = SurfaceTransformation(spec)) }
                        items(HOT_KEYWORDS, key = { "hot_$it" }) { kw ->
                            WearM3ListButton(
                                label = kw,
                                onClick = { doSearch(kw, engineKey) },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorSearchIcon(color = scheme.onSurfaceVariant, size = 15.dp) },
                            )
                        }
                    } else if (errorMsg.isNotBlank() && results.isEmpty()) {
                        item {
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                            )
                        }
                    } else {
                        itemsIndexed(results, key = { idx, t -> "s_${t.sourcePlatform}_${t.id}_$idx" }) { index, track ->
                            val isCurrent = playback.currentTrack?.id == track.id
                            val badge = if (track.isLxTrack()) LxPlatform.labelOf(track.sourcePlatform) else if (engineKey == "lx_all") "汽水" else null
                            WearSwipeActionRow(
                                actionLabel = "下一首",
                                actionContainerColor = scheme.primary,
                                actionContentColor = scheme.onPrimary,
                                onAction = {
                                    PlaybackManager.addPlayNext(track)
                                    toastMsg = "已加入下一首"
                                },
                                modifier = Modifier.transformedHeight(this, spec),
                            ) {
                                WearTrackRow(
                                    track = track,
                                    onClick = { onPlayTrack(results, index) },
                                    isCurrent = isCurrent,
                                    isPlaying = isCurrent && playback.isPlaying,
                                    isOffline = track.id in dlState.downloadedIds,
                                    sourceBadge = badge,
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                        }
                    }
                }
            }

            WearTextInputOverlay(
                visible = showInputOverlay,
                title = "搜索歌曲",
                placeholder = "输入歌名、歌手或关键词",
                initialText = query,
                confirmLabel = "搜索",
                showPasteButton = true,
                onDismiss = { showInputOverlay = false },
                onConfirm = { kw ->
                    showInputOverlay = false
                    doSearch(kw, engineKey)
                },
            )
        }
    }
}
