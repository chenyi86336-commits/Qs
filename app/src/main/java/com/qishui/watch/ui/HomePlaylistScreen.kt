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
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.FeedScene
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.CoverThumbnail
import com.qishui.watch.ui.components.MiniEqualizerBars
import com.qishui.watch.ui.components.NowPlayingMiniCard
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.VectorPlayIcon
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
    onOpenPlayer: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onNeedRelogin: () -> Unit,
    onCoverColorExtracted: (Color) -> Unit,
    onAccountUpdated: (AccountInfo) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState(
        initialAnchorItemIndex = LibraryStateStore.homeScrollIndex,
        initialAnchorItemScrollOffset = LibraryStateStore.homeScrollOffset,
    )
    val transformationSpec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val playbackState by PlaybackManager.state.collectAsState()

    // 0 = 我的, 1 = 发现（精选电台 + 推荐歌单）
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
            val seed = withContext(Dispatchers.Default) {
                DynamicColorExtractor.extractSeedFromBitmap(firstCoverBitmap)
            }
            onCoverColorExtracted(seed)
        }
    }

    ScreenScaffold(
        scrollState = listState,
        contentPadding = PaddingValues(
            top = 40.dp,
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
                    containerColor = MaterialTheme.colorScheme.primary,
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
                            text = "汽水音乐",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        val nick = account?.nickname?.takeIf { it.isNotBlank() }
                        if (nick != null) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = nick,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (account.isVip) {
                                    AccentBadge(label = "VIP")
                                }
                            }
                        }
                    }
                }
            }

            // 顶部三胶囊：我的 | 发现 | 搜歌
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                ) {
                    HomeTabPill(
                        label = "我的",
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                    )
                    HomeTabPill(
                        label = "发现",
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                    )
                    HomeTabPill(
                        label = "搜歌",
                        selected = false,
                        onClick = onOpenSearch,
                    )
                }
            }

            // 正在播放迷你控制卡片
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

            // 首屏流光「私人漫游」Hero 卡片（我的 & 发现均置顶随时一键开听）
            item {
                RoamingHeroCard(
                    scene = selectedRoamingScene,
                    isRoamingActive = playbackState.isRoaming && playbackState.isPlaying,
                    isLoading = playbackState.roamingFetching && playbackState.currentTrack == null,
                    onPlayRoaming = { onStartRoaming(selectedRoamingScene) },
                    onPickScene = onOpenRoamingScenes,
                )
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
                                    text = "正在同步汽水歌单...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else if (errorMy.isNotBlank() && playlists.isEmpty()) {
                    item {
                        Card(
                            onClick = { loadMyPlaylists(true) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Text(
                                text = "加载失败（点此重试）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = errorMy,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    item {
                        Button(
                            onClick = onNeedRelogin,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text("重新扫码登录")
                        }
                    }
                } else if (playlists.isEmpty()) {
                    item {
                        Card(
                            onClick = { loadMyPlaylists(true) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ) {
                            Text(
                                text = "暂未发现个人歌单",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "点上方私人漫游或下方刷新重试。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(
                        items = playlists,
                        key = { "my_${it.id.ifBlank { it.name }}" },
                    ) { playlist ->
                        val coverBmp = rememberCoverBitmap(playlist.cover)
                        Card(
                            onClick = { onSelectPlaylist(playlist) },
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
                                    fallbackText = "♪",
                                    size = 38.dp,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val sub = buildString {
                                        if (playlist.trackCount > 0) {
                                            append("${playlist.trackCount} 首")
                                        }
                                        if (playlist.creator.isNotBlank()) {
                                            if (isNotEmpty()) append(" · ")
                                            append(playlist.creator)
                                        }
                                    }.ifBlank { "点击查看曲目" }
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

                    if (hasMore) {
                        item {
                            Button(
                                onClick = { loadMoreMy() },
                                enabled = !loadingMore,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = ButtonDefaults.filledTonalButtonColors(),
                            ) {
                                Text(if (loadingMore) "正在加载..." else "加载更多歌单")
                            }
                        }
                    }
                }
            } else {
                // 发现 Tab：精选电台 + 推荐歌单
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
                                    text = "正在获取电台与推荐...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else if (errorDiscover.isNotBlank() && discoverRadios.isEmpty() && recommendList.isEmpty()) {
                    item {
                        Card(
                            onClick = { loadDiscover(true) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Text(
                                text = "发现页加载失败（点此重试）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = errorDiscover,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    if (discoverRadios.isNotEmpty()) {
                        item {
                            Text(
                                text = "精选电台",
                                color = MaterialTheme.colorScheme.secondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 2.dp, start = 6.dp),
                            )
                        }
                        items(
                            items = discoverRadios,
                            key = { "radio_${it.id.ifBlank { it.name }}" },
                        ) { radio ->
                            val coverBmp = rememberCoverBitmap(radio.cover)
                            Card(
                                onClick = { onSelectPlaylist(radio) },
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
                                        fallbackText = "≈",
                                        size = 36.dp,
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = radio.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (radio.trackCount > 0) "电台 · ${radio.trackCount} 首" else "精选电台",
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

                    if (recommendList.isNotEmpty()) {
                        item {
                            Text(
                                text = "推荐歌单",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp, start = 6.dp),
                            )
                        }
                        items(
                            items = recommendList,
                            key = { "rec_${it.id.ifBlank { it.name }}" },
                        ) { playlist ->
                            val coverBmp = rememberCoverBitmap(playlist.cover)
                            Card(
                                onClick = { onSelectPlaylist(playlist) },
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
                                        fallbackText = "♪",
                                        size = 36.dp,
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val sub = if (playlist.trackCount > 0) "${playlist.trackCount} 首" else "推荐歌单"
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

            item {
                Card(
                    onClick = onOpenThemePicker,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "主题与动态取色",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = currentPreset.title,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                ) {
                    Text("音质、音效与账号设置")
                }
            }
        }
    }
}

@Composable
private fun RoamingHeroCard(
    scene: FeedScene,
    isRoamingActive: Boolean,
    isLoading: Boolean,
    onPlayRoaming: () -> Unit,
    onPickScene: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val pContainer = MaterialTheme.colorScheme.primaryContainer
    val sContainer = MaterialTheme.colorScheme.secondaryContainer

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(pContainer, sContainer),
                )
            )
            .border(0.9.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .clickable(onClick = onPlayRoaming)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0x33000000)),
            contentAlignment = Alignment.Center,
        ) {
            MiniEqualizerBars(
                isPlaying = isRoamingActive,
                color = primary,
                width = 14.dp,
                height = 12.dp,
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "私人漫游",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = scene.text,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x55000000))
                        .clickable(onClick = onPickScene)
                        .padding(horizontal = 6.dp, vertical = 1.5.dp),
                ) {
                    Text(
                        text = "换场景",
                        color = primary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(primary)
                .clickable(onClick = onPlayRoaming),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                QishuiLoadingRing(
                    size = 14.dp,
                    strokeWidth = 2.dp,
                    color = onPrimary,
                    trackColor = onPrimary.copy(alpha = 0.25f),
                )
            } else {
                VectorPlayIcon(color = onPrimary, size = 14.dp)
            }
        }
    }
}

@Composable
private fun HomeTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
