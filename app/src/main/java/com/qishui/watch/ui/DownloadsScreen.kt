package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.wear.compose.material3.FilledTonalIconButton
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
import com.qishui.watch.ui.components.VectorChecklistIcon
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSelectableTrackRow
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

    var manageMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) { DownloadManager.refresh() }
    val trackItems = remember(dlState.tracks) { dlState.tracks.map { it.toTrackItem() } }

    LaunchedEffect(dlState.tracks.size) {
        if (dlState.tracks.isEmpty()) {
            manageMode = false
            selectedIds = emptySet()
        }
    }

    val showDeleteEdge = manageMode && selectedIds.isNotEmpty()

    val listBody: @Composable (PaddingValues) -> Unit = { contentPadding ->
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
                        Text(
                            text = when {
                                manageMode && selectedIds.isNotEmpty() -> "已选 ${selectedIds.size} 首"
                                manageMode -> "管理离线音乐"
                                else -> "离线音乐"
                            },
                        )
                        if (!manageMode) {
                            Text(
                                text = "${dlState.tracks.size} 首 · ${dlState.formattedTotalSize()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (dlState.activeTrackId != null || dlState.queuedIds.isNotEmpty()) {
                item {
                    WearM3ListButton(
                        label = dlState.statusNote.ifBlank { "下载中..." },
                        secondaryLabel = dlState.queuedIds.size.takeIf { it > 0 }?.let { "剩余 $it 首" },
                        highlighted = true,
                        onClick = {},
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) },
                    )
                }
            }

            if (dlState.tracks.isNotEmpty()) {
                if (manageMode) {
                    item {
                        val allSelected = selectedIds.size >= dlState.tracks.size
                        Row(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WearM3ListButton(
                                label = if (allSelected) "取消全选" else "全选",
                                highlighted = allSelected,
                                onClick = {
                                    selectedIds = if (allSelected) emptySet() else dlState.tracks.map { it.id }.toSet()
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                            )
                            WearM3ListButton(
                                label = "完成",
                                onClick = {
                                    manageMode = false
                                    selectedIds = emptySet()
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(0.8f),
                            )
                        }
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WearM3ListButton(
                                label = "播放全部",
                                highlighted = true,
                                onClick = { onPlayTrack(trackItems, 0) },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                                leadingIcon = { VectorPlayIcon(color = scheme.primary, size = 18.dp) },
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    manageMode = true
                                    selectedIds = emptySet()
                                },
                                modifier = Modifier.size(46.dp),
                            ) {
                                VectorChecklistIcon(color = scheme.onSurface, size = 19.dp)
                            }
                        }
                    }
                }
            }

            if (dlState.tracks.isEmpty()) {
                item {
                    Text(
                        text = "暂无离线歌曲\n在歌单或搜索页点多选图标即可批量下载",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                    )
                }
            } else {
                itemsIndexed(dlState.tracks, key = { _, item -> "dl_${item.id}" }) { index, dlItem ->
                    val track = trackItems[index]
                    if (manageMode) {
                        val isSelected = dlItem.id in selectedIds
                        WearSelectableTrackRow(
                            track = track,
                            selected = isSelected,
                            subtitleOverride = "${dlItem.artist} · ${dlItem.formattedSize()}",
                            destructiveSelection = true,
                            onToggle = {
                                selectedIds = if (isSelected) selectedIds - dlItem.id else selectedIds + dlItem.id
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    } else {
                        val isCurrent = playback.currentTrack?.id == dlItem.id
                        WearTrackRow(
                            track = track,
                            onClick = { onPlayTrack(trackItems, index) },
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && playback.isPlaying,
                            isOffline = true,
                            sourceBadge = dlItem.formattedSize(),
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                }
            }
        }
    }

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = {
            if (manageMode) {
                manageMode = false
                selectedIds = emptySet()
            } else {
                onBack()
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()

            if (showDeleteEdge) {
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = {
                                val toDelete = selectedIds.toList()
                                for (id in toDelete) {
                                    DownloadManager.deleteTrack(id)
                                }
                                selectedIds = emptySet()
                                manageMode = false
                            },
                            buttonSize = EdgeButtonSize.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.errorContainer,
                                contentColor = scheme.onErrorContainer,
                            ),
                        ) {
                            Text(text = "删除 (${selectedIds.size})")
                        }
                    },
                ) { contentPadding ->
                    listBody(contentPadding)
                }
            } else {
                ScreenScaffold(scrollState = listState) { contentPadding ->
                    listBody(contentPadding)
                }
            }
        }
    }
}
