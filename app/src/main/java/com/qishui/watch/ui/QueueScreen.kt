package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.player.PlayMode
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.ui.components.VectorLoopIcon
import com.qishui.watch.ui.components.VectorQueueIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSwipeActionRow
import com.qishui.watch.ui.components.WearToastHost
import com.qishui.watch.ui.components.WearTrackRow

@Composable
fun QueueScreen(
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val state by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val listState = rememberTransformingLazyColumnState(
        initialAnchorItemIndex = (state.currentIndex + 1).coerceAtLeast(0),
    )
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    var confirmClear by remember { mutableStateOf(false) }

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

                    if (state.queue.isNotEmpty()) {
                        // 顶部控制行：当前播放模式一眼可见并可一键切换（补齐 2A 底栏调整）+ 清空队列二次确认
                        item {
                            if (confirmClear) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    WearM3ListButton(
                                        label = "确认清空",
                                        destructive = true,
                                        onClick = {
                                            WearHaptics.confirm(view)
                                            confirmClear = false
                                            PlaybackManager.stopAndReset()
                                            WearToastHost.show("已清空队列")
                                        },
                                        modifier = Modifier.weight(1f).height(44.dp),
                                    )
                                    WearM3ListButton(
                                        label = "取消",
                                        onClick = { confirmClear = false },
                                        modifier = Modifier.weight(0.75f).height(44.dp),
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    WearM3ListButton(
                                        label = state.playMode.label,
                                        highlighted = state.playMode != PlayMode.LIST_LOOP,
                                        onClick = {
                                            WearHaptics.tick(view)
                                            PlaybackManager.cyclePlayMode()
                                            WearToastHost.show(PlaybackManager.state.value.playMode.label)
                                        },
                                        modifier = Modifier.weight(1f).height(44.dp),
                                        leadingIcon = {
                                            VectorLoopIcon(
                                                color = scheme.primary,
                                                isSingle = state.playMode == PlayMode.SINGLE_LOOP,
                                                isShuffle = state.playMode == PlayMode.SHUFFLE,
                                                size = 18.dp,
                                            )
                                        },
                                    )
                                    FilledTonalIconButton(
                                        onClick = { WearHaptics.click(view); confirmClear = true },
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = scheme.surfaceContainer,
                                            contentColor = scheme.onSurfaceVariant,
                                        ),
                                        modifier = Modifier.size(44.dp),
                                    ) {
                                        VectorTrashIcon(color = scheme.onSurfaceVariant, size = 18.dp)
                                    }
                                }
                            }
                        }
                    }

                    if (state.queue.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                VectorQueueIcon(color = scheme.onSurfaceVariant.copy(alpha = 0.6f), size = 24.dp)
                                Text(
                                    text = "播放队列为空\n去歌单或搜索点一首歌开始听",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(state.queue, key = { idx, t -> "q_${t.id}_$idx" }) { index, track ->
                            val isCurrent = index == state.currentIndex
                            WearSwipeActionRow(
                                actionLabel = "移除",
                                actionContainerColor = scheme.errorContainer,
                                actionContentColor = scheme.onErrorContainer,
                                onAction = {
                                    val removedIdx = index
                                    val removedTrack = track
                                    val wasCurrent = isCurrent
                                    PlaybackManager.removeQueueItem(removedIdx)
                                    WearToastHost.showWithUndo("已移除《${removedTrack.name}》", "撤销") {
                                        PlaybackManager.restoreQueueItem(removedIdx, removedTrack, wasCurrent)
                                    }
                                },
                                modifier = Modifier.transformedHeight(this, spec),
                            ) {
                                WearTrackRow(
                                    track = track,
                                    onClick = {
                                        WearHaptics.click(view)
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
