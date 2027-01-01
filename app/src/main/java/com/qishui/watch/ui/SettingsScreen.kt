package com.qishui.watch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.CacheStats
import com.qishui.watch.bridge.EngineInitResult
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.AudioFxController
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.AppearanceSettingsStore
import com.qishui.watch.state.CustomFontStore
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.state.ListeningStatsStore
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorFontIcon
import com.qishui.watch.ui.components.VectorHqBadgeIcon
import com.qishui.watch.ui.components.VectorLyricsIcon
import com.qishui.watch.ui.components.VectorPaletteIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorStatsIcon
import com.qishui.watch.ui.components.VectorSwapIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.theme.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class QualityOption(val key: String, val label: String)

private val QUALITY_OPTIONS = listOf(
    QualityOption("high", "极高 HQ"),
    QualityOption("standard", "标准省流"),
    QualityOption("lossless", "无损 FLAC"),
    QualityOption("auto", "自动最高"),
)

@Composable
fun SettingsScreen(
    account: AccountInfo?,
    isLoggedIn: Boolean,
    engineInfo: EngineInitResult?,
    signShort: String,
    currentPreset: ThemePreset,
    qualityKey: String,
    signerModeKey: String,
    onPreferencesChanged: (String, String) -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenLxSources: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onOpenAudioEngine: () -> Unit,
    onOpenListeningStats: () -> Unit,
    onOpenCustomFont: () -> Unit,
    onOpenQrLogin: () -> Unit,
    onAccountRefreshed: (AccountInfo) -> Unit,
    onLoggedOut: () -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    val playbackState by PlaybackManager.state.collectAsState()
    val audioCfg by AudioFxController.config.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val lxState by LxSourceManager.state.collectAsState()
    val appearance by AppearanceSettingsStore.state.collectAsState()
    val stats by ListeningStatsStore.state.collectAsState()
    val fontState by CustomFontStore.state.collectAsState()

    var confirmLogout by remember { mutableStateOf(false) }
    var cacheStats by remember { mutableStateOf<CacheStats?>(null) }
    var clearingCache by remember { mutableStateOf(false) }
    var refreshingVip by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { cacheStats = withContext(Dispatchers.IO) { NativeBridge.getCacheStats() } }

    val currentQualityLabel = QUALITY_OPTIONS.firstOrNull { it.key == qualityKey }?.label ?: "极高 HQ"
    val activeLxName = lxState.enabledSources().firstOrNull()?.name

    WatchSwipeDismissContainer(edgeOnly = false, onDismiss = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState, contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item { ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(text = "设置") } }

                    item { WearM3ListSubHeader("账号与音源", transformation = SurfaceTransformation(spec)) }

                    if (isLoggedIn) {
                        item {
                            val nick = account?.nickname?.ifBlank { "汽水账号" } ?: "汽水账号"
                            val sub = when { refreshingVip -> "刷新中..."; account?.isVip == true -> "VIP"; else -> "已登录" }
                            WearM3ListButton(
                                label = nick, secondaryLabel = sub, highlighted = account?.isVip == true,
                                onClick = {
                                    if (!refreshingVip) {
                                        scope.launch {
                                            refreshingVip = true
                                            val acct = withContext(Dispatchers.IO) { NativeBridge.getAccountInfo() }
                                            refreshingVip = false
                                            if (acct.ok && acct.loggedIn) onAccountRefreshed(acct)
                                        }
                                    }
                                },
                                transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorPersonIcon(scheme.primary, 19.dp) },
                            )
                        }
                    } else {
                        item {
                            WearM3ListButton("登录汽水", onOpenQrLogin, highlighted = true, showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorPersonIcon(scheme.primary, 19.dp) })
                        }
                    }

                    item {
                        WearM3ListButton("音源管理", onOpenLxSources, secondaryLabel = activeLxName ?: "未导入", showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorPluginIcon(scheme.primary, 19.dp) })
                    }
                    item {
                        WearM3ListButton("换源策略", { LxSourceManager.cycleRoutePolicy() }, secondaryLabel = lxState.routePolicy.shortLabel, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorSwapIcon(scheme.primary, 19.dp) })
                    }

                    item { WearM3ListSubHeader("音频与内核", transformation = SurfaceTransformation(spec)) }

                    item {
                        WearM3ListButton(
                            label = "播放内核与重采样",
                            secondaryLabel = "${audioCfg.engineMode.shortLabel} · ${audioCfg.resampleTarget.shortLabel}",
                            showChevron = true,
                            onClick = onOpenAudioEngine,
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorHqBadgeIcon(scheme.primary, 19.dp) },
                        )
                    }
                    item {
                        WearM3ListButton(
                            label = "偏好音质", secondaryLabel = currentQualityLabel,
                            onClick = {
                                val idx = QUALITY_OPTIONS.indexOfFirst { it.key == qualityKey }.coerceAtLeast(0)
                                val next = QUALITY_OPTIONS[(idx + 1) % QUALITY_OPTIONS.size].key
                                scope.launch {
                                    withContext(Dispatchers.IO) { NativeBridge.setPreferences(next, signerModeKey) }
                                    PlaybackManager.preferredQualityKey = next
                                    onPreferencesChanged(next, signerModeKey)
                                }
                            },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorHqBadgeIcon(scheme.primary, 19.dp) },
                        )
                    }
                    item {
                        WearM3ListButton(
                            label = "声学音效", secondaryLabel = playbackState.eqPreset.shortLabel,
                            onClick = { PlaybackManager.cycleEqPreset() },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(scheme.primary, 19.dp) },
                        )
                    }

                    item { WearM3ListSubHeader("外观与个性", transformation = SurfaceTransformation(spec)) }

                    item {
                        WearM3ListButton(
                            label = "外观与动效",
                            secondaryLabel = if (appearance.fluidBackgroundEnabled) "流体 · 封面流" else "极简暗底",
                            showChevron = true, onClick = onOpenThemePicker,
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorPaletteIcon(scheme.primary, 19.dp) },
                        )
                    }
                    item {
                        WearM3ListButton("歌词设置", onOpenLyricsSettings, showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorLyricsIcon(scheme.primary, 19.dp) })
                    }
                    item {
                        WearM3ListButton("自定义字体", onOpenCustomFont, secondaryLabel = fontState.activeFontName, showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorFontIcon(scheme.primary, 19.dp) })
                    }

                    item { WearM3ListSubHeader("统计与存储", transformation = SurfaceTransformation(spec)) }

                    item {
                        WearM3ListButton(
                            label = "深度收听统计",
                            secondaryLabel = ListeningStatsStore.formatDurationReadable(stats.totalListenSeconds),
                            showChevron = true, onClick = onOpenListeningStats,
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorStatsIcon(scheme.primary, 19.dp) },
                        )
                    }
                    item {
                        WearM3ListButton("离线管理", onOpenDownloads, secondaryLabel = "${dlState.tracks.size} 首 · ${dlState.formattedTotalSize()}", showChevron = true, transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec), leadingIcon = { VectorDownloadIcon(scheme.primary, 19.dp) })
                    }
                    item {
                        WearM3ListButton(
                            label = if (clearingCache) "清理中..." else "清理缓存",
                            secondaryLabel = cacheStats?.formattedSize() ?: "...",
                            onClick = {
                                if (!clearingCache) {
                                    scope.launch { clearingCache = true; cacheStats = withContext(Dispatchers.IO) { NativeBridge.clearAudioCache() }; clearingCache = false }
                                }
                            },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTrashIcon(scheme.primary, 18.dp) },
                        )
                    }
                    item {
                        WearM3ListButton("版本 v0.9.5", {}, secondaryLabel = "32-bit · $signShort", transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec))
                    }

                    if (isLoggedIn) {
                        item {
                            WearM3ListButton(
                                label = if (confirmLogout) "再次点击退出" else "退出账号", destructive = true,
                                onClick = {
                                    if (!confirmLogout) confirmLogout = true
                                    else scope.launch {
                                        PlaybackManager.stopAndReset(); LibraryStateStore.clearAll(); LikedTrackStore.clear()
                                        withContext(Dispatchers.IO) { NativeBridge.logout() }
                                        onLoggedOut()
                                    }
                                },
                                transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            )
                        }
                    }
                }
            }
        }
    }
}
