package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
import com.qishui.watch.bridge.PlaylistItem
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.formatDuration
import com.qishui.watch.ui.theme.DynamicColorExtractor
import com.qishui.watch.ui.theme.ThemePreset
import com.qishui.watch.ui.util.CoverImageCache
import com.qishui.watch.ui.util.rememberCoverBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TrackListScreen(
    playlist: PlaylistItem,
    currentPreset: ThemePreset,
    onCoverColorExtracted: (Color) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()

    var tracks by remember(playlist.id) { mutableStateOf<List<TrackItem>>(emptyList()) }
    var totalCount by remember(playlist.id) { mutableIntStateOf(playlist.trackCount.toInt()) }
    var hasMore by remember(playlist.id) { mutableStateOf(false) }
    var loading by remember(playlist.id) { mutableStateOf(true) }
    var loadingMore by remember(playlist.id) { mutableStateOf(false) }
    var errorMsg by remember(playlist.id) { mutableStateOf("") }
    var selectedTrackHint by remember(playlist.id) { mutableStateOf("") }

    // 进入歌单时若开启封面动态取色，立刻提取本歌单封面主色驱动全屏变色
    val playlistCoverBmp = rememberCoverBitmap(playlist.cover)
    LaunchedEffect(playlistCoverBmp, currentPreset) {
        if (currentPreset == ThemePreset.DYNAMIC_COVER && playlistCoverBmp != null) {
            val seed = withContext(Dispatchers.Default) {
                DynamicColorExtractor.extractSeedFromBitmap(playlistCoverBmp)
            }
            onCoverColorExtracted(seed)
        }
    }

    fun loadPage(offset: Int, forceRefresh: Boolean) {
        scope.launch {
            if (offset == 0) {
                loading = true
                errorMsg = ""
            } else {
                loadingMore = true
            }
            val page = withContext(Dispatchers.IO) {
                NativeBridge.getPlaylistTracks(
                    playlistId = playlist.id,
                    offset = offset,
                    limit = 30,
                    forceRefresh = forceRefresh,
                )
            }
            loading = false
            loadingMore = false
            if (page.ok) {
                totalCount = page.total
                hasMore = page.hasMore
                tracks = if (offset == 0) page.tracks else tracks + page.tracks
            } else {
                errorMsg = page.error.ifBlank { "拉取歌曲列表失败" }
            }
        }
    }

    LaunchedEffect(playlist.id) {
        loadPage(offset = 0, forceRefresh = false)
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
                onClick = onBack,
                buttonSize = EdgeButtonSize.Small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = "返回歌单",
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
                            text = playlist.name,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "共 $totalCount 首曲目",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (selectedTrackHint.isNotBlank()) {
                item {
                    Card(
                        onClick = { selectedTrackHint = "" },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec),
                        transformation = SurfaceTransformation(transformationSpec),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(
                            text = selectedTrackHint,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                                text = "正在加载歌曲...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (errorMsg.isNotBlank() && tracks.isEmpty()) {
                item {
                    Card(
                        onClick = { loadPage(0, true) },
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
                            text = "曲目加载失败（点此重试）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = tracks,
                    key = { index, t -> "${t.id}_$index" },
                ) { index, track ->
                    Card(
                        onClick = {
                            selectedTrackHint = "已选中「${track.name}」（阶段 3 接入本地解密播歌）"
                            if (currentPreset == ThemePreset.DYNAMIC_COVER && track.cover.isNotBlank()) {
                                scope.launch {
                                    val bmp = CoverImageCache.loadBitmap(track.cover, 72)
                                    if (bmp != null) {
                                        val seed = withContext(Dispatchers.Default) {
                                            DynamicColorExtractor.extractSeedFromBitmap(bmp)
                                        }
                                        onCoverColorExtracted(seed)
                                    }
                                }
                            }
                        },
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
                            Text(
                                text = "${index + 1}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = track.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (track.isInvalid) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (track.isVip) {
                                        AccentBadge(label = "VIP")
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                val dur = formatDuration(track.durationMs)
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

                if (hasMore) {
                    item {
                        Button(
                            onClick = { loadPage(tracks.size, false) },
                            enabled = !loadingMore,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text(if (loadingMore) "正在加载..." else "加载更多 (${tracks.size}/$totalCount)")
                        }
                    }
                }
            }
        }
    }
}
