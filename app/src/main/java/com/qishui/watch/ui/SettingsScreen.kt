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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.ObsidianGlassCard
import com.qishui.watch.ui.components.SectionLabelRow
import com.qishui.watch.ui.components.VectorChevronRightIcon
import com.qishui.watch.ui.components.VectorDownloadIcon
import com.qishui.watch.ui.components.VectorPaletteIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.VectorTuneIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.theme.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class QualityOption(val key: String, val label: String)
private data class SignerOption(val key: String, val label: String)

private val QUALITY_OPTIONS = listOf(
    QualityOption("high", "极高 HQ（推荐快播）"),
    QualityOption("standard", "标准省流（弱网秒开）"),
    QualityOption("lossless", "无损 FLAC（手动）"),
    QualityOption("auto", "自动最高"),
)

private val SIGNER_OPTIONS = listOf(
    SignerOption("dual", "双节点 2.5s 熔断"),
    SignerOption("primary", "默认主节点"),
    SignerOption("community", "社区备用节点"),
    SignerOption("off", "关闭签名（仅基础）"),
)

@Composable
fun SettingsScreen(
    account: AccountInfo?,
    engineInfo: EngineInitResult?,
    signShort: String,
    currentPreset: ThemePreset,
    qualityKey: String,
    signerModeKey: String,
    onPreferencesChanged: (String, String) -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenLxSources: () -> Unit,
    onAccountRefreshed: (AccountInfo) -> Unit,
    onLoggedOut: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()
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
    val currentSignerLabel = SIGNER_OPTIONS.firstOrNull { it.key == signerModeKey }?.label ?: "双节点 2.5s 熔断"
    val enabledLxCount = lxState.enabledSources().size
    val primary = MaterialTheme.colorScheme.primary

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackdropCanvas(
                accentColor = primary,
                secondaryColor = MaterialTheme.colorScheme.secondary,
                intensity = 0.85f,
            )

            ScreenScaffold(
                scrollState = listState,
                contentPadding = PaddingValues(
                    top = 38.dp,
                    start = 10.dp,
                    end = 10.dp,
                    bottom = 18.dp,
                ),
                edgeButton = {
                    EdgeButton(
                        onClick = onBack,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(text = "返回", fontWeight = FontWeight.SemiBold)
                    }
                },
            ) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                        ) {
                            Text(
                                text = "偏好与引擎设置",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    item { SectionLabelRow(title = "账号与音源") }

                    item {
                        ObsidianGlassCard(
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
                                            vipRefreshMsg = "刷新失败，请检查网络"
                                        }
                                    }
                                }
                            },
                            highlighted = account?.isVip == true,
                            accentGlow = primary,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(primary.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    VectorPersonIcon(color = primary, size = 16.dp)
                                }
                                Spacer(modifier = Modifier.width(9.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = account?.nickname?.ifBlank { "汽水账号" } ?: "汽水账号",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (account?.isVip == true) AccentBadge(label = "VIP")
                                    }
                                    Text(
                                        text = when {
                                            refreshingVip -> "正在刷新会员权益..."
                                            vipRefreshMsg.isNotBlank() -> vipRefreshMsg
                                            else -> "点此刷新会员状态"
                                        },
                                        color = Color(0xFF9AA4B2),
                                        fontSize = 9.5.sp,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SettingIconRowCard(
                            title = "落雪 .js 音源管理",
                            subtitle = if (enabledLxCount > 0) "$enabledLxCount 个已启用 · ${lxState.routePolicy.shortLabel}" else "导入本地 .js 或扫码推源",
                            accent = Color(0xFF47FFB8),
                            onClick = onOpenLxSources,
                            showArrow = true,
                        ) {
                            VectorPluginIcon(color = Color(0xFF47FFB8), size = 15.dp)
                        }
                    }

                    item {
                        SettingIconRowCard(
                            title = "音源路由策略",
                            subtitle = lxState.routePolicy.label,
                            accent = primary,
                            onClick = { LxSourceManager.cycleRoutePolicy() },
                        ) {
                            VectorTuneIcon(color = primary, size = 15.dp)
                        }
                    }

                    item { SectionLabelRow(title = "音质与声学") }

                    item {
                        SettingIconRowCard(
                            title = "默认播放音质",
                            subtitle = currentQualityLabel,
                            accent = Color(0xFF7CC4FF),
                            onClick = {
                                val idx = QUALITY_OPTIONS.indexOfFirst { it.key == qualityKey }.coerceAtLeast(0)
                                val next = QUALITY_OPTIONS[(idx + 1) % QUALITY_OPTIONS.size].key
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        NativeBridge.setPreferences(next, signerModeKey)
                                    }
                                    PlaybackManager.preferredQualityKey = next
                                    onPreferencesChanged(next, signerModeKey)
                                }
                            },
                        ) {
                            VectorTuneIcon(color = Color(0xFF7CC4FF), size = 15.dp)
                        }
                    }

                    item {
                        SettingIconRowCard(
                            title = "声学音色 / 直通",
                            subtitle = playbackState.eqPreset.label,
                            accent = Color(0xFFC792FF),
                            onClick = { PlaybackManager.cycleEqPreset() },
                        ) {
                            VectorTuneIcon(color = Color(0xFFC792FF), size = 15.dp)
                        }
                    }

                    item {
                        SettingIconRowCard(
                            title = "32-bit 浮点渲染（实验）",
                            subtitle = if (floatPcmEnabled) "已开（重开应用生效，遇错自动回退）" else "已关 · 标准纯净 PCM（防静音推荐）",
                            accent = if (floatPcmEnabled) Color(0xFF47FFB8) else Color(0xFFAAB4C4),
                            onClick = {
                                val next = !floatPcmEnabled
                                floatPcmEnabled = next
                                AudioFxController.setFloatPcmEnabled(context, next)
                            },
                        ) {
                            VectorTuneIcon(color = if (floatPcmEnabled) Color(0xFF47FFB8) else Color(0xFFAAB4C4), size = 15.dp)
                        }
                    }

                    item {
                        SettingIconRowCard(
                            title = "VIP 签名节点",
                            subtitle = currentSignerLabel,
                            accent = Color(0xFFFFCA6C),
                            onClick = {
                                val idx = SIGNER_OPTIONS.indexOfFirst { it.key == signerModeKey }.coerceAtLeast(0)
                                val next = SIGNER_OPTIONS[(idx + 1) % SIGNER_OPTIONS.size].key
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        NativeBridge.setPreferences(qualityKey, next)
                                    }
                                    onPreferencesChanged(qualityKey, next)
                                }
                            },
                        ) {
                            VectorTuneIcon(color = Color(0xFFFFCA6C), size = 15.dp)
                        }
                    }

                    item { SectionLabelRow(title = "外观与存储") }

                    item {
                        SettingIconRowCard(
                            title = "外观与动态取色",
                            subtitle = currentPreset.title,
                            accent = primary,
                            onClick = onOpenThemePicker,
                            showArrow = true,
                        ) {
                            VectorPaletteIcon(color = primary, size = 15.dp)
                        }
                    }

                    item {
                        SettingIconRowCard(
                            title = "离线音乐库",
                            subtitle = "${dlState.tracks.size} 首 · ${dlState.formattedTotalSize()}",
                            accent = Color(0xFF5CE1FF),
                            onClick = onOpenDownloads,
                            showArrow = true,
                        ) {
                            VectorDownloadIcon(color = Color(0xFF5CE1FF), size = 15.dp)
                        }
                    }

                    item {
                        val statsLabel = cacheStats?.let { "${it.formattedSize()} (${it.fileCount} 文件)" } ?: "计算中..."
                        SettingIconRowCard(
                            title = if (clearingCache) "正在清理..." else "清理播放临时缓存",
                            subtitle = "$statsLabel · 不影响离线库",
                            accent = Color(0xFFAAB4C4),
                            onClick = {
                                if (!clearingCache) {
                                    scope.launch {
                                        clearingCache = true
                                        cacheStats = withContext(Dispatchers.IO) { NativeBridge.clearAudioCache() }
                                        clearingCache = false
                                    }
                                }
                            },
                        ) {
                            VectorTrashIcon(color = Color(0xFFAAB4C4), size = 14.dp)
                        }
                    }

                    item {
                        ObsidianGlassCard(onClick = {}, cornerRadius = 18.dp) {
                            Text(
                                text = "内核与固定签名",
                                color = MaterialTheme.colorScheme.secondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "v0.8.2-apple-expressive · 零 Offload 防静音\n架构: ${engineInfo?.arch ?: "arm"} (${engineInfo?.pointerBits ?: 32}-bit) · 签名: $signShort",
                                color = Color(0xFF9AA4B2),
                                fontSize = 9.5.sp,
                                lineHeight = 13.sp,
                            )
                        }
                    }

                    item {
                        ObsidianGlassCard(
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
                            highlighted = confirmLogout,
                            accentGlow = MaterialTheme.colorScheme.error,
                            cornerRadius = 18.dp,
                        ) {
                            Text(
                                text = if (confirmLogout) "再次点击确认退出登录" else "退出汽水账号",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingIconRowCard(
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    showArrow: Boolean = false,
    icon: @Composable () -> Unit,
) {
    ObsidianGlassCard(
        onClick = onClick,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                icon()
            }
            Spacer(modifier = Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = Color(0xFF9AA4B2),
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showArrow) {
                VectorChevronRightIcon(color = Color(0xFF7D889A), size = 13.dp)
            }
        }
    }
}
