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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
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
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorFolderIcon
import com.qishui.watch.ui.components.VectorLinkIcon
import com.qishui.watch.ui.components.VectorMemoryIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorQrIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearSwipeActionRow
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

    var showUrlBox by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var importingUrl by remember { mutableStateOf(false) }
    var urlResultMsg by remember { mutableStateOf("") }
    var showLogs by remember { mutableStateOf(false) }

    val enabledSources = lxState.enabledSources()

    fun submitUrlImport() {
        val raw = urlInput.trim()
        if (raw.isEmpty() || importingUrl) return
        scope.launch {
            importingUrl = true
            urlResultMsg = "正在下载校验脚本..."
            val res = withContext(Dispatchers.IO) { LxSourceManager.importFromUrl(raw) }
            importingUrl = false
            urlResultMsg = res.message
            if (res.ok) {
                urlInput = ""
                showUrlBox = false
            }
        }
    }

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(scheme.background)) {
            AmbientBackdropCanvas(accentColor = scheme.primary, intensity = 0.55f)

            ScreenScaffold(
                scrollState = listState,
                contentPadding = PaddingValues(top = 36.dp, start = 10.dp, end = 10.dp, bottom = 18.dp),
                edgeButton = {
                    EdgeButton(
                        onClick = onBack,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ),
                    ) {
                        Text(text = "返回", fontWeight = FontWeight.SemiBold)
                    }
                },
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
                            Text(text = "自定义音源", color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // 1:1 复刻 WearUserApiScreen 顶部导入行：本地导入 + 链接导入 + 扫码推源
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WearM3ListButton(
                                label = "本地导入",
                                onClick = onOpenLocalFileBrowser,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.weight(1f),
                                leadingIcon = { VectorFolderIcon(color = scheme.primary, size = 16.dp) },
                            )
                            TactileGlassButton(
                                onClick = { showUrlBox = !showUrlBox },
                                shape = CircleShape,
                                containerColor = if (showUrlBox) scheme.primaryContainer else scheme.surfaceContainer,
                                borderColor = Color.Transparent,
                                modifier = Modifier.size(44.dp),
                            ) {
                                VectorLinkIcon(color = if (showUrlBox) scheme.primary else scheme.onSurface, size = 16.dp)
                            }
                            TactileGlassButton(
                                onClick = onOpenQrImport,
                                shape = CircleShape,
                                containerColor = scheme.surfaceContainer,
                                borderColor = Color.Transparent,
                                modifier = Modifier.size(44.dp),
                            ) {
                                VectorQrIcon(color = scheme.onSurface, size = 16.dp)
                            }
                        }
                    }

                    if (showUrlBox) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(scheme.surfaceContainer)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(scheme.surfaceContainerHigh)
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    if (urlInput.isEmpty()) {
                                        Text(text = "输入 https://...js 链接", color = scheme.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    BasicTextField(
                                        value = urlInput,
                                        onValueChange = { urlInput = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = scheme.onSurface, fontSize = 11.5.sp),
                                        cursorBrush = SolidColor(scheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { submitUrlImport() }),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                WearM3ListButton(
                                    label = if (importingUrl) "导入中..." else "确认从链接导入",
                                    highlighted = true,
                                    enabled = !importingUrl && urlInput.isNotBlank(),
                                    onClick = { submitUrlImport() },
                                )
                            }
                        }
                    }

                    if (importingUrl) {
                        item {
                            Box(modifier = Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                QishuiLoadingRing(size = 22.dp, color = scheme.primary)
                            }
                        }
                    }

                    if (urlResultMsg.isNotBlank()) {
                        item {
                            Text(
                                text = urlResultMsg,
                                color = scheme.primary,
                                fontSize = 10.5.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                            )
                        }
                    }

                    // 路由策略切换
                    item {
                        WearM3ListButton(
                            label = "换源策略: ${lxState.routePolicy.shortLabel}",
                            secondaryLabel = lxState.routePolicy.label,
                            onClick = { LxSourceManager.cycleRoutePolicy() },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.onSurfaceVariant, size = 16.dp) },
                        )
                    }

                    if (lxState.sources.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                VectorPluginIcon(color = scheme.primaryDim, size = 24.dp)
                                Text(
                                    text = "尚未导入落雪 .js 音源",
                                    color = scheme.onSurface,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "支持本地文件导入、URL 下载或手机扫码推源（原版落雪 v2 协议 + OkHttp 直连）",
                                    color = scheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        item {
                            val activeFirst = enabledSources.firstOrNull()
                            val statusText = when {
                                activeFirst == null -> "已停用全部自定义音源"
                                activeFirst.lastError.isNotBlank() -> "异常: ${activeFirst.lastError.take(28)}"
                                lxState.engineLoaded -> "就绪 · 首选 ${activeFirst.name}"
                                else -> "待命 · 共启用 ${enabledSources.size} 个（左滑删源）"
                            }
                            Text(
                                text = statusText,
                                color = if (activeFirst != null && activeFirst.lastError.isBlank()) scheme.primary else scheme.onSurfaceVariant,
                                fontSize = 10.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                            )
                        }

                        itemsIndexed(lxState.sources, key = { _, src -> "src_${src.id}" }) { index, src ->
                            val metaSub = buildList {
                                if (src.version.isNotBlank()) add("v${src.version.removePrefix("v")}")
                                val count = src.supportedPlatformCodes().size
                                if (count > 0) add("$count 平台")
                                if (index == 0 && src.enabled) add("首选")
                                if (src.lastError.isNotBlank()) add("异常")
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
                                    secondaryLabel = metaSub.ifBlank { src.platformBadgesSummary() },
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

                        // 1:1 复刻 WearUserApiScreen「释放 JS 引擎内存」按钮
                        if (lxState.engineLoaded) {
                            item {
                                WearM3ListButton(
                                    label = "释放 JS 引擎内存",
                                    secondaryLabel = "空闲 90 秒也会自动释放",
                                    onClick = { LxSourceManager.releaseAllRuntimes(isIdle = false) },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = { VectorMemoryIcon(color = scheme.onSurface, size = 16.dp) },
                                )
                            }
                        }
                    }

                    if (lxState.recentLogs.isNotEmpty()) {
                        item { WearM3ListSubHeader(title = "诊断日志") }
                        item {
                            WearM3ListButton(
                                label = if (showLogs) "收起直连与脚本日志" else "查看运行日志 (${lxState.recentLogs.size})",
                                secondaryLabel = if (showLogs) null else lxState.recentLogs.firstOrNull(),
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
        }
    }
}
