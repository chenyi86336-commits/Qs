package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.lx.LxSearchClient
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.CoverThumbnail
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.formatTrackDuration
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlinx.coroutines.Dispatchers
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

@Composable
fun SearchScreen(
    isEmbeddedLeftPage: Boolean = false,
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onOpenLxSources: () -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val lxState by LxSourceManager.state.collectAsState()

    var engineKey by remember { mutableStateOf(LibraryStateStore.searchEngineKey) }
    var query by remember { mutableStateOf(LibraryStateStore.searchQuery) }
    var results by remember { mutableStateOf(LibraryStateStore.searchResults) }
    var searching by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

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
                    errorMsg = "未搜索到「$kw」相关曲目，可切换其他平台再试"
                }
            }
        }
    }

    val contentBody: @Composable () -> Unit = {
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
                        onClick = onBack,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = if (isEmbeddedLeftPage) "回到歌单 →" else "返回",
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
                                    text = if (engineKey == "soda") "搜索 · 汽水音乐" else "搜索 · 落雪多源",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (isEmbeddedLeftPage) "向左滑回主页歌单" else "支持汽水与落雪 5 平台",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // 顶部搜索来源横向切换条（落雪聚合 / 汽水 / QQ / 网易 / 酷我 / 酷狗 / 咪咕）
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            for (tab in SEARCH_ENGINE_TABS) {
                                val selected = engineKey == tab.key
                                TactileGlassButton(
                                    onClick = {
                                        engineKey = tab.key
                                        LibraryStateStore.searchEngineKey = tab.key
                                        if (query.isNotBlank()) {
                                            doSearch(query, tab.key)
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    containerColor = if (selected) MaterialTheme.colorScheme.primary else Color(0xFF171A21),
                                    borderColor = if (selected) Color.Transparent else Color(0x28FFFFFF),
                                    modifier = Modifier.height(26.dp),
                                ) {
                                    Text(
                                        text = tab.label,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else Color(0xFFD6E2F0),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    // 落雪搜索下若未导入 .js 音源，提供一键直达导入提示条
                    if (engineKey != "soda" && !hasLxSources) {
                        item {
                            Card(
                                onClick = onOpenLxSources,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = Color(0xFF1A1F2B),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            ) {
                                Text(
                                    text = "点此导入落雪 .js 音源后即可播放",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "支持内置文件管理器批量导入本地 .js",
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "点此输入歌名或歌手...",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    item {
                        Button(
                            onClick = { doSearch() },
                            enabled = !searching && query.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        ) {
                            Text(if (searching) "搜索中..." else "立即搜索")
                        }
                    }

                    if (searching) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                QishuiLoadingRing(size = 24.dp)
                            }
                        }
                    } else if (errorMsg.isNotBlank()) {
                        item {
                            Card(
                                onClick = { doSearch() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                            ) {
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = results,
                            key = { idx, t -> "s_${t.sourcePlatform}_${t.id}_$idx" },
                        ) { index, track ->
                            val coverBmp = rememberCoverBitmap(track.cover, maxSizePx = 72)
                            Card(
                                onClick = { onPlayTrack(results, index) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    CoverThumbnail(
                                        bitmap = coverBmp,
                                        fallbackText = if (track.isLxTrack()) LxPlatform.labelOf(track.sourcePlatform).take(1) else "${index + 1}",
                                        size = 34.dp,
                                        cornerRadius = 9.dp,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = track.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (track.isLxTrack()) {
                                                AccentBadge(label = LxPlatform.labelOf(track.sourcePlatform))
                                            } else if (track.isVip) {
                                                AccentBadge(label = "VIP")
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(1.dp))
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
                    }
                }
            }
        }
    }

    if (isEmbeddedLeftPage) {
        contentBody()
    } else {
        WatchSwipeDismissContainer(
            edgeOnly = false,
            onDismiss = onBack,
        ) {
            contentBody()
        }
    }
}
