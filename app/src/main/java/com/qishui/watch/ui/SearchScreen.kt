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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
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
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.CoverThumbnail
import com.qishui.watch.ui.components.ObsidianGlassCard
import com.qishui.watch.ui.components.PlatformColorBadge
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.SectionLabelRow
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorCloseIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.formatTrackDuration
import com.qishui.watch.ui.components.platformBrandColor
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

private val QUICK_SEARCH_CHIPS = listOf(
    "周杰伦", "林俊杰", "陈奕迅", "邓紫棋",
    "纯音乐", "粤语经典", "欧美热歌", "电音",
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
    val primary = MaterialTheme.colorScheme.primary
    val engineAccent = if (engineKey == "lx_all") primary else platformBrandColor(engineKey)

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
                    errorMsg = "未搜索到「$kw」，可切其他平台再试"
                }
            }
        }
    }

    val contentBody: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackdropCanvas(
                accentColor = engineAccent,
                secondaryColor = primary,
                intensity = 0.85f,
            )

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
                            containerColor = primary,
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
                    verticalArrangement = Arrangement.spacedBy(7.dp),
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
                                    text = if (engineKey == "soda") "探索 · 汽水" else "探索 · 落雪多源",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (isEmbeddedLeftPage) "左滑返回歌单主页" else "双引擎全网曲库",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = engineAccent,
                                )
                            }
                        }
                    }

                    // 一体化高定液态玻璃搜索胶囊（集成清空 + 主色圆形搜索按钮，告别呆板大按钮）
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color(0xE01F2533), Color(0xD6141822)),
                                    )
                                )
                                .border(
                                    width = 0.9.dp,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(engineAccent.copy(alpha = 0.55f), Color(0x18FFFFFF)),
                                    ),
                                    shape = RoundedCornerShape(50),
                                )
                                .padding(start = 11.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "搜歌名、歌手...",
                                        color = Color(0xFF8C97A8),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    cursorBrush = SolidColor(engineAccent),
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
                                    containerColor = Color(0x28FFFFFF),
                                    borderColor = Color.Transparent,
                                    modifier = Modifier.size(26.dp),
                                ) {
                                    VectorCloseIcon(color = Color(0xFFBAC5D6), size = 12.dp)
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            TactileGlassButton(
                                onClick = { doSearch() },
                                shape = CircleShape,
                                containerColor = engineAccent,
                                pressedColor = engineAccent.copy(alpha = 0.78f),
                                borderColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier.size(30.dp),
                            ) {
                                if (searching) {
                                    QishuiLoadingRing(
                                        size = 14.dp,
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF0A0D10),
                                        trackColor = Color(0x330A0D10),
                                    )
                                } else {
                                    VectorSearchIcon(color = Color(0xFF0A0D10), size = 14.dp)
                                }
                            }
                        }
                    }

                    // 彩色平台切换胶囊条
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            for (tab in SEARCH_ENGINE_TABS) {
                                val selected = engineKey == tab.key
                                val tabColor = if (tab.key == "lx_all") primary else platformBrandColor(tab.key)
                                TactileGlassButton(
                                    onClick = {
                                        engineKey = tab.key
                                        LibraryStateStore.searchEngineKey = tab.key
                                        if (query.isNotBlank()) {
                                            doSearch(query, tab.key)
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    containerColor = if (selected) tabColor else Color(0xCC171B24),
                                    borderColor = if (selected) Color.Transparent else tabColor.copy(alpha = 0.30f),
                                    modifier = Modifier.height(26.dp),
                                ) {
                                    Text(
                                        text = tab.label,
                                        color = if (selected) Color(0xFF0A0D10) else Color(0xFFE0E8F2),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (engineKey != "soda" && !hasLxSources) {
                        item {
                            ObsidianGlassCard(
                                onClick = onOpenLxSources,
                                highlighted = true,
                                accentGlow = primary,
                                cornerRadius = 18.dp,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    VectorPluginIcon(color = primary, size = 16.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "先导入落雪 .js 即可畅播",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "点此进入本地导入 / 扫码推源",
                                            color = Color(0xFFAAB6C6),
                                            fontSize = 9.5.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (searching) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    QishuiLoadingRing(size = 24.dp, color = engineAccent)
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Text(
                                        text = "正在多源检索...",
                                        color = Color(0xFFAAB4C4),
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }
                    } else if (errorMsg.isNotBlank()) {
                        item {
                            ObsidianGlassCard(onClick = { doSearch() }) {
                                Text(
                                    text = errorMsg,
                                    color = Color(0xFFD6E0EC),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    } else if (results.isEmpty()) {
                        // 唱片级空态：快捷热搜标签墙（免手表打字一键出歌）
                        item {
                            SectionLabelRow(title = "快捷热搜", trailing = "点选即搜", accentColor = engineAccent)
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                for (rowTags in QUICK_SEARCH_CHIPS.chunked(2)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        for (tag in rowTags) {
                                            TactileGlassButton(
                                                onClick = { doSearch(tag, engineKey) },
                                                shape = RoundedCornerShape(14.dp),
                                                containerColor = Color(0xCC171B25),
                                                borderColor = Color(0x22FFFFFF),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(34.dp),
                                            ) {
                                                Text(
                                                    text = tag,
                                                    color = Color(0xFFE6EEF8),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            SectionLabelRow(title = "搜索结果", trailing = "${results.size} 首", accentColor = engineAccent)
                        }
                        itemsIndexed(
                            items = results,
                            key = { idx, t -> "s_${t.sourcePlatform}_${t.id}_$idx" },
                        ) { index, track ->
                            val coverBmp = rememberCoverBitmap(track.cover, maxSizePx = 72)
                            ObsidianGlassCard(
                                onClick = { onPlayTrack(results, index) },
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    CoverThumbnail(
                                        bitmap = coverBmp,
                                        fallbackText = if (track.isLxTrack()) LxPlatform.labelOf(track.sourcePlatform).take(1) else "${index + 1}",
                                        size = 36.dp,
                                        cornerRadius = 10.dp,
                                    )
                                    Spacer(modifier = Modifier.width(9.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = track.name,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (track.isLxTrack()) {
                                                PlatformColorBadge(track.sourcePlatform, LxPlatform.labelOf(track.sourcePlatform))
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
