package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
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
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.CacheStats
import com.qishui.watch.bridge.EngineInitResult
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.AudioFxController
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LikedTrackStore
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorMusicNoteIcon
import com.qishui.watch.ui.components.VectorPaletteIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearM3SwitchRow
import com.qishui.watch.ui.theme.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class QualityOption(val key: String, val label: String)
private data class SignerOption(val key: String, val label: String)

private val QUALITY_OPTIONS = listOf(
    QualityOption("high", "极高 HQ（推荐）"),
    QualityOption("standard", "标准省流"),
    QualityOption("lossless", "无损 FLAC"),
    QualityOption("auto", "自动最高"),
)

private val SIGNER_OPTIONS = listOf(
    SignerOption("dual", "双节点 2.5s 熔断"),
    SignerOption("primary", "默认主节点"),
    SignerOption("community", "社区备用节点"),
    SignerOption("off", "关闭签名"),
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
    onOpenQrLogin: () -> Unit,
    onAccountRefreshed: (AccountInfo) -> Unit,
    onLoggedOut: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    val playbackState by PlaybackManager.state.collectAsState()
    val dlState by DownloadManager.state.collectAsState()
    val lxState by LxSourceManager.state.collectAsState()

    var confirmLogout by remember { mutableStateOf(false) }
    var cacheStats by remember { mutableStateOf<CacheStats?>(null) }
    var clearingCache by remember { mutableStateOf(false) }
    var refreshingVip by remember { mutableStateOf(false) }
    var vipRefreshMsg by remember { mutableStateOf("") }
    var floatPcmEnabled by remember { mutableStateOf(AudioFxController.isFloatPcmEnabled(context)) }

    LaunchedEffect(Unit) {
        cacheStats = withContext(Dispatchers.IO) { NativeBridge.getCacheStats() }
    }

    val currentQualityLabel = QUALITY_OPTIONS.firstOrNull { it.key == qualityKey }?.label ?: "极高 HQ"
    val currentSignerLabel = SIGNER_OPTIONS.firstOrNull { it.key == signerModeKey }?.label ?: "双节点"
    val activeLxName = lxState.enabledSources().firstOrNull()?.name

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
                            Text(text = "设置", color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    item { WearM3ListSubHeader(title = "账号与音源") }

                    if (isLoggedIn) {
                        item {
                            val nick = account?.nickname?.ifBlank { "已登录汽水" } ?: "已登录汽水"
                            val sub = when {
                                refreshingVip -> "正在刷新权益..."
                                vipRefreshMsg.isNotBlank() -> vipRefreshMsg
                                account?.isVip == true -> "VIP · 点此刷新状态"
                                else -> "普通账号 · 点此刷新"
                            }
                            WearM3ListButton(
                                label = nick,
                                secondaryLabel = sub,
                                highlighted = account?.isVip == true,
                                onClick = {
                                    if (!refreshingVip) {
                                        scope.launch {
                                            refreshingVip = true
                                            val acct = withContext(Dispatchers.IO) { NativeBridge.getAccountInfo() }
                                            refreshingVip = false
                                            if (acct.ok && acct.loggedIn) {
                                                onAccountRefreshed(acct)
                                                vipRefreshMsg = "权益已刷新"
                                            } else {
                                                vipRefreshMsg = "刷新失败"
                                            }
                                        }
                                    }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorPersonIcon(color = scheme.primary, size = 16.dp) },
                            )
                        }
                    } else {
                        item {
                            WearM3ListButton(
                                label = "扫码登录汽水音乐",
                                secondaryLabel = "同步歌单与私人漫游",
                                highlighted = true,
                                onClick = onOpenQrLogin,
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorPersonIcon(color = scheme.primary, size = 16.dp) },
                            )
                        }
                    }

                    item {
                        WearM3ListButton(
                            label = "自定义音源 (落雪)",
                            secondaryLabel = activeLxName ?: "未导入 · 点击管理",
                            onClick = onOpenLxSources,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorPluginIcon(color = scheme.primary, size = 16.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "音源路由策略",
                            secondaryLabel = lxState.routePolicy.label,
                            onClick = { LxSourceManager.cycleRoutePolicy() },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.onSurface, size = 16.dp) },
                        )
                    }

                    item { WearM3ListSubHeader(title = "播放与声学") }

                    item {
                        WearM3ListButton(
                            label = "默认播放音质",
                            secondaryLabel = currentQualityLabel,
                            onClick = {
                                val idx = QUALITY_OPTIONS.indexOfFirst { it.key == qualityKey }.coerceAtLeast(0)
                                val next = QUALITY_OPTIONS[(idx + 1) % QUALITY_OPTIONS.size].key
                                scope.launch {
                                    withContext(Dispatchers.IO) { NativeBridge.setPreferences(next, signerModeKey) }
                                    PlaybackManager.preferredQualityKey = next
                                    onPreferencesChanged(next, signerModeKey)
                                }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.onSurface, size = 16.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "声学音色 / 直通",
                            secondaryLabel = playbackState.eqPreset.label,
                            onClick = { PlaybackManager.cycleEqPreset() },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.secondary, size = 16.dp) },
                        )
                    }

                    item {
                        WearM3SwitchRow(
                            label = "32-bit 浮点渲染",
                            secondaryLabel = if (floatPcmEnabled) "实验性 · 重启生效" else "关闭 · 纯净防静音 PCM",
                            checked = floatPcmEnabled,
                            onCheckedChange = { next ->
                                floatPcmEnabled = next
                                AudioFxController.setFloatPcmEnabled(context, next)
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "汽水 VIP 签名节点",
                            secondaryLabel = currentSignerLabel,
                            onClick = {
                                val idx = SIGNER_OPTIONS.indexOfFirst { it.key == signerModeKey }.coerceAtLeast(0)
                                val next = SIGNER_OPTIONS[(idx + 1) % SIGNER_OPTIONS.size].key
                                scope.launch {
                                    withContext(Dispatchers.IO) { NativeBridge.setPreferences(qualityKey, next) }
                                    onPreferencesChanged(qualityKey, next)
                                }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTuneIcon(color = scheme.onSurfaceVariant, size = 16.dp) },
                        )
                    }

                    item { WearM3ListSubHeader(title = "歌词与外观") }

                    item {
                        WearM3ListButton(
                            label = "歌词显示设置",
                            secondaryLabel = "字号 · 景深模糊 · 对齐",
                            onClick = onOpenLyricsSettings,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorMusicNoteIcon(color = scheme.primary, size = 16.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "外观与动态取色",
                            secondaryLabel = currentPreset.title,
                            onClick = onOpenThemePicker,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorPaletteIcon(color = scheme.primary, size = 16.dp) },
                        )
                    }

                    item { WearM3ListSubHeader(title = "存储与内核") }

                    item {
                        WearM3ListButton(
                            label = "离线下载库",
                            secondaryLabel = "${dlState.tracks.size} 首 · ${dlState.formattedTotalSize()}",
                            onClick = onOpenDownloads,
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorDownloadIcon(color = scheme.onSurface, size = 16.dp) },
                        )
                    }

                    item {
                        val statsLabel = cacheStats?.let { "${it.formattedSize()} (${it.fileCount} 文件)" } ?: "计算中..."
                        WearM3ListButton(
                            label = if (clearingCache) "清理中..." else "清理临时播放缓存",
                            secondaryLabel = "$statsLabel · 不删离线库",
                            onClick = {
                                if (!clearingCache) {
                                    scope.launch {
                                        clearingCache = true
                                        cacheStats = withContext(Dispatchers.IO) { NativeBridge.clearAudioCache() }
                                        clearingCache = false
                                    }
                                }
                            },
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = { VectorTrashIcon(color = scheme.onSurfaceVariant, size = 15.dp) },
                        )
                    }

                    item {
                        WearM3ListButton(
                            label = "v0.9.0-lx-direct (32-bit)",
                            secondaryLabel = "OkHttp直连 · 签名 $signShort",
                            onClick = {},
                            transformation = SurfaceTransformation(spec),
                            modifier = Modifier.transformedHeight(this, spec),
                        )
                    }

                    if (isLoggedIn) {
                        item {
                            WearM3ListButton(
                                label = if (confirmLogout) "再次点击确认退出" else "退出汽水账号",
                                destructive = true,
                                onClick = {
                                    if (!confirmLogout) {
                                        confirmLogout = true
                                    } else {
                                        scope.launch {
                                            PlaybackManager.stopAndReset()
                                            LibraryStateStore.clearAll()
                                            LikedTrackStore.clear()
                                            withContext(Dispatchers.IO) { NativeBridge.logout() }
                                            onLoggedOut()
                                        }
                                    }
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
}
