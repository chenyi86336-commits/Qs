package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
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
import com.qishui.watch.ui.components.WearCompactBadge
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearInfoCard
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearTextInputOverlay
import com.qishui.watch.ui.components.WearToastHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LxSourceScreen(
    onOpenLocalFileBrowser: () -> Unit,
    onOpenQrImport: () -> Unit,
    onBack: () -> Unit,
) {
    val view = LocalView.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val lxState by LxSourceManager.state.collectAsState()

    var showUrlDialog by remember { mutableStateOf(false) }
    var importingUrl by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var expandedSourceId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    val primaryEnabledId = remember(lxState.sources) { lxState.sources.firstOrNull { it.enabled }?.id }

    fun submitUrlImport(url: String) {
        val raw = url.trim()
        if (raw.isEmpty() || importingUrl) return
        scope.launch {
            importingUrl = true
            val res = withContext(Dispatchers.IO) { LxSourceManager.importFromUrl(raw) }
            importingUrl = false
            val ok = res.message.contains("成功") || res.message.contains("导入")
            if (ok) WearHaptics.confirm(view) else WearHaptics.reject(view)
            WearToastHost.show(res.message, isError = !ok)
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
                        ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                            Text(text = "自定义音源")
                        }
                    }

                    // 顶部 46dp 固定操作行（本地 / 链接 / 手机扫码推源），触区 >= 44dp 不变形
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WearM3ListButton(
                                label = "本地导入",
                                highlighted = lxState.sources.isEmpty(),
                                onClick = { WearHaptics.click(view); onOpenLocalFileBrowser() },
                                modifier = Modifier.weight(1f).height(44.dp),
                                leadingIcon = { VectorFolderIcon(color = scheme.primary, size = 18.dp) },
                            )
                            FilledTonalIconButton(
                                onClick = { WearHaptics.click(view); showUrlDialog = true },
                                modifier = Modifier.size(44.dp),
                            ) { VectorLinkIcon(color = scheme.primary, size = 18.dp) }
                            FilledTonalIconButton(
                                onClick = { WearHaptics.click(view); onOpenQrImport() },
                                modifier = Modifier.size(44.dp),
                            ) { VectorQrIcon(color = scheme.onSurface, size = 18.dp) }
                        }
                    }

                    if (importingUrl) {
                        item {
                            WearInfoCard(
                                title = "正在拉取并校验音源...",
                                highlighted = true,
                                leading = { CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) },
                            )
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "换源策略",
                            secondaryLabel = lxState.routePolicy.shortLabel,
                            onClick = {
                                WearHaptics.tick(view)
                                LxSourceManager.cycleRoutePolicy()
                                WearToastHost.show("策略: ${LxSourceManager.state.value.routePolicy.shortLabel}")
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorSwapIcon(color = scheme.primary, size = 18.dp) },
                        )
                    }

                    if (lxState.sources.isEmpty()) {
                        item {
                            WearInfoCard(
                                title = "尚未导入落雪音源",
                                subtitle = "支持本地 .js 文件、直链粘贴或用手机扫码推送；导入后可解锁全平台聚合搜索与换源。",
                                leading = { VectorPluginIcon(color = scheme.primary, size = 20.dp) },
                            )
                        }
                    } else {
                        item { WearM3ListSubHeader("已导入音源（点按管理）", transformation = SurfaceTransformation(spec)) }

                        itemsIndexed(lxState.sources, key = { _, src -> "src_${src.id}" }) { index, src ->
                            val isPrimary = src.enabled && src.id == primaryEnabledId
                            val statusLabel = when {
                                isPrimary -> "首选"
                                src.enabled -> "已启用"
                                else -> "已停用"
                            }
                            val badgeBg = when {
                                isPrimary -> scheme.primary
                                src.enabled -> scheme.secondaryContainer
                                else -> scheme.surfaceContainerHigh
                            }
                            val badgeFg = when {
                                isPrimary -> scheme.onPrimary
                                src.enabled -> scheme.onSecondaryContainer
                                else -> scheme.onSurfaceVariant
                            }
                            val metaSub = buildList {
                                if (src.version.isNotBlank()) add("v${src.version.removePrefix("v")}")
                                val count = src.supportedPlatformCodes().size
                                if (count > 0) add("$count 平台")
                            }.joinToString(" · ")

                            val isExpanded = expandedSourceId == src.id
                            val isConfirmingDelete = pendingDeleteId == src.id

                            Column(
                                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                // 主条目：状态徽标一目了然，点按展开/收起明确的操作按钮
                                WearM3ListButton(
                                    label = src.name,
                                    secondaryLabel = metaSub.ifBlank { null },
                                    highlighted = isPrimary,
                                    onClick = {
                                        WearHaptics.tick(view)
                                        expandedSourceId = if (isExpanded) null else src.id
                                        pendingDeleteId = null
                                    },
                                    transformation = SurfaceTransformation(spec),
                                    leadingIcon = {
                                        VectorPluginIcon(
                                            color = if (src.enabled) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            size = 18.dp,
                                        )
                                    },
                                    trailingContent = { WearCompactBadge(statusLabel, badgeBg, badgeFg) },
                                )

                                // 展开后的清晰操作条：启用/停用、设为首选、删除（带二次确认防误删）
                                if (isExpanded) {
                                    if (isConfirmingDelete) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(42.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            WearM3ListButton(
                                                label = "确认删除",
                                                destructive = true,
                                                onClick = {
                                                    WearHaptics.confirm(view)
                                                    val deletedName = src.name
                                                    LxSourceManager.deleteSource(src.id)
                                                    expandedSourceId = null
                                                    pendingDeleteId = null
                                                    WearToastHost.show("已删除「$deletedName」")
                                                },
                                                modifier = Modifier.weight(1f).height(40.dp),
                                            )
                                            WearM3ListButton(
                                                label = "取消",
                                                onClick = { pendingDeleteId = null },
                                                modifier = Modifier.weight(0.75f).height(40.dp),
                                            )
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(42.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            WearM3ListButton(
                                                label = if (src.enabled) "停用" else "启用",
                                                highlighted = !src.enabled,
                                                onClick = {
                                                    val nextEnable = !src.enabled
                                                    if (nextEnable) WearHaptics.toggleOn(view) else WearHaptics.toggleOff(view)
                                                    LxSourceManager.setSourceEnabled(src.id, nextEnable)
                                                    WearToastHost.show(if (nextEnable) "已启用「${src.name}」" else "已停用「${src.name}」")
                                                },
                                                modifier = Modifier.weight(1f).height(40.dp),
                                            )
                                            if (src.enabled && !isPrimary) {
                                                WearM3ListButton(
                                                    label = "设首选",
                                                    highlighted = true,
                                                    onClick = {
                                                        WearHaptics.confirm(view)
                                                        LxSourceManager.moveSourceToTop(src.id)
                                                        WearToastHost.show("已设为首选音源")
                                                    },
                                                    modifier = Modifier.weight(1f).height(40.dp),
                                                )
                                            }
                                            WearM3ListButton(
                                                label = "删除",
                                                destructive = true,
                                                onClick = {
                                                    WearHaptics.click(view)
                                                    pendingDeleteId = src.id
                                                },
                                                modifier = Modifier.weight(0.85f).height(40.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (lxState.engineLoaded) {
                            item {
                                WearM3ListButton(
                                    label = "释放引擎内存",
                                    secondaryLabel = "空闲时可回收 JS 引擎占用",
                                    onClick = {
                                        WearHaptics.confirm(view)
                                        LxSourceManager.releaseAllRuntimes(isIdle = false)
                                        WearToastHost.show("已释放音源引擎内存")
                                    },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { VectorMemoryIcon(color = scheme.onSurfaceVariant, size = 18.dp) },
                                )
                            }
                        }
                    }

                    if (lxState.recentLogs.isNotEmpty()) {
                        item { WearM3ListSubHeader("诊断日志", transformation = SurfaceTransformation(spec)) }
                        item {
                            WearM3ListButton(
                                label = if (showLogs) "收起日志" else "查看运行日志 (${lxState.recentLogs.size})",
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
                title = "链接导入音源",
                placeholder = "https://.../source.js",
                confirmLabel = "导入",
                showPasteButton = true,
                showVoiceButton = false,
                onDismiss = { showUrlDialog = false },
                onConfirm = { url ->
                    showUrlDialog = false
                    submitUrlImport(url)
                },
            )
        }
    }
}
