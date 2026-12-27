package com.qishui.watch.ui

import androidx.compose.foundation.background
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
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.CoverThumbnail
import com.qishui.watch.ui.components.NowPlayingMiniCard
import com.qishui.watch.ui.components.QishuiLoadingRing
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
    onSelectPlaylist: (PlaylistItem) -> Unit,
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

    var activeTab by remember { mutableIntStateOf(0) }

    var playlists by remember { mutableStateOf(LibraryStateStore.myPlaylists) }
    var loadingMy by remember { mutableStateOf(!LibraryStateStore.myPlaylistsLoaded) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(LibraryStateStore.myPlaylistsHasMore) }
    var nextCursor by remember { mutableStateOf(LibraryStateStore.myPlaylistsNextCursor) }
    var errorMy by remember { mutableStateOf("") }

    var recommendList by remember { mutableStateOf(LibraryStateStore.recommendPlaylists) }
    var loadingRec by remember { mutableStateOf(false) }
    var errorRec by remember { mutableStateOf("") }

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
            } else {
                errorMy = page.error.ifBlank { "拉取歌单失败" }
            }
        }
    }

    fun loadRecommendPlaylists(force: Boolean) {
        if (!force && LibraryStateStore.recommendLoaded && LibraryStateStore.recommendPlaylists.isNotEmpty()) {
            recommendList = LibraryStateStore.recommendPlaylists
            return
        }
        scope.launch {
            loadingRec = true
            errorRec = ""
            val page = withContext(Dispatchers.IO) { NativeBridge.getRecommendPlaylists() }
            loadingRec = false
            if (page.ok) {
                recommendList = page.playlists
                LibraryStateStore.recommendPlaylists = page.playlists
                LibraryStateStore.recommendLoaded = true
            } else {
                errorRec = page.error.ifBlank { "拉取推荐歌单失败" }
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
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 1 && !LibraryStateStore.recommendLoaded) {
            loadRecommendPlaylists(force = false)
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

    val shownPlaylists = if (activeTab == 0) playlists else recommendList
    val isLoading = if (activeTab == 0) loadingMy else loadingRec
    val activeError = if (activeTab == 0) errorMy else errorRec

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
                    if (activeTab == 0) loadMyPlaylists(force = true) else loadRecommendPlaylists(force = true)
                },
                buttonSize = EdgeButtonSize.Small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = if (activeTab == 0) "刷新歌单" else "刷新推荐",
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
                        label = "推荐",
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

            // 旗舰迷你播放卡片：带封面 + 跳动音柱 + 独立播停按钮
            playbackState.currentTrack?.let { playingTrack ->
                item {
                    NowPlayingMiniCard(
                        track = playingTrack,
                        isPlaying = playbackState.isPlaying,
                        isPreparing = playbackState.isPreparing,
                        onOpenPlayer = onOpenPlayer,
                        onTogglePlayPause = { PlaybackManager.togglePlayPause() },
                    )
                }
            }

            if (isLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(74.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            QishuiLoadingRing(size = 26.dp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (activeTab == 0) "正在同步汽水歌单..." else "正在获取推荐歌单...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (activeError.isNotBlank() && shownPlaylists.isEmpty()) {
                item {
                    Card(
                        onClick = {
                            if (activeTab == 0) loadMyPlaylists(true) else loadRecommendPlaylists(true)
                        },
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
                            text = activeError,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (activeTab == 0) {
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
                }
            } else if (shownPlaylists.isEmpty()) {
                item {
                    Card(
                        onClick = {
                            if (activeTab == 0) loadMyPlaylists(true) else loadRecommendPlaylists(true)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ) {
                        Text(
                            text = if (activeTab == 0) "暂未发现个人歌单" else "暂无推荐歌单",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "点下方刷新按钮重试。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(
                    items = shownPlaylists,
                    key = { "${activeTab}_${it.id.ifBlank { it.name }}" },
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

                if (activeTab == 0 && hasMore) {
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
