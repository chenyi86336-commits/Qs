package com.qishui.watch.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.qishui.watch.state.DailyStatPoint
import com.qishui.watch.state.ListeningStatsStore
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorFontIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearInfoCard
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3RadioRow
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearToastHost
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun engineReadableTitle(mode: AudioEngineMode): String = when (mode) {
    AudioEngineMode.STANDARD -> "标准快发 (省电推荐)"
    AudioEngineMode.FLOAT_32BIT -> "Hi-Res 浮点直通"
    AudioEngineMode.HIRES_RESAMPLE -> "高解析重采样 (音质推荐)"
    AudioEngineMode.STUDIO_DSP -> "母带暖声 DSP"
}

private fun engineReadableTradeoff(mode: AudioEngineMode): String = when (mode) {
    AudioEngineMode.STANDARD -> "最省电 · 兼容最好 · 秒起播"
    AudioEngineMode.FLOAT_32BIT -> "高动态零截断 · 轻度增耗"
    AudioEngineMode.HIRES_RESAMPLE -> "高频更纯净 · 中等耗电"
    AudioEngineMode.STUDIO_DSP -> "声场更宽防破音 · 耗电略高"
}

private fun resampleReadableLabel(target: ResampleTarget): String = when (target) {
    ResampleTarget.NATIVE -> "跟随原曲 (最省电)"
    ResampleTarget.HZ_48000 -> "48 kHz (推荐 · 避开系统降质)"
    ResampleTarget.HZ_96000 -> "96 kHz (超采样 · 较耗电)"
}

@Composable
fun AudioEngineScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val cfg by AudioFxController.config.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "解码与播放内核") } }
                    item { WearM3ListSubHeader("选择播放内核", transformation = SurfaceTransformation(spec)) }

                    for (mode in AudioEngineMode.entries) {
                        item(key = "eng_${mode.id}") {
                            WearM3RadioRow(
                                label = engineReadableTitle(mode),
                                secondaryLabel = engineReadableTradeoff(mode),
                                selected = cfg.engineMode == mode,
                                onSelect = {
                                    WearHaptics.confirm(view)
                                    AudioFxController.setEngineMode(context, mode)
                                    PlaybackManager.reapplyAudioPipelineSeamless()
                                    WearToastHost.show("已切至 ${mode.shortLabel}")
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    item { WearM3ListSubHeader("输出采样率（重采样）", transformation = SurfaceTransformation(spec)) }

                    for (target in ResampleTarget.entries) {
                        item(key = "rs_${target.id}") {
                            WearM3RadioRow(
                                label = resampleReadableLabel(target),
                                selected = cfg.resampleTarget == target,
                                onSelect = {
                                    WearHaptics.confirm(view)
                                    AudioFxController.setResampleTarget(context, target)
                                    PlaybackManager.reapplyAudioPipelineSeamless()
                                    WearToastHost.show("采样率: ${target.shortLabel}")
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }

                    item { WearM3ListSubHeader("进阶输出", transformation = SurfaceTransformation(spec)) }

                    item {
                        WearM3SwitchRow(
                            label = "32-bit 浮点直通",
                            secondaryLabel = if (cfg.floatPcmEnabled) "已开 · 蓝牙/无损动态更佳，重启生效" else "默认 16-bit 抖动 · 兼容性最好",
                            checked = cfg.floatPcmEnabled,
                            onCheckedChange = { v ->
                                AudioFxController.setFloatPcmEnabled(context, v)
                                WearToastHost.show(if (v) "32-bit 已开，重启 App 生效" else "已切回 16-bit")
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

/** 近 7 日收听趋势柱状图纯展示卡片 */
@Composable
private fun WeeklyTrendBarCard(days: List<DailyStatPoint>) {
    val scheme = MaterialTheme.colorScheme
    val maxSec = remember(days) { days.maxOfOrNull { it.seconds }?.coerceAtLeast(60L) ?: 60L }
    val weekTotalSec = remember(days) { days.sumOf { it.seconds } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(text = "近 7 日趋势", color = scheme.onSurface, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = ListeningStatsStore.formatDurationReadable(weekTotalSec),
                color = scheme.primary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Canvas(modifier = Modifier.fillMaxWidth().height(42.dp)) {
            val n = days.size.coerceAtLeast(1)
            val gap = 6.dp.toPx()
            val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(4f)
            val radius = CornerRadius(barW / 2f, barW / 2f)
            days.forEachIndexed { idx, pt ->
                val x = idx * (barW + gap)
                // 底部浅轨
                drawRoundRect(
                    color = scheme.surfaceContainerHigh.copy(alpha = 0.55f),
                    topLeft = Offset(x, 0f),
                    size = Size(barW, size.height),
                    cornerRadius = radius,
                )
                val frac = (pt.seconds.toFloat() / maxSec.toFloat()).coerceIn(0f, 1f)
                val barH = if (pt.seconds > 0L) (size.height * frac).coerceAtLeast(6.dp.toPx()) else 0f
                if (barH > 0f) {
                    val isToday = idx == days.lastIndex
                    drawRoundRect(
                        color = if (isToday) scheme.primary else scheme.primary.copy(alpha = 0.58f),
                        topLeft = Offset(x, size.height - barH),
                        size = Size(barW, barH),
                        cornerRadius = radius,
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEachIndexed { idx, pt ->
                val isToday = idx == days.lastIndex
                Text(
                    text = pt.dayLabel,
                    color = if (isToday) scheme.primary else scheme.onSurfaceVariant,
                    fontSize = 9.5.sp,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RankPillBadge(rank: Int) {
    val scheme = MaterialTheme.colorScheme
    val isTop = rank == 1
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (isTop) scheme.primary else scheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$rank",
            color = if (isTop) scheme.onPrimary else scheme.onSurfaceVariant,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun ListeningStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val stats by ListeningStatsStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    var confirmClear by remember { mutableStateOf(false) }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "收听统计") } }

                    item {
                        WearInfoCard(
                            title = "累计 ${ListeningStatsStore.formatDurationReadable(stats.totalListenSeconds)}",
                            subtitle = "今日 ${ListeningStatsStore.formatDurationReadable(stats.todayListenSeconds)} · 共播 ${stats.totalPlays} 次",
                            highlighted = true,
                        )
                    }

                    if (stats.last7Days.isNotEmpty()) {
                        item { WeeklyTrendBarCard(days = stats.last7Days) }
                    }

                    if (stats.topTracks.isNotEmpty()) {
                        item { WearM3ListSubHeader("常听歌曲 Top", transformation = SurfaceTransformation(spec)) }
                        itemsIndexed(stats.topTracks.take(5), key = { idx, t -> "st_t_${idx}_${t.title}" }) { idx, item ->
                            WearInfoCard(
                                title = item.title,
                                subtitle = "${item.subtitle} · 播放 ${item.playCount} 次",
                                leading = { RankPillBadge(idx + 1) },
                            )
                        }
                    }

                    if (stats.topArtists.isNotEmpty()) {
                        item { WearM3ListSubHeader("偏好歌手", transformation = SurfaceTransformation(spec)) }
                        itemsIndexed(stats.topArtists.take(4), key = { idx, a -> "st_a_${idx}_${a.title}" }) { idx, artist ->
                            WearInfoCard(
                                title = artist.title,
                                subtitle = "${ListeningStatsStore.formatDurationReadable(artist.listenSeconds)} · ${artist.playCount} 次",
                                leading = { RankPillBadge(idx + 1) },
                            )
                        }
                    }

                    item { WearM3ListSubHeader("数据管理", transformation = SurfaceTransformation(spec)) }

                    item {
                        WearM3ListButton(
                            label = "导出统计 JSON",
                            secondaryLabel = "保存到应用 stats 文件夹",
                            onClick = {
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { ListeningStatsStore.exportReport(context) }
                                    if (res.isSuccess) { WearHaptics.confirm(view); WearToastHost.show("已导出至 stats 目录") }
                                    else { WearHaptics.reject(view); WearToastHost.show("导出失败", isError = true) }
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
                                if (!confirmClear) { WearHaptics.click(view); confirmClear = true }
                                else { WearHaptics.confirm(view); ListeningStatsStore.clear(); confirmClear = false; WearToastHost.show("已清空收听统计") }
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

@Composable
fun CustomFontScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val fontState by CustomFontStore.state.collectAsState()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) { CustomFontStore.importFontUri(context, uri) }
            res.fold(
                onSuccess = { WearHaptics.confirm(view); WearToastHost.show("已应用字体: $it") },
                onFailure = { WearHaptics.reject(view); WearToastHost.show(it.message ?: "字体导入失败", isError = true) },
            )
        }
    }

    LaunchedEffect(Unit) { CustomFontStore.refreshFonts(context) }

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "自定义字体") } }

                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(scheme.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(text = "当前：${fontState.activeFontName}", color = scheme.primary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            Text(text = "汽水手表 · Qishui", color = scheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            Text(text = "01:28 / 04:12 · 96kHz", color = scheme.onSurfaceVariant, fontSize = 11.5.sp, textAlign = TextAlign.Center)
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "挑选 .ttf / .otf 字体", highlighted = true,
                            onClick = {
                                WearHaptics.click(view)
                                runCatching { fontPicker.launch(arrayOf("*/*")) }
                                    .onFailure { WearToastHost.show("请将字体放入专属 fonts 目录后点扫描") }
                            },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorFontIcon(color = scheme.primary, size = 18.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "扫描字体目录",
                            onClick = {
                                WearHaptics.click(view)
                                CustomFontStore.refreshFonts(context)
                                WearToastHost.show("已扫描，共 ${CustomFontStore.state.value.availableFonts.size} 个字体")
                            },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorRefreshIcon(color = scheme.onSurface, size = 18.dp) },
                        )
                    }

                    item { WearM3ListSubHeader("已安装字体", transformation = SurfaceTransformation(spec)) }
                    item {
                        WearM3RadioRow("系统默认字体", fontState.activeFontId.isEmpty(), { CustomFontStore.selectFontFile(null); WearToastHost.show("已恢复系统默认字体") }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec))
                    }
                    items(fontState.availableFonts, key = { it.id }) { info ->
                        WearM3RadioRow(info.displayName, fontState.activeFontId == info.id, { CustomFontStore.selectFontFile(File(info.filePath)); WearToastHost.show("已切换字体: ${info.displayName}") }, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec))
                    }
                    if (fontState.availableFonts.isEmpty()) {
                        item { WearInfoCard("如何导入更多字体", "点上方挑选文件，或把 .ttf/.otf 放进应用 fonts 目录后点「扫描字体目录」。") }
                    }
                }
            }
        }
    }
}
