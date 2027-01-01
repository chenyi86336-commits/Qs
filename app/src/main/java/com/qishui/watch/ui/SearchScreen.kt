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
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.lx.LxSearchClient
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.SearchHistoryStore
import com.qishui.watch.ui.components.VectorChecklistIcon
import com.qishui.watch.ui.components.VectorCloseIcon
import com.qishui.watch.ui.components.VectorHistoryIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSelectableTrackRow
import com.qishui.watch.ui.components.WearTextInputOverlay
import com.qishui.watch.ui.components.WearTrackRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SearchEngineTab(val key: String, val label: String)

private val SEARCH_ENGINE_TABS = listOf(
    SearchEngineTab("lx_all", "落雪聚合"),
    SearchEngineTab("soda", "汽水"),
    SearchEngineTab("tx", "QQ"),
    SearchEngineTab("wy", "网易"),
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
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(toastMsg) {
        if (toastMsg.isNotBlank()) {
            delay(1700L)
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
        selectMode = false
        selectedIds = emptySet()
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
                    if (page.tracks.isEmpty()) errorMsg = "未找到「$kw」"
                } else {
                    errorMsg = page.error.ifBlank { "搜索失败" }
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
                    errorMsg = "未找到「$kw」"
                }
            }
        }
    }

    val currentTabLabel = SEARCH_ENGINE_TABS.firstOrNull { it.key == engineKey }?.label ?: "落雪聚合"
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
                    val title = when {
                        selectMode && selectedIds.isNotEmpty() -> "已选 ${selectedIds.size} 首"
                        selectMode -> "选择下载曲目"
                        toastMsg.isNotBlank() -> toastMsg
                        else -> "搜索"
                    }
                    Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (selectMode) {
                item {
                    val downloadable = results.filter { it.id !in dlState.downloadedIds }
                    val allChecked = downloadable.isNotEmpty() && selectedIds.size >= downloadable.size
                    Row(
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WearM3ListButton(
                            label = if (allChecked) "取消全选" else "全选未下",
                            highlighted = allChecked,
                            enabled = downloadable.isNotEmpty(),
                            onClick = {
                                selectedIds = if (allChecked) emptySet() else downloadable.map { it.id }.toSet()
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
                            label = query.ifBlank { "搜索歌名或歌手" },
                            highlighted = true,
                            onClick = { showInputOverlay = true },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.weight(1f),
                            leadingIcon = { VectorSearchIcon(color = scheme.primary, size = 18.dp) },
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
                                modifier = Modifier.size(46.dp),
                            ) {
                                VectorCloseIcon(color = scheme.onSurface, size = 16.dp)
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WearM3ListButton(
                            label = "平台: $currentTabLabel",
                            onClick = {
                                val idx = SEARCH_ENGINE_TABS.indexOfFirst { it.key == engineKey }.coerceAtLeast(0)
                                val next = SEARCH_ENGINE_TABS[(idx + 1) % SEARCH_ENGINE_TABS.size].key
                                engineKey = next
                                LibraryStateStore.searchEngineKey = next
                                if (query.isNotBlank()) doSearch(query, next)
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.weight(1f),
                        )
                        if (results.isNotEmpty()) {
                            FilledTonalIconButton(
                                onClick = {
                                    selectMode = true
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.size(46.dp),
                            ) {
                                VectorChecklistIcon(color = scheme.primary, size = 19.dp)
                            }
                        }
                    }
                }
            }

            if (engineKey != "soda" && !hasLxSources && !selectMode) {
                item {
                    WearM3ListButton(
                        label = "导入落雪音源",
                        highlighted = true,
                        onClick = onOpenLxSources,
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorPluginIcon(color = scheme.primary, size = 17.dp) },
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
                    item { WearM3ListSubHeader(title = "历史", transformation = SurfaceTransformation(spec)) }
                    items(history.take(5), key = { "hist_$it" }) { kw ->
                        WearM3ListButton(
                            label = kw,
                            onClick = { doSearch(kw, engineKey) },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorHistoryIcon(color = scheme.onSurfaceVariant, size = 17.dp) },
                        )
                    }
                    item {
                        WearM3ListButton(
                            label = "清空历史",
                            onClick = { SearchHistoryStore.clear() },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTrashIcon(color = scheme.onSurfaceVariant, size = 16.dp) },
                        )
                    }
                }
                item { WearM3ListSubHeader(title = "热门", transformation = SurfaceTransformation(spec)) }
                items(HOT_KEYWORDS, key = { "hot_$it" }) { kw ->
                    WearM3ListButton(
                        label = kw,
                        onClick = { doSearch(kw, engineKey) },
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorSearchIcon(color = scheme.onSurfaceVariant, size = 16.dp) },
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
                        val badge = if (track.isLxTrack()) LxPlatform.labelOf(track.sourcePlatform) else if (engineKey == "lx_all") "汽水" else null
                        WearTrackRow(
                            track = track,
                            onClick = { onPlayTrack(results, index) },
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && playback.isPlaying,
                            isOffline = isOffline,
                            sourceBadge = badge,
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
                                val chosen = results.filter { it.id in selectedIds }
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

            WearTextInputOverlay(
                visible = showInputOverlay,
                title = "搜索",
                placeholder = "歌名 / 歌手",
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
