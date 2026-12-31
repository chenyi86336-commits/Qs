package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSwipeActionRow
import com.qishui.watch.ui.components.WearTrackRow

@Composable
fun QueueScreen(
    onBack: () -> Unit,
) {
    val state by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState(
        initialAnchorItemIndex = (state.currentIndex + 1).coerceAtLeast(0),
    )
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            ScreenScaffold(scrollState = listState) { contentPadding ->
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
                            Text(text = "播放队列 (${state.queue.size})")
                        }
                    }

                    if (state.queue.isEmpty()) {
                        item {
                            Text(
                                text = "当前播放队列为空",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                            )
                        }
                    } else {
                        itemsIndexed(state.queue, key = { idx, t -> "q_${t.id}_$idx" }) { index, track ->
                            val isCurrent = index == state.currentIndex
                            WearSwipeActionRow(
                                actionLabel = "移除",
                                actionContainerColor = scheme.errorContainer,
                                actionContentColor = scheme.onErrorContainer,
                                onAction = { PlaybackManager.removeQueueItem(index) },
                                modifier = Modifier.transformedHeight(this, spec),
                            ) {
                                WearTrackRow(
                                    track = track,
                                    onClick = {
                                        PlaybackManager.playIndexInQueue(index)
                                        onBack()
                                    },
                                    isCurrent = isCurrent,
                                    isPlaying = isCurrent && state.isPlaying,
                                    isOffline = track.id in dlState.downloadedIds,
                                    sourceBadge = if (track.isLxTrack()) LxPlatform.labelOf(track.sourcePlatform) else null,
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
