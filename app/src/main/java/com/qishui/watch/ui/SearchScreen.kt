package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.lx.LxSearchClient
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorCloseIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearSwipeActionRow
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

    var engineKey by remember { mutableStateOf(LibraryStateStore.searchEngineKey) }
    var query by remember { mutableStateOf(LibraryStateStore.searchQuery) }
    var results by remember { mutableStateOf(LibraryStateStore.searchResults) }
    var searching by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var toastMsg by remember { mutableStateOf("") }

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
        LibraryStateStore.searchQuery = kw
        LibraryStateStore.searchEngineKey = targetEngine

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
                    errorMsg = "未搜索到「$kw」，可切其他平台重试"
                }
            }
        }
    }

    val currentTabLabel = SEARCH_ENGINE_TABS.firstOrNull { it.key == engineKey }?.label ?: "落雪聚合"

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
                                text = toastMsg.ifBlank { "搜索 · $currentTabLabel" },
                                color = if (toastMsg.isNotBlank()) scheme.primary else scheme.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // 1:1 复刻 WearSearchScreen 顶部主色圆角搜索栏 + 清空键
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                                .background(scheme.primaryContainer)
                                .padding(start = 12.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "输入歌名或歌手...",
                                        color = scheme.onPrimaryContainer.copy(alpha = 0.65f),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = scheme.onPrimaryContainer,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    cursorBrush = SolidColor(scheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (query.isNotEmpty()) {
                                TactileGlassButton(
                                    onClick = {
                                        query = ""
                                        results = emptyList()
                                        errorMsg = ""
                                        LibraryStateStore.searchQuery = ""
                                        LibraryStateStore.searchResults = emptyList()
                                    },
                                    shape = CircleShape,
                                    containerColor = scheme.surfaceContainerHigh,
                                    borderColor = Color.Transparent,
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    VectorCloseIcon(color = scheme.onSurface, size = 12.dp)
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            TactileGlassButton(
                                onClick = { doSearch() },
                                shape = CircleShape,
                                containerColor = scheme.primary,
                                pressedColor = scheme.primaryDim,
                                borderColor = Color.Transparent,
                                modifier = Modifier.size(30.dp),
                            ) {
                                if (searching) {
                                    QishuiLoadingRing(size = 14.dp, strokeWidth = 2.dp, color = scheme.onPrimary)
                                } else {
                                    VectorSearchIcon(color = scheme.onPrimary, size = 14.dp)
                                }
                            }
                        }
                    }

                    // 紧凑平台胶囊横向切换条
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            for (tab in SEARCH_ENGINE_TABS) {
                                val selected = engineKey == tab.key
                                TactileGlassButton(
                                    onClick = {
                                        engineKey = tab.key
                                        LibraryStateStore.searchEngineKey = tab.key
                                        if (query.isNotBlank()) doSearch(query, tab.key)
                                    },
                                    shape = RoundedCornerShape(50),
                                    containerColor = if (selected) scheme.primary else scheme.surfaceContainer,
                                    borderColor = Color.Transparent,
                                    modifier = Modifier.height(27.dp),
                                ) {
                                    Text(
                                        text = tab.label,
                                        color = if (selected) scheme.onPrimary else scheme.onSurface,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (engineKey != "soda" && !hasLxSources) {
                        item {
                            WearM3ListButton(
                                label = "导入落雪 .js 音源后即可播放",
                                secondaryLabel = "点此前往自定义音源",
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
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                QishuiLoadingRing(size = 24.dp, color = scheme.primary)
                            }
                        }
                    } else if (errorMsg.isNotBlank()) {
                        item {
                            Text(
                                text = errorMsg,
                                color = scheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                            )
                        }
                    } else if (results.isEmpty()) {
                        item { WearM3ListSubHeader(title = "热门搜索") }
                        itemsIndexed(HOT_KEYWORDS, key = { idx, kw -> "hot_${idx}_$kw" }) { _, kw ->
                            WearM3ListButton(
                                label = kw,
                                onClick = { doSearch(kw, engineKey) },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorSearchIcon(color = scheme.onSurfaceVariant, size = 15.dp) },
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
                                    toastMsg = "已加入下一首播放"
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
        }
    }
}
