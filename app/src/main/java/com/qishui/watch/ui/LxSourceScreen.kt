package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.ui.components.VectorFolderIcon
import com.qishui.watch.ui.components.VectorLinkIcon
import com.qishui.watch.ui.components.VectorMemoryIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorQrIcon
import com.qishui.watch.ui.components.VectorSwapIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSwipeActionRow
import com.qishui.watch.ui.components.WearTextInputOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LxSourceScreen(
    onOpenLocalFileBrowser: () -> Unit,
    onOpenQrImport: () -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val lxState by LxSourceManager.state.collectAsState()

    var showUrlDialog by remember { mutableStateOf(false) }
    var importingUrl by remember { mutableStateOf(false) }
    var urlResultMsg by remember { mutableStateOf("") }
    var showLogs by remember { mutableStateOf(false) }

    val enabledSources = lxState.enabledSources()

    fun submitUrlImport(url: String) {
        val raw = url.trim()
        if (raw.isEmpty() || importingUrl) return
        scope.launch {
            importingUrl = true
            urlResultMsg = "拉取校验中..."
            val res = withContext(Dispatchers.IO) { LxSourceManager.importFromUrl(raw) }
            importingUrl = false
            urlResultMsg = res.message
        }
    }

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
                            Text(text = "音源管理")
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WearM3ListButton(
                                label = "本地导入",
                                onClick = onOpenLocalFileBrowser,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                                leadingIcon = { VectorFolderIcon(color = scheme.onSurface, size = 18.dp) },
                            )
                            FilledTonalIconButton(
                                onClick = { showUrlDialog = true },
                                modifier = Modifier.size(46.dp),
                            ) {
                                VectorLinkIcon(color = scheme.primary, size = 18.dp)
                            }
                            FilledTonalIconButton(
                                onClick = onOpenQrImport,
                                modifier = Modifier.size(46.dp),
                            ) {
                                VectorQrIcon(color = scheme.onSurface, size = 18.dp)
                            }
                        }
                    }

                    if (importingUrl) {
                        item {
                            Box(modifier = Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    }

                    if (urlResultMsg.isNotBlank()) {
                        item {
                            Text(
                                text = urlResultMsg,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                            )
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "换源策略",
                            secondaryLabel = lxState.routePolicy.shortLabel,
                            onClick = { LxSourceManager.cycleRoutePolicy() },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorSwapIcon(color = scheme.onSurfaceVariant, size = 18.dp) },
                        )
                    }

                    if (lxState.sources.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                VectorPluginIcon(color = scheme.primaryDim, size = 26.dp)
                                Text(
                                    text = "未导入音源",
                                    style = MaterialTheme.typography.titleSmall,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(lxState.sources, key = { _, src -> "src_${src.id}" }) { index, src ->
                            val metaSub = buildList {
                                if (src.version.isNotBlank()) add("v${src.version.removePrefix("v")}")
                                val count = src.supportedPlatformCodes().size
                                if (count > 0) add("$count 平台")
                                if (index == 0 && src.enabled) add("首选")
                            }.joinToString(" · ")

                            WearSwipeActionRow(
                                actionLabel = "删除",
                                actionContainerColor = scheme.errorContainer,
                                actionContentColor = scheme.onErrorContainer,
                                onAction = { LxSourceManager.deleteSource(src.id) },
                                modifier = Modifier.transformedHeight(this, spec),
                            ) {
                                WearM3RadioRow(
                                    label = src.name,
                                    secondaryLabel = metaSub.ifBlank { null },
                                    selected = src.enabled,
                                    onSelect = {
                                        if (!src.enabled) {
                                            LxSourceManager.setSourceEnabled(src.id, true)
                                            LxSourceManager.moveSourceToTop(src.id)
                                        } else if (index > 0) {
                                            LxSourceManager.moveSourceToTop(src.id)
                                        } else {
                                            LxSourceManager.setSourceEnabled(src.id, false)
                                        }
                                    },
                                    transformation = SurfaceTransformation(spec),
                                )
                            }
                        }

                        if (lxState.engineLoaded) {
                            item {
                                WearM3ListButton(
                                    label = "释放引擎内存",
                                    onClick = { LxSourceManager.releaseAllRuntimes(isIdle = false) },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { VectorMemoryIcon(color = scheme.onSurface, size = 18.dp) },
                                )
                            }
                        }
                    }

                    if (lxState.recentLogs.isNotEmpty()) {
                        item { WearM3ListSubHeader(title = "日志", transformation = SurfaceTransformation(spec)) }
                        item {
                            WearM3ListButton(
                                label = if (showLogs) "收起日志" else "运行日志 (${lxState.recentLogs.size})",
                                onClick = { showLogs = !showLogs },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                        if (showLogs) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(scheme.surfaceContainerLow)
                                        .padding(10.dp),
                                ) {
                                    Text(
                                        text = lxState.recentLogs.take(10).joinToString("\n"),
                                        color = scheme.onSurfaceVariant,
                                        fontSize = 9.5.sp,
                                        lineHeight = 13.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            WearTextInputOverlay(
                visible = showUrlDialog,
                title = "链接导入",
                placeholder = "https://.../source.js",
                confirmLabel = "导入",
                showPasteButton = true,
                onDismiss = { showUrlDialog = false },
                onConfirm = { url ->
                    showUrlDialog = false
                    submitUrlImport(url)
                },
            )
        }
    }
}
