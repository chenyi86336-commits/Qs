package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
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
import com.qishui.watch.state.DownloadUiTracker
import com.qishui.watch.ui.components.VectorChecklistIcon
import com.qishui.watch.ui.components.VectorCloseIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearCompactBadge
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearInfoCard
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSegmentedTabRow
import com.qishui.watch.ui.components.WearSelectableTrackRow
import com.qishui.watch.ui.components.WearToastHost
import com.qishui.watch.ui.components.WearTrackRow
import com.qishui.watch.ui.components.rememberWearRotaryListModifier

@Composable
fun DownloadsScreen(
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val listState = rememberTransformingLazyColumnState()
    val rotaryMod = rememberWearRotaryListModifier(listState)
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val dlState by DownloadManager.state.collectAsState()
    val trackerState by DownloadUiTracker.state.collectAsState()
    val playback by PlaybackManager.state.collectAsState()

    var manageMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) {
        DownloadUiTracker.ensureObserving()
        DownloadManager.refresh()
    }
    LaunchedEffect(dlState.downloadedIds) { DownloadUiTracker.syncDownloaded(dlState.downloadedIds) }

    val trackItems = remember(dlState.tracks) { dlState.tracks.map { it.toTrackItem() } }
    LaunchedEffect(dlState.tracks.size) { if (dlState.tracks.isEmpty()) { manageMode = false; selectedIds = emptySet() } }

    val showDeleteEdge = manageMode && selectedIds.isNotEmpty()
    val activeId = dlState.activeTrackId
    val pendingQueue = trackerState.pendingQueue
    val legacyQueuedIds = remember(dlState.queuedIds, activeId, pendingQueue) {
        val pendingSet = pendingQueue.mapTo(HashSet()) { it.id }
        dlState.queuedIds.filter { it != activeId && it !in pendingSet }
    }
    val totalPendingCount = pendingQueue.size + legacyQueuedIds.size

    val listBody: @Composable (PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(
            state = listState, contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().then(rotaryMod),
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = when { manageMode && selectedIds.isNotEmpty() -> "已选 ${selectedIds.size} 首"; manageMode -> "管理离线音乐"; else -> "离线音乐" })
                        if (!manageMode) Text(text = "${dlState.tracks.size} 首 · ${dlState.formattedTotalSize()}", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                }
            }

            // 1. 正在下载中的 1 首（诚实标注暂不支持中断，纯展示卡零假按钮）
            if (activeId != null) {
                item(key = "dl_active_card") {
                    val activeMeta = trackerState.trackMetaById[activeId]
                    WearInfoCard(
                        title = activeMeta?.name ?: dlState.statusNote.ifBlank { "正在下载..." },
                        subtitle = if (totalPendingCount > 0) "下载中（暂不支持中断）· 排队 $totalPendingCount 首" else "下载中（暂不支持中断）",
                        highlighted = true,
                        leading = { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.2.dp) },
                    )
                }
            }

            // 2. 排队中（由 DownloadUiTracker FIFO 托管，支持单首点按真取消 & 一键清空排队！）
            if (pendingQueue.isNotEmpty()) {
                item { WearM3ListSubHeader("排队中 (${pendingQueue.size} · 点按取消)", transformation = SurfaceTransformation(spec)) }
                items(pendingQueue, key = { "dl_pending_${it.id}" }) { pTrack ->
                    WearM3ListButton(
                        label = pTrack.name,
                        secondaryLabel = "${pTrack.artist.ifBlank { "未知歌手" }} · 点按取消排队",
                        onClick = {
                            WearHaptics.click(view)
                            if (DownloadUiTracker.cancelQueued(pTrack.id)) {
                                WearToastHost.show("已取消《${pTrack.name}》排队")
                            }
                        },
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        trailingContent = { VectorCloseIcon(color = scheme.onSurfaceVariant, size = 16.dp) },
                    )
                }
                if (pendingQueue.size > 1) {
                    item {
                        WearM3ListButton(
                            label = "清空剩余排队 (${pendingQueue.size})",
                            destructive = true,
                            onClick = {
                                WearHaptics.confirm(view)
                                val cleared = DownloadUiTracker.clearPendingQueue()
                                WearToastHost.show("已取消 $cleared 首排队任务")
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTrashIcon(scheme.onErrorContainer, 17.dp) },
                        )
                    }
                }
            }

            if (legacyQueuedIds.isNotEmpty()) {
                items(legacyQueuedIds.take(4), key = { "dl_lq_$it" }) { qid ->
                    val meta = trackerState.trackMetaById[qid]
                    WearInfoCard(
                        title = meta?.name ?: "等待下载曲目",
                        subtitle = meta?.artist?.ifBlank { "底层队列等待中" } ?: "底层队列等待中",
                        trailing = { WearCompactBadge("排队中", scheme.surfaceContainerHigh, scheme.onSurfaceVariant) },
                    )
                }
            }

            // 3. 失败可重试区
            if (trackerState.failedEntries.isNotEmpty()) {
                item { WearM3ListSubHeader("下载失败（点按重试）", transformation = SurfaceTransformation(spec)) }
                items(trackerState.failedEntries, key = { "dl_fail_${it.track.id}" }) { entry ->
                    WearM3ListButton(
                        label = entry.track.name,
                        secondaryLabel = entry.reason,
                        destructive = true,
                        onClick = {
                            WearHaptics.click(view)
                            DownloadUiTracker.enqueue(entry.track)
                            WearToastHost.show("正在重试《${entry.track.name}》")
                        },
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorRefreshIcon(scheme.onErrorContainer, 18.dp) },
                    )
                }
            }

            // 4. 已下载曲目控制栏
            if (dlState.tracks.isNotEmpty()) {
                item {
                    if (manageMode) {
                        val allSelected = selectedIds.size >= dlState.tracks.size
                        WearSegmentedTabRow(
                            leftLabel = if (allSelected) "取消全选" else "全选",
                            rightLabel = "完成",
                            selectedIndex = if (allSelected) 0 else -1,
                            onSelect = { idx ->
                                if (idx == 0) selectedIds = if (allSelected) emptySet() else dlState.tracks.map { it.id }.toSet()
                                else { manageMode = false; selectedIds = emptySet() }
                            },
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    } else {
                        Row(modifier = Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            WearM3ListButton(
                                label = "播放全部", highlighted = true,
                                onClick = { WearHaptics.click(view); onPlayTrack(trackItems, 0) },
                                modifier = Modifier.weight(1f).height(44.dp),
                                leadingIcon = { VectorPlayIcon(color = scheme.primary, size = 18.dp) },
                            )
                            FilledTonalIconButton(
                                onClick = { WearHaptics.click(view); manageMode = true; selectedIds = emptySet() },
                                modifier = Modifier.size(44.dp),
                            ) { VectorChecklistIcon(color = scheme.onSurface, size = 19.dp) }
                        }
                    }
                }
            }

            if (dlState.tracks.isEmpty() && activeId == null && totalPendingCount == 0 && trackerState.failedEntries.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VectorDownloadIcon(color = scheme.onSurfaceVariant.copy(alpha = 0.6f), size = 24.dp)
                        Text(
                            text = "暂无离线歌曲\n去歌单或搜索页点多选即可批量下载，不带手机也能独立听",
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        )
                    }
                }
            } else if (dlState.tracks.isNotEmpty()) {
                itemsIndexed(dlState.tracks, key = { _, item -> "dl_${item.id}" }) { index, dlItem ->
                    val track = trackItems[index]
                    if (manageMode) {
                        val isSelected = dlItem.id in selectedIds
                        WearSelectableTrackRow(
                            track = track, selected = isSelected, subtitleOverride = "${dlItem.artist} · ${dlItem.formattedSize()}",
                            destructiveSelection = true,
                            onToggle = { selectedIds = if (isSelected) selectedIds - dlItem.id else selectedIds + dlItem.id },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    } else {
                        val isCurrent = playback.currentTrack?.id == dlItem.id
                        WearTrackRow(
                            track = track, onClick = { onPlayTrack(trackItems, index) },
                            isCurrent = isCurrent, isPlaying = isCurrent && playback.isPlaying, isOffline = true,
                            sourceBadge = dlItem.formattedSize(), transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                }
            }
        }
    }

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = { if (manageMode) { manageMode = false; selectedIds = emptySet() } else onBack() },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            if (showDeleteEdge) {
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = {
                                WearHaptics.confirm(view)
                                val count = selectedIds.size
                                for (id in selectedIds.toList()) DownloadManager.deleteTrack(id)
                                selectedIds = emptySet(); manageMode = false
                                WearToastHost.show("已删除 $count 首离线歌曲")
                            },
                            buttonSize = EdgeButtonSize.Small,
                            colors = ButtonDefaults.buttonColors(scheme.errorContainer, scheme.onErrorContainer),
                        ) { Text(text = "删除 (${selectedIds.size})") }
                    },
                ) { listBody(it) }
            } else {
                ScreenScaffold(scrollState = listState) { listBody(it) }
            }
        }
    }
}
