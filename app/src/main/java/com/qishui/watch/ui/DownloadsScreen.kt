package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.CoverThumbnail
import com.qishui.watch.ui.components.ObsidianGlassCard
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.util.rememberCoverBitmap

@Composable
fun DownloadsScreen(
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val dlState by DownloadManager.state.collectAsState()
    val playbackState by PlaybackManager.state.collectAsState()
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        DownloadManager.refresh()
    }

    val trackItems = remember(dlState.tracks) { dlState.tracks.map { it.toTrackItem() } }
    val primary = MaterialTheme.colorScheme.primary

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackdropCanvas(
                accentColor = primary,
                secondaryColor = MaterialTheme.colorScheme.secondary,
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
                        onClick = {
                            if (trackItems.isNotEmpty()) {
                                onPlayTrack(trackItems, 0)
                            } else {
                                onBack()
                            }
                        },
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = if (trackItems.isNotEmpty()) "播放全部" else "返回",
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
                                    text = "离线音乐库",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "${dlState.tracks.size} 首 · ${dlState.formattedTotalSize()} · 断网可用",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = primary,
                                )
                            }
                        }
                    }

                    if (dlState.activeTrackId != null || dlState.queuedIds.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color(0xD6171E2A))
                                    .border(0.8.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                    .padding(horizontal = 11.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                QishuiLoadingRing(size = 16.dp, strokeWidth = 2.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dlState.statusNote.ifBlank { "后台静默下载中..." },
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (dlState.queuedIds.isNotEmpty()) {
                                        Text(
                                            text = "队列剩余 ${dlState.queuedIds.size} 首",
                                            color = Color(0xFF9AA4B2),
                                            fontSize = 9.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (dlState.tracks.isEmpty()) {
                        item {
                            ObsidianGlassCard(onClick = onBack) {
                                Text(
                                    text = "暂无离线曲目",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "在播放页左滑至「歌曲信息」点下载，或在歌单底部批量离线保存（汽水与落雪曲目均支持）。",
                                    color = Color(0xFF9AA4B2),
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = dlState.tracks,
                            key = { _, item -> "dl_${item.id}" },
                        ) { index, dlItem ->
                            val isCurrent = playbackState.currentTrack?.id == dlItem.id
                            val coverBmp = rememberCoverBitmap(dlItem.effectiveCover(), maxSizePx = 72)
                            val confirming = pendingDeleteId == dlItem.id

                            ObsidianGlassCard(
                                onClick = {
                                    pendingDeleteId = null
                                    onPlayTrack(trackItems, index)
                                },
                                highlighted = isCurrent,
                                accentGlow = primary,
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    CoverThumbnail(
                                        bitmap = coverBmp,
                                        fallbackText = "♪",
                                        size = 36.dp,
                                        cornerRadius = 10.dp,
                                        isPlayingOverlay = isCurrent && playbackState.isPlaying,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dlItem.name,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(modifier = Modifier.height(1.dp))
                                        Text(
                                            text = "${dlItem.artist} · ${dlItem.formattedSize()}",
                                            fontSize = 10.sp,
                                            color = Color(0xFF9AA4B2),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    TactileGlassButton(
                                        onClick = {
                                            if (confirming) {
                                                pendingDeleteId = null
                                                DownloadManager.deleteTrack(dlItem.id)
                                            } else {
                                                pendingDeleteId = dlItem.id
                                            }
                                        },
                                        shape = CircleShape,
                                        containerColor = if (confirming) MaterialTheme.colorScheme.errorContainer else Color(0x28FFFFFF),
                                        borderColor = if (confirming) MaterialTheme.colorScheme.error else Color(0x22FFFFFF),
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        if (confirming) {
                                            Text(
                                                text = "删",
                                                color = MaterialTheme.colorScheme.error,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        } else {
                                            VectorTrashIcon(color = Color(0xFFAAB4C2), size = 13.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
