package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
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
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSwipeActionRow
import com.qishui.watch.ui.components.WearTrackRow

@Composable
fun DownloadsScreen(
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val dlState by DownloadManager.state.collectAsState()
    val playback by PlaybackManager.state.collectAsState()

    LaunchedEffect(Unit) { DownloadManager.refresh() }
    val trackItems = remember(dlState.tracks) { dlState.tracks.map { it.toTrackItem() } }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(
                scrollState = listState,
                edgeButton = if (trackItems.isNotEmpty()) {
                    {
                        EdgeButton(
                            onClick = { onPlayTrack(trackItems, 0) },
                            buttonSize = EdgeButtonSize.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary,
                            ),
                        ) {
                            Text(text = "播放全部")
                        }
                    }
                } else null,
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
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(text = "离线下载")
                                Text(
                                    text = "${dlState.tracks.size} 首 · ${dlState.formattedTotalSize()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    if (dlState.activeTrackId != null || dlState.queuedIds.isNotEmpty()) {
                        item {
                            WearM3ListButton(
                                label = dlState.statusNote.ifBlank { "正在下载..." },
                                secondaryLabel = if (dlState.queuedIds.isNotEmpty()) "队列剩余 ${dlState.queuedIds.size} 首" else null,
                                highlighted = true,
                                onClick = {},
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) },
                            )
                        }
                    }

                    if (dlState.tracks.isEmpty()) {
                        item {
                            Text(
                                text = "暂无离线曲目\n播控页上滑或点「···」即可离线保存",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                            )
                        }
                    } else {
                        itemsIndexed(dlState.tracks, key = { _, item -> "dl_${item.id}" }) { index, dlItem ->
                            val track = trackItems[index]
                            val isCurrent = playback.currentTrack?.id == dlItem.id
                            WearSwipeActionRow(
                                actionLabel = "删除",
                                actionContainerColor = scheme.errorContainer,
                                actionContentColor = scheme.onErrorContainer,
                                onAction = { DownloadManager.deleteTrack(dlItem.id) },
                                modifier = Modifier.transformedHeight(this, spec),
                            ) {
                                WearTrackRow(
                                    track = track,
                                    onClick = { onPlayTrack(trackItems, index) },
                                    isCurrent = isCurrent,
                                    isPlaying = isCurrent && playback.isPlaying,
                                    isOffline = true,
                                    sourceBadge = dlItem.formattedSize(),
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
