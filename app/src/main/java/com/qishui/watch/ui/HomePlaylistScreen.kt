package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
import com.qishui.watch.bridge.FeedScene
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.CoverThumbnail
import com.qishui.watch.ui.components.MiniEqualizerBars
import com.qishui.watch.ui.components.NowPlayingMiniCard
import com.qishui.watch.ui.components.ObsidianGlassCard
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.SectionLabelRow
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorChevronRightIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorPaletteIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorSearchIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.theme.DynamicColorExtractor
import com.qishui.watch.ui.theme.ThemePreset
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomePlaylistScreen(
    account: AccountInfo?,
    currentPreset: ThemePreset,
    selectedRoamingScene: FeedScene,
    onSelectPlaylist: (PlaylistItem) -> Unit,
    onStartRoaming: (FeedScene) -> Unit,
    onOpenRoamingScenes: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenLxSources: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onNeedRelogin: () -> Unit,
    onCoverColorExtracted: (Color, List<Color>) -> Unit,
    onAccountUpdated: (AccountInfo) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState(
        initialAnchorItemIndex = LibraryStateStore.homeScrollIndex,
        initialAnchorItemScrollOffset = LibraryStateStore.homeScrollOffset,
    )
    val transformationSpec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val playbackState by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val lxState by LxSourceManager.state.collectAsState()

    var activeTab by remember { mutableIntStateOf(0) }

    var playlists by remember { mutableStateOf(LibraryStateStore.myPlaylists) }
    var loadingMy by remember { mutableStateOf(!LibraryStateStore.myPlaylistsLoaded) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(LibraryStateStore.myPlaylistsHasMore) }
    var nextCursor by remember { mutableStateOf(LibraryStateStore.myPlaylistsNextCursor) }
    var errorMy by remember { mutableStateOf("") }

    var discoverRadios by remember { mutableStateOf(LibraryStateStore.discoverRadios) }
    var recommendList by remember { mutableStateOf(LibraryStateStore.recommendPlaylists) }
    var loadingDiscover by remember { mutableStateOf(false) }
    var errorDiscover by remember { mutableStateOf("") }

    DisposableEffect(listState) {
        onDispose {
            LibraryStateStore.homeScrollIndex = listState.anchorItemIndex
            LibraryStateStore.homeScrollOffset = listState.anchorItemScrollOffset
        }
    }

    fun loadMyPlaylists(force: Boolean) {
        if (!force && LibraryStateStore.myPlaylistsLoaded && LibraryStateStore.myPlaylists.isNotEmpty()) {
            playlists = LibraryStateStore.myPlaylists
            hasMore = LibraryStateStore.myPlaylistsHasMore
            nextCursor = LibraryStateStore.myPlaylistsNextCursor
            loadingMy = false
            LikedTrackStore.warmUp(playlists)
            return
        }
        scope.launch {
            loadingMy = true
            errorMy = ""
            val acct = withContext(Dispatchers.IO) { NativeBridge.getAccountInfo() }
            if (acct.ok && acct.loggedIn) {
                onAccountUpdated(acct)
            }
            val page = withContext(Dispatchers.IO) { NativeBridge.getMyPlaylists("", 30) }
            loadingMy = false
            if (page.ok) {
                playlists = page.playlists
                hasMore = page.hasMore
                nextCursor = page.nextCursor
                LibraryStateStore.myPlaylists = page.playlists
                LibraryStateStore.myPlaylistsHasMore = page.hasMore
                LibraryStateStore.myPlaylistsNextCursor = page.nextCursor
                LibraryStateStore.myPlaylistsLoaded = true
                LikedTrackStore.warmUp(page.playlists)
            } else {
                errorMy = page.error.ifBlank { "拉取歌单失败" }
            }
        }
    }

    fun loadDiscover(force: Boolean) {
        if (!force && LibraryStateStore.discoverLoaded && (discoverRadios.isNotEmpty() || recommendList.isNotEmpty())) {
            discoverRadios = LibraryStateStore.discoverRadios
            recommendList = LibraryStateStore.recommendPlaylists
            return
        }
        scope.launch {
            loadingDiscover = true
            errorDiscover = ""
            val radiosPage = withContext(Dispatchers.IO) { NativeBridge.getDiscoverRadios() }
            val recPage = withContext(Dispatchers.IO) { NativeBridge.getRecommendPlaylists() }
            loadingDiscover = false
            if (radiosPage.ok) {
                discoverRadios = radiosPage.playlists
                LibraryStateStore.discoverRadios = radiosPage.playlists
            }
            if (recPage.ok) {
                recommendList = recPage.playlists
                LibraryStateStore.recommendPlaylists = recPage.playlists
            }
            if (radiosPage.ok || recPage.ok) {
                LibraryStateStore.discoverLoaded = true
            } else {
                errorDiscover = recPage.error.ifBlank { radiosPage.error.ifBlank { "拉取发现内容失败" } }
            }
        }
    }

    fun loadMoreMy() {
        if (loadingMore || !hasMore || nextCursor.isBlank()) return
        scope.launch {
            loadingMore = true
            val page = withContext(Dispatchers.IO) { NativeBridge.getMyPlaylists(nextCursor, 30) }
            loadingMore = false
            if (page.ok) {
                val existingIds = playlists.map { it.id }.toHashSet()
                val appended = page.playlists.filter { it.id.isNotBlank() && it.id !in existingIds }
                val merged = playlists + appended
                playlists = merged
                hasMore = page.hasMore
                nextCursor = page.nextCursor
                LibraryStateStore.myPlaylists = merged
                LibraryStateStore.myPlaylistsHasMore = page.hasMore
                LibraryStateStore.myPlaylistsNextCursor = page.nextCursor
            } else {
                errorMy = page.error.ifBlank { "加载更多失败" }
            }
        }
    }

    LaunchedEffect(Unit) {
        DownloadManager.ensureLoaded()
        if (!LibraryStateStore.myPlaylistsLoaded) {
            loadMyPlaylists(force = false)
        } else {
            LikedTrackStore.warmUp(LibraryStateStore.myPlaylists)
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 1 && !LibraryStateStore.discoverLoaded) {
            loadDiscover(force = false)
        }
    }

    val firstCoverUrl = playlists.firstOrNull { it.cover.isNotBlank() }?.cover.orEmpty()
    val firstCoverBitmap = rememberCoverBitmap(firstCoverUrl)
    LaunchedEffect(firstCoverBitmap, currentPreset, playbackState.currentTrack) {
        if (currentPreset == ThemePreset.DYNAMIC_COVER &&
            playbackState.currentTrack == null &&
            firstCoverBitmap != null
        ) {
            val (seed, pal) = withContext(Dispatchers.Default) {
                val p = DynamicColorExtractor.extractSixColorPalette(firstCoverBitmap, ThemePreset.MINT_SODA.previewPrimary)
                DynamicColorExtractor.normalizeAmoledAccent(p.first()) to p
            }
            onCoverColorExtracted(seed, pal)
        }
    }

    val enabledLxCount = lxState.enabledSources().size
    val primary = MaterialTheme.colorScheme.primary

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientBackdropCanvas(
            accentColor = primary,
            secondaryColor = MaterialTheme.colorScheme.secondary,
            intensity = 1.0f,
        )

        ScreenScaffold(
            scrollState = listState,
            contentPadding = PaddingValues(
                top = 36.dp,
                start = 10.dp,
                end = 10.dp,
                bottom = 18.dp,
            ),
            edgeButton = {
                EdgeButton(
                    onClick = {
                        if (activeTab == 0) loadMyPlaylists(force = true) else loadDiscover(force = true)
                    },
                    buttonSize = EdgeButtonSize.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(
                        text = if (activeTab == 0) "刷新歌单" else "刷新发现",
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
                                text = "汽水音乐",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp,
                            )
                            val nick = account?.nickname?.takeIf { it.isNotBlank() }
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = nick?.let { "←右滑搜落雪 · $it" } ?: "← 右滑搜落雪音乐",
                                    fontSize = 10.sp,
                                    color = Color(0xFFB4C0D0),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (account?.isVip == true) {
                                    AccentBadge(label = "VIP")
                                }
                            }
                        }
                    }
                }

                // 封面背景虚化「正在播放」旗舰海报卡
                playbackState.currentTrack?.let { playingTrack ->
                    item {
                        NowPlayingMiniCard(
                            track = playingTrack,
                            isPlaying = playbackState.isPlaying,
                            isPreparing = playbackState.isPreparing,
                            isRoaming = playbackState.isRoaming,
                            onOpenPlayer = onOpenPlayer,
                            onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                        )
                    }
                }

                // 极光玻璃「私人漫游」大海报卡片
                item {
                    RoamingHeroCardStudio(
                        scene = selectedRoamingScene,
                        isRoamingActive = playbackState.isRoaming && playbackState.isPlaying,
                        isLoading = playbackState.roamingFetching && playbackState.currentTrack == null,
                        onPlayRoaming = { onStartRoaming(selectedRoamingScene) },
                        onPickScene = onOpenRoamingScenes,
                    )
                }

                // 三格高定液态玻璃快捷瓷砖：离线 / 音源 / 搜歌
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        QuickGlassTile(
                            label = if (dlState.activeTrackId != null) "下载中" else "离线 ${dlState.tracks.size}",
                            accent = primary,
                            highlighted = dlState.tracks.isNotEmpty(),
                            onClick = onOpenDownloads,
                            modifier = Modifier.weight(1f),
                        ) {
                            VectorDownloadIcon(color = primary, size = 15.dp)
                        }

                        QuickGlassTile(
                            label = if (enabledLxCount > 0) "音源 $enabledLxCount" else "导音源",
                            accent = if (enabledLxCount > 0) Color(0xFF47FFB8) else Color(0xFF9ED0FF),
                            highlighted = enabledLxCount > 0,
                            onClick = onOpenLxSources,
                            modifier = Modifier.weight(1f),
                        ) {
                            VectorPluginIcon(
                                color = if (enabledLxCount > 0) Color(0xFF47FFB8) else Color(0xFF9ED0FF),
                                size = 15.dp,
                            )
                        }

                        QuickGlassTile(
                            label = "搜歌",
                            accent = Color(0xFFE2ECF8),
                            highlighted = false,
                            onClick = onOpenSearch,
                            modifier = Modifier.weight(1f),
                        ) {
                            VectorSearchIcon(color = Color(0xFFE2ECF8), size = 15.dp)
                        }
                    }
                }

                // 高定双段式玻璃切换胶囊
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xCC131720))
                            .border(0.8.dp, Color(0x22FFFFFF), RoundedCornerShape(50))
                            .padding(3.dp),
                    ) {
                        SegmentTabButtonStudio(
                            label = "我的歌单",
                            selected = activeTab == 0,
                            onClick = { activeTab = 0 },
                            modifier = Modifier.weight(1f),
                        )
                        SegmentTabButtonStudio(
                            label = "发现电台",
                            selected = activeTab == 1,
                            onClick = { activeTab = 1 },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (activeTab == 0) {
                    if (loadingMy) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    QishuiLoadingRing(size = 24.dp)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "同步汽水歌单...",
                                        fontSize = 10.sp,
                                        color = Color(0xFF9AA4B2),
                                    )
                                }
                            }
                        }
                    } else if (errorMy.isNotBlank() && playlists.isEmpty()) {
                        item {
                            ObsidianGlassCard(
                                onClick = { loadMyPlaylists(true) },
                                highlighted = true,
                                accentGlow = MaterialTheme.colorScheme.error,
                            ) {
                                Text(
                                    text = "歌单加载失败（点此重试）",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = errorMy,
                                    color = Color(0xFFD6DEE9),
                                    fontSize = 10.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        item {
                            ObsidianGlassCard(onClick = onNeedRelogin) {
                                Text(
                                    text = "重新扫码登录汽水账号",
                                    color = primary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    } else if (playlists.isEmpty()) {
                        item {
                            ObsidianGlassCard(onClick = { loadMyPlaylists(true) }) {
                                Text(
                                    text = "暂未发现个人歌单",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "右滑搜落雪全网音乐，或点上方私人漫游。",
                                    color = Color(0xFF9AA4B2),
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    } else {
                        items(
                            items = playlists,
                            key = { "my_${it.id.ifBlank { it.name }}" },
                        ) { playlist ->
                            PlaylistGlassRow(
                                playlist = playlist,
                                fallback = "♪",
                                onClick = { onSelectPlaylist(playlist) },
                            )
                        }

                        if (hasMore) {
                            item {
                                ObsidianGlassCard(
                                    onClick = { if (!loadingMore) loadMoreMy() },
                                    cornerRadius = 18.dp,
                                ) {
                                    Text(
                                        text = if (loadingMore) "正在加载..." else "加载更多歌单",
                                        color = primary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (loadingDiscover) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    QishuiLoadingRing(size = 24.dp)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "获取精选电台与推荐...",
                                        fontSize = 10.sp,
                                        color = Color(0xFF9AA4B2),
                                    )
                                }
                            }
                        }
                    } else if (errorDiscover.isNotBlank() && discoverRadios.isEmpty() && recommendList.isEmpty()) {
                        item {
                            ObsidianGlassCard(
                                onClick = { loadDiscover(true) },
                                highlighted = true,
                                accentGlow = MaterialTheme.colorScheme.error,
                            ) {
                                Text(
                                    text = "发现页加载失败（点此重试）",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = errorDiscover,
                                    color = Color(0xFFD6DEE9),
                                    fontSize = 10.sp,
                                    maxLines = 2,
                                )
                            }
                        }
                    } else {
                        if (discoverRadios.isNotEmpty()) {
                            item {
                                SectionLabelRow(title = "精选电台", accentColor = MaterialTheme.colorScheme.secondary)
                            }
                            items(
                                items = discoverRadios,
                                key = { "radio_${it.id.ifBlank { it.name }}" },
                            ) { radio ->
                                PlaylistGlassRow(
                                    playlist = radio,
                                    fallback = "≈",
                                    onClick = { onSelectPlaylist(radio) },
                                )
                            }
                        }

                        if (recommendList.isNotEmpty()) {
                            item {
                                SectionLabelRow(title = "推荐歌单", accentColor = primary)
                            }
                            items(
                                items = recommendList,
                                key = { "rec_${it.id.ifBlank { it.name }}" },
                            ) { playlist ->
                                PlaylistGlassRow(
                                    playlist = playlist,
                                    fallback = "♪",
                                    onClick = { onSelectPlaylist(playlist) },
                                )
                            }
                        }
                    }
                }

                // 底部精致外观与设置双卡
                item {
                    SectionLabelRow(title = "个性与设置", accentColor = primary)
                }
                item {
                    ObsidianGlassCard(
                        onClick = onOpenThemePicker,
                        cornerRadius = 18.dp,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(primary.copy(alpha = 0.20f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                VectorPaletteIcon(color = primary, size = 15.dp)
                            }
                            Spacer(modifier = Modifier.width(9.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "主题与动态取色",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = currentPreset.title,
                                    color = Color(0xFF9AA4B2),
                                    fontSize = 10.sp,
                                )
                            }
                            VectorChevronRightIcon(color = Color(0xFF7D889A), size = 13.dp)
                        }
                    }
                }
                item {
                    ObsidianGlassCard(
                        onClick = onOpenSettings,
                        cornerRadius = 18.dp,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x26FFFFFF)),
                                contentAlignment = Alignment.Center,
                            ) {
                                VectorTuneIcon(color = Color(0xFFE0E8F4), size = 15.dp)
                            }
                            Spacer(modifier = Modifier.width(9.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "音质、音源与账号",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "EQ · 签名 · 缓存管理",
                                    color = Color(0xFF9AA4B2),
                                    fontSize = 10.sp,
                                )
                            }
                            VectorChevronRightIcon(color = Color(0xFF7D889A), size = 13.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistGlassRow(
    playlist: PlaylistItem,
    fallback: String,
    onClick: () -> Unit,
) {
    val coverBmp = rememberCoverBitmap(playlist.cover, maxSizePx = 88)
    val isLiked = playlist.name.contains("我喜欢") || playlist.name.contains("喜欢的音乐")
    ObsidianGlassCard(
        onClick = onClick,
        highlighted = isLiked,
        accentGlow = if (isLiked) Color(0xFFFF5E84) else MaterialTheme.colorScheme.primary,
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            CoverThumbnail(
                bitmap = coverBmp,
                fallbackText = fallback,
                size = 42.dp,
                cornerRadius = 12.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val sub = buildString {
                    if (playlist.trackCount > 0) append("${playlist.trackCount} 首")
                    if (playlist.creator.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(playlist.creator)
                    }
                }.ifBlank { "点击浏览歌单" }
                Text(
                    text = sub,
                    color = Color(0xFF9AA4B2),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            VectorChevronRightIcon(color = Color(0xFF727E91), size = 13.dp)
        }
    }
}

@Composable
private fun QuickGlassTile(
    label: String,
    accent: Color,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    TactileGlassButton(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        containerColor = if (highlighted) accent.copy(alpha = 0.14f) else Color(0xCC171B24),
        pressedColor = accent.copy(alpha = 0.25f),
        borderColor = if (highlighted) accent.copy(alpha = 0.48f) else Color(0x24FFFFFF),
        modifier = modifier.height(50.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            icon()
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RoamingHeroCardStudio(
    scene: FeedScene,
    isRoamingActive: Boolean,
    isLoading: Boolean,
    onPlayRoaming: () -> Unit,
    onPickScene: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.30f),
                        Color(0xD6171C29),
                        secondary.copy(alpha = 0.22f),
                    ),
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(primary.copy(alpha = 0.65f), Color(0x16FFFFFF)),
                ),
                shape = shape,
            )
            .clickable(onClick = onPlayRoaming)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(primary.copy(alpha = 0.22f))
                .border(0.8.dp, primary.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                QishuiLoadingRing(size = 16.dp, strokeWidth = 2.dp, color = primary)
            } else {
                MiniEqualizerBars(isPlaying = isRoamingActive, color = primary, width = 14.dp, height = 12.dp)
            }
        }
        Spacer(modifier = Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "私人漫游",
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = scene.text,
                color = Color(0xFFC5D0DE),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        TactileGlassButton(
            onClick = onPickScene,
            shape = CircleShape,
            containerColor = Color(0x660B0F17),
            pressedColor = Color(0x88242D3E),
            borderColor = Color(0x40FFFFFF),
            modifier = Modifier.size(36.dp),
        ) {
            VectorTuneIcon(color = Color.White, size = 16.dp)
        }
    }
}

@Composable
private fun SegmentTabButtonStudio(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else Color(0xFFB2BCCB),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}
