package com.qishui.watch.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.qishui.watch.state.DownloadUiTracker
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.ListeningStatsStore
import com.qishui.watch.state.SearchHistoryStore
import com.qishui.watch.ui.components.VectorChecklistIcon
import com.qishui.watch.ui.components.VectorCloseIcon
import com.qishui.watch.ui.components.VectorHistoryIcon
import com.qishui.watch.ui.components.VectorMicIcon
import com.qishui.watch.ui.components.VectorMusicNoteIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSegmentedTabRow
import com.qishui.watch.ui.components.WearSelectableTrackRow
import com.qishui.watch.ui.components.WearTextInputOverlay
import com.qishui.watch.ui.components.WearToastHost
import com.qishui.watch.ui.components.WearTrackRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SearchEngineTab(val key: String, val label: String)

private val SEARCH_ROW_1 = listOf(
    SearchEngineTab("lx_all", "聚合"),
    SearchEngineTab("soda", "汽水"),
    SearchEngineTab("tx", "QQ"),
    SearchEngineTab("wy", "网易"),
)
private val SEARCH_ROW_2 = listOf(
    SearchEngineTab("kw", "酷我"),
    SearchEngineTab("kg", "酷狗"),
    SearchEngineTab("mg", "咪咕"),
)

// 曲风与场景探索标签（不再写死固定歌手名单）
private val DISCOVER_MOODS = listOf(
    "华语流行" to "粤语经典",
    "欧美热单" to "轻音乐",
    "运动燃曲" to "深夜民谣",
)

@Composable
fun SearchScreen(
    isEmbeddedLeftPage: Boolean = false,
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onOpenLxSources: () -> Unit,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val lxState by LxSourceManager.state.collectAsState()
    val playback by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val history by SearchHistoryStore.history.collectAsState()
    val stats by ListeningStatsStore.state.collectAsState()

    var engineKey by remember { mutableStateOf(LibraryStateStore.searchEngineKey) }
    var query by remember { mutableStateOf(LibraryStateStore.searchQuery) }
    var results by remember { mutableStateOf(LibraryStateStore.searchResults) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(LibraryStateStore.searchResults.isNotEmpty()) }
    var errorMsg by remember { mutableStateOf("") }
    var showInputOverlay by remember { mutableStateOf(false) }
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val hasLxSources = lxState.enabledSources().isNotEmpty()
    val activePlatforms = lxState.activePlatformCodes()

    fun doSearch(keyword: String = query, targetEngine: String = engineKey) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        query = kw; engineKey = targetEngine; searched = true; selectMode = false; selectedIds = emptySet()
        LibraryStateStore.searchQuery = kw; LibraryStateStore.searchEngineKey = targetEngine
        SearchHistoryStore.record(kw)
        scope.launch {
            searching = true; errorMsg = ""
            if (targetEngine == "soda") {
                val page = withContext(Dispatchers.IO) { NativeBridge.searchTracks(kw) }
                searching = false
                if (page.ok) {
                    results = page.tracks; LibraryStateStore.searchResults = page.tracks
                    if (page.tracks.isEmpty()) errorMsg = "汽水未找到「$kw」"
                } else errorMsg = page.error.ifBlank { "搜索失败，请重试" }
            } else {
                val metas = withContext(Dispatchers.IO) {
                    if (targetEngine == "lx_all") LxSearchClient.searchAggregated(kw, activePlatforms.ifEmpty { LxPlatform.DEFAULT_PRIORITY }, 7)
                    else LxSearchClient.searchPlatform(targetEngine, kw, 20)
                }
                val mapped = metas.map { TrackItem.fromLxMeta(it) }
                searching = false; results = mapped; LibraryStateStore.searchResults = mapped
                if (mapped.isEmpty()) errorMsg = "当前平台未找到「$kw」"
            }
        }
    }

    val voiceSearchLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
            if (!spoken.isNullOrBlank()) {
                WearHaptics.confirm(view)
                doSearch(spoken, engineKey)
            }
        }
    }

    fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "说出歌名或歌手")
        }
        runCatching { voiceSearchLauncher.launch(intent) }.onFailure {
            WearHaptics.reject(view)
            WearToastHost.show("未检测到语音听写，请点搜索输入", isError = true)
            showInputOverlay = true
        }
    }

    val showDownloadEdge = selectMode && selectedIds.isNotEmpty()

    val listBody: @Composable (PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(
            state = listState, contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    val title = when {
                        selectMode && selectedIds.isNotEmpty() -> "已选 ${selectedIds.size} 首"
                        selectMode -> "多选下载"
                        else -> "搜索发现"
                    }
                    Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (selectMode) {
                item {
                    val downloadable = results.filter { it.id !in dlState.downloadedIds }
                    val allChecked = downloadable.isNotEmpty() && selectedIds.size >= downloadable.size
                    WearSegmentedTabRow(
                        leftLabel = if (allChecked) "取消全选" else "全选未下",
                        rightLabel = "退出",
                        selectedIndex = if (allChecked) 0 else -1,
                        onSelect = { idx ->
                            if (idx == 0) { if (downloadable.isNotEmpty()) selectedIds = if (allChecked) emptySet() else downloadable.map { it.id }.toSet() }
                            else { selectMode = false; selectedIds = emptySet() }
                        },
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            } else {
                // 顶部：搜索输入胶囊 + 直达语音听写键（或清空/多选键）
                item {
                    Row(modifier = Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        WearM3ListButton(
                            label = query.ifBlank { "搜歌名或歌手" }, highlighted = true,
                            onClick = { showInputOverlay = true },
                            modifier = Modifier.weight(1f).height(44.dp),
                            leadingIcon = { VectorSearchIcon(color = scheme.primary, size = 18.dp) },
                        )
                        if (query.isNotBlank()) {
                            FilledTonalIconButton(
                                onClick = {
                                    WearHaptics.click(view)
                                    query = ""; results = emptyList(); searched = false; errorMsg = ""
                                    LibraryStateStore.searchQuery = ""; LibraryStateStore.searchResults = emptyList()
                                },
                                modifier = Modifier.size(44.dp),
                            ) { VectorCloseIcon(color = scheme.onSurface, size = 16.dp) }
                            if (results.isNotEmpty()) {
                                FilledTonalIconButton(
                                    onClick = { WearHaptics.click(view); selectMode = true; selectedIds = emptySet() },
                                    modifier = Modifier.size(44.dp),
                                ) { VectorChecklistIcon(color = scheme.primary, size = 18.dp) }
                            }
                        } else {
                            FilledTonalIconButton(
                                onClick = ::startVoiceSearch,
                                modifier = Modifier.size(44.dp),
                            ) { VectorMicIcon(color = scheme.primary, size = 19.dp) }
                        }
                    }
                }

                // 一步全览 7 平台选择器（2 行紧凑胶囊，一眼看全、一步直选，彻底告别循环 7 次点过头！）
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(SEARCH_ROW_1, SEARCH_ROW_2).forEach { rowTabs ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            ) {
                                for (tab in rowTabs) {
                                    val selected = engineKey == tab.key
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerLow)
                                            .clickable {
                                                if (!selected) {
                                                    WearHaptics.tick(view)
                                                    engineKey = tab.key
                                                    LibraryStateStore.searchEngineKey = tab.key
                                                    if (query.isNotBlank()) doSearch(query, tab.key)
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = tab.label,
                                            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (engineKey != "soda" && !hasLxSources && !selectMode) {
                item {
                    WearM3ListButton(
                        label = "导入落雪音源后可播", highlighted = true, showChevron = true, onClick = onOpenLxSources,
                        transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorPluginIcon(color = scheme.primary, size = 17.dp) },
                    )
                }
            }

            if (searching) {
                item { Box(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(modifier = Modifier.size(24.dp)) } }
            } else if (!searched) {
                // 分区 1：搜索历史（带撤销清空）
                if (history.isNotEmpty()) {
                    item { WearM3ListSubHeader("搜索历史", transformation = SurfaceTransformation(spec)) }
                    items(history.take(4), key = { "hist_$it" }) { kw ->
                        WearM3ListButton(
                            label = kw, onClick = { doSearch(kw, engineKey) },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorHistoryIcon(scheme.onSurfaceVariant, 17.dp) },
                        )
                    }
                    item {
                        WearM3ListButton(
                            label = "清空搜索历史",
                            onClick = {
                                val snapshot = history.toList()
                                SearchHistoryStore.clear()
                                WearToastHost.showWithUndo("已清空搜索历史") {
                                    for (old in snapshot.reversed()) SearchHistoryStore.record(old)
                                }
                            },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTrashIcon(scheme.onSurfaceVariant, 16.dp) },
                        )
                    }
                }

                // 分区 2：最近常听（来自真实收听统计，不再写死假热门）
                if (stats.topTracks.isNotEmpty()) {
                    item { WearM3ListSubHeader("最近常听", transformation = SurfaceTransformation(spec)) }
                    items(stats.topTracks.take(3), key = { "fav_${it.title}" }) { item ->
                        WearM3ListButton(
                            label = item.title,
                            secondaryLabel = item.subtitle,
                            highlighted = true,
                            onClick = { doSearch("${item.title} ${item.subtitle}".trim(), engineKey) },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorMusicNoteIcon(scheme.primary, 17.dp) },
                        )
                    }
                }

                // 分区 3：曲风探索（双列圆润标签卡片，与历史列表明显区分）
                item { WearM3ListSubHeader("探索曲风", transformation = SurfaceTransformation(spec)) }
                for ((leftMood, rightMood) in DISCOVER_MOODS) {
                    item(key = "mood_${leftMood}_$rightMood") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            listOf(leftMood, rightMood).forEach { mood ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(scheme.surfaceContainer)
                                        .clickable { WearHaptics.click(view); doSearch(mood, engineKey) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(text = mood, color = scheme.onSurface, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            } else if (errorMsg.isNotBlank() && results.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(text = errorMsg, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        WearM3ListButton(
                            label = if (engineKey == "lx_all") "重新输入" else "切到聚合重试",
                            highlighted = true,
                            onClick = {
                                if (engineKey == "lx_all") showInputOverlay = true
                                else doSearch(query, "lx_all")
                            },
                        )
                    }
                }
            } else {
                itemsIndexed(results, key = { idx, t -> "s_${t.sourcePlatform}_${t.id}_$idx" }) { index, track ->
                    val isOffline = track.id in dlState.downloadedIds
                    if (selectMode) {
                        val isQueued = track.id == dlState.activeTrackId || track.id in dlState.queuedIds
                        val disabledTag = when { isOffline -> "已离线"; isQueued -> "队列中"; else -> null }
                        val isSelected = track.id in selectedIds
                        WearSelectableTrackRow(
                            track = track, selected = isSelected, disabledTag = disabledTag,
                            onToggle = { selectedIds = if (isSelected) selectedIds - track.id else selectedIds + track.id },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    } else {
                        val isCurrent = playback.currentTrack?.id == track.id
                        val badge = if (track.isLxTrack()) LxPlatform.labelOf(track.sourcePlatform) else if (engineKey == "lx_all") "汽水" else null
                        WearTrackRow(
                            track = track, onClick = { onPlayTrack(results, index) },
                            isCurrent = isCurrent, isPlaying = isCurrent && playback.isPlaying, isOffline = isOffline,
                            sourceBadge = badge, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                }
            }
        }
    }

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = { if (selectMode) { selectMode = false; selectedIds = emptySet() } else onBack() },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            if (showDownloadEdge) {
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = {
                                WearHaptics.confirm(view)
                                val chosen = results.filter { it.id in selectedIds }
                                for (t in chosen) {
                                    DownloadUiTracker.recordEnqueued(t)
                                    DownloadManager.enqueueTrack(t) { msg ->
                                        DownloadUiTracker.handleEnqueueCallback(t, msg)
                                    }
                                }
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
            WearTextInputOverlay(
                visible = showInputOverlay, title = "搜索歌曲", placeholder = "歌名 / 歌手", initialText = query, confirmLabel = "搜索",
                showPasteButton = true, showVoiceButton = true,
                onDismiss = { showInputOverlay = false },
                onConfirm = { kw -> showInputOverlay = false; doSearch(kw, engineKey) },
            )
        }
    }
}
