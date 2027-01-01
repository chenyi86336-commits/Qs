package com.qishui.watch.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.player.AudioEngineMode
import com.qishui.watch.player.AudioFxController
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.player.ResampleTarget
import com.qishui.watch.state.CustomFontStore
import com.qishui.watch.state.ListeningStatsStore
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorFontIcon
import com.qishui.watch.ui.components.VectorMusicNoteIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 多播放内核 & Lanczos-3 高解析抗混叠重采样设置页
 */
@Composable
fun AudioEngineScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cfg by AudioFxController.config.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    var hint by remember { mutableStateOf("") }

    LaunchedEffect(hint) { if (hint.isNotBlank()) { delay(1800L); hint = "" } }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                            Text(text = hint.ifBlank { "解码与播放内核" }, color = if (hint.isNotBlank()) scheme.primary else scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item { WearM3ListSubHeader("播放内核", transformation = SurfaceTransformation(spec)) }

                    for (mode in AudioEngineMode.entries) {
                        item(key = "eng_${mode.id}") {
                            WearM3RadioRow(
                                label = mode.label,
                                secondaryLabel = mode.desc,
                                selected = cfg.engineMode == mode,
                                onSelect = {
                                    AudioFxController.setEngineMode(context, mode)
                                    PlaybackManager.reapplyAudioPipelineSeamless()
                                    hint = "已切换 ${mode.shortLabel}"
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    item { WearM3ListSubHeader("Lanczos-3 重采样率", transformation = SurfaceTransformation(spec)) }

                    for (target in ResampleTarget.entries) {
                        item(key = "rs_${target.id}") {
                            WearM3RadioRow(
                                label = target.label,
                                selected = cfg.resampleTarget == target,
                                onSelect = {
                                    AudioFxController.setResampleTarget(context, target)
                                    PlaybackManager.reapplyAudioPipelineSeamless()
                                    hint = "重采样: ${target.shortLabel}"
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    item { WearM3ListSubHeader("底层输出", transformation = SurfaceTransformation(spec)) }

                    item {
                        WearM3SwitchRow(
                            label = "32-bit 浮点直通",
                            secondaryLabel = if (cfg.floatPcmEnabled) "已开 · 重启后生效" else "标准 16-bit + TPDF 抖动",
                            checked = cfg.floatPcmEnabled,
                            onCheckedChange = { v ->
                                AudioFxController.setFloatPcmEnabled(context, v)
                                hint = if (v) "32-bit 浮点已开启" else "已切回 16-bit"
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 深度收听统计 & 一键 JSON 数据导出页
 */
@Composable
fun ListeningStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stats by ListeningStatsStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    var toast by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(toast) { if (toast.isNotBlank()) { delay(2200L); toast = "" } }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                            Text(text = toast.ifBlank { "收听统计" }, color = if (toast.isNotBlank()) scheme.primary else scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "累计 ${ListeningStatsStore.formatDurationReadable(stats.totalListenSeconds)}",
                            secondaryLabel = "今日 ${ListeningStatsStore.formatDurationReadable(stats.todayListenSeconds)} · 共 ${stats.totalPlays} 次",
                            highlighted = true,
                            onClick = {},
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    if (stats.topTracks.isNotEmpty()) {
                        item { WearM3ListSubHeader("常听歌曲 Top", transformation = SurfaceTransformation(spec)) }
                        itemsIndexed(stats.topTracks.take(5), key = { idx, t -> "st_t_${idx}_${t.title}" }) { idx, item ->
                            WearM3ListButton(
                                label = "${idx + 1}. ${item.title}",
                                secondaryLabel = "${item.subtitle} · ${item.playCount} 次",
                                onClick = {},
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorMusicNoteIcon(color = scheme.primary, size = 17.dp) },
                            )
                        }
                    }

                    if (stats.topArtists.isNotEmpty()) {
                        item { WearM3ListSubHeader("偏好歌手", transformation = SurfaceTransformation(spec)) }
                        itemsIndexed(stats.topArtists.take(4), key = { idx, a -> "st_a_${idx}_${a.title}" }) { idx, artist ->
                            WearM3ListButton(
                                label = "${idx + 1}. ${artist.title}",
                                secondaryLabel = "${ListeningStatsStore.formatDurationReadable(artist.listenSeconds)} · ${artist.playCount} 次",
                                onClick = {},
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorPersonIcon(color = scheme.primary, size = 17.dp) },
                            )
                        }
                    }

                    item { WearM3ListSubHeader("数据管理", transformation = SurfaceTransformation(spec)) }

                    item {
                        WearM3ListButton(
                            label = "导出统计 JSON",
                            secondaryLabel = "保存到 Android/media/.../stats",
                            onClick = {
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { ListeningStatsStore.exportReport(context) }
                                    toast = if (res.isSuccess) "已导出至 stats 目录" else "导出失败"
                                }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorDownloadIcon(color = scheme.primary, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = if (confirmClear) "再次点击清空统计" else "清空统计记录",
                            destructive = confirmClear,
                            onClick = {
                                if (!confirmClear) confirmClear = true
                                else { ListeningStatsStore.clear(); confirmClear = false; toast = "统计已清空" }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTrashIcon(color = if (confirmClear) scheme.onErrorContainer else scheme.onSurfaceVariant, size = 17.dp) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 自定义字体（.ttf / .otf）导入与切换页
 */
@Composable
fun CustomFontScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fontState by CustomFontStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    var status by remember { mutableStateOf("") }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) { CustomFontStore.importFontUri(context, uri) }
            status = res.fold(onSuccess = { "已应用字体: $it" }, onFailure = { it.message ?: "导入失败" })
        }
    }

    LaunchedEffect(Unit) { CustomFontStore.refreshFonts(context) }
    LaunchedEffect(status) { if (status.isNotBlank()) { delay(2000L); status = "" } }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                            Text(text = status.ifBlank { "自定义字体" }, color = if (status.isNotBlank()) scheme.primary else scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "导入 .ttf / .otf 字体",
                            highlighted = true,
                            onClick = {
                                runCatching { fontPicker.launch(arrayOf("*/*")) }
                                    .onFailure { status = "请把字体放入 Android/media/.../fonts" }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorFontIcon(color = scheme.primary, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "扫描字体目录",
                            onClick = { CustomFontStore.refreshFonts(context); status = "扫描完成" },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorRefreshIcon(color = scheme.onSurface, size = 18.dp) },
                        )
                    }

                    item { WearM3ListSubHeader("已安装字体", transformation = SurfaceTransformation(spec)) }

                    item {
                        WearM3RadioRow(
                            label = "系统默认字体",
                            selected = fontState.activeFontId.isEmpty(),
                            onSelect = { CustomFontStore.selectFontFile(null); status = "已恢复默认字体" },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    items(fontState.availableFonts, key = { it.id }) { info ->
                        WearM3RadioRow(
                            label = info.displayName,
                            selected = fontState.activeFontId == info.id,
                            onSelect = { CustomFontStore.selectFontFile(File(info.filePath)); status = "已应用 ${info.displayName}" },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    if (fontState.availableFonts.isEmpty()) {
                        item {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "也可将 .ttf/.otf 放入\nAndroid/media/.../fonts 后点扫描",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
