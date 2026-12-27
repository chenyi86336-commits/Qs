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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.CoverThumbnail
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
    onOpenThemePicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onNeedRelogin: () -> Unit,
    onCoverColorExtracted: (Color) -> Unit,
    onAccountUpdated: (AccountInfo) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val playbackState by PlaybackManager.state.collectAsState()

    var playlists by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var nextCursor by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    fun loadInitial() {
        scope.launch {
            loading = true
            errorMsg = ""
            val acct = withContext(Dispatchers.IO) { NativeBridge.getAccountInfo() }
            if (acct.ok && acct.loggedIn) {
                onAccountUpdated(acct)
            }
            val page = withContext(Dispatchers.IO) { NativeBridge.getMyPlaylists("", 30) }
            loading = false
            if (page.ok) {
                playlists = page.playlists
                hasMore = page.hasMore
                nextCursor = page.nextCursor
            } else {
                errorMsg = page.error.ifBlank { "拉取歌单失败" }
            }
        }
    }

    fun loadMore() {
        if (loadingMore || !hasMore || nextCursor.isBlank()) return
        scope.launch {
            loadingMore = true
            val page = withContext(Dispatchers.IO) { NativeBridge.getMyPlaylists(nextCursor, 30) }
            loadingMore = false
            if (page.ok) {
                val existingIds = playlists.map { it.id }.toHashSet()
                val appended = page.playlists.filter { it.id.isNotBlank() && it.id !in existingIds }
                playlists = playlists + appended
                hasMore = page.hasMore
                nextCursor = page.nextCursor
            } else {
                errorMsg = page.error.ifBlank { "加载更多失败" }
            }
        }
    }

    LaunchedEffect(Unit) {
        loadInitial()
    }

    // 未在播歌时，用首个带封面的歌单色驱动动态主题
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
                onClick = { loadInitial() },
                buttonSize = EdgeButtonSize.Small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = "刷新歌单",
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
                            text = "我的歌单",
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

            // 正在播放快捷入口卡片
            playbackState.currentTrack?.let { playingTrack ->
                item {
                    Card(
                        onClick = onOpenPlayer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            AccentBadge(
                                label = if (playbackState.isPlaying) "播放中" else "已暂停",
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playingTrack.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = playingTrack.artist,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (loading) {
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
                                text = "正在同步汽水歌单...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (errorMsg.isNotBlank() && playlists.isEmpty()) {
                item {
                    Card(
                        onClick = { loadInitial() },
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
                            text = "歌单加载失败",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = errorMsg,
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
                        onClick = { loadInitial() },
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
                            text = "点下方「刷新歌单」重试，或在手机端汽水收藏歌单。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(
                    items = playlists,
                    key = { it.id.ifBlank { it.name } },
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
                            onClick = { loadMore() },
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
                    Text("播放、音质与账号设置")
                }
            }
        }
    }
}
