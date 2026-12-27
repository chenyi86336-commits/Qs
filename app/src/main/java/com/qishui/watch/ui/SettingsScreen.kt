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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.AccountInfo
import com.qishui.watch.bridge.CacheStats
import com.qishui.watch.bridge.EngineInitResult
import com.qishui.watch.bridge.NativeBridge
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.state.DownloadManager
import com.qishui.watch.state.LibraryStateStore
import com.qishui.watch.state.LikedTrackStore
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

    LaunchedEffect(Unit) {
        cacheStats = withContext(Dispatchers.IO) { NativeBridge.getCacheStats() }
    }

    val currentQualityLabel = QUALITY_OPTIONS.firstOrNull { it.key == qualityKey }?.label ?: "极高 HQ"
    val currentSignerLabel = SIGNER_OPTIONS.firstOrNull { it.key == signerModeKey }?.label ?: "双节点 2.5s 熔断"
    val enabledLxCount = lxState.enabledSources().size

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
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
                            containerColor = MaterialTheme.colorScheme.primary,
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
                                text = "音质、音源与账号",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    item {
                        val acctText = buildList {
                            add("昵称: ${account?.nickname?.ifBlank { "已登录" } ?: "未知"}")
                            add("会员: ${if (account?.isVip == true) "VIP (${account.vipStage.ifBlank { "有效" }})" else "普通账号"}")
                            if (vipRefreshMsg.isNotBlank()) add(vipRefreshMsg)
                        }.joinToString(separator = "\n")

                        TitleCard(
                            onClick = {
                                if (!refreshingVip) {
                                    scope.launch {
                                        refreshingVip = true
                                        val acct = withContext(Dispatchers.IO) { NativeBridge.getAccountInfo() }
                                        refreshingVip = false
                                        if (acct.ok && acct.loggedIn) {
                                            onAccountRefreshed(acct)
                                            vipRefreshMsg = "权益状态已刷新"
                                        } else {
                                            vipRefreshMsg = "刷新失败，请检查网络"
                                        }
                                    }
                                }
                            },
                            title = { Text(if (refreshingVip) "正在刷新权益..." else "汽水账号（点此刷新）", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                titleColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Text(text = acctText, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    item {
                        Button(
                            onClick = onOpenLxSources,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        ) {
                            Text(
                                text = if (enabledLxCount > 0) "落雪音源: $enabledLxCount 个已启用" else "导入落雪 .js 自定义音源",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    item {
                        Button(
                            onClick = { LxSourceManager.cycleRoutePolicy() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text("音源策略: ${lxState.routePolicy.shortLabel}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item {
                        Button(
                            onClick = onOpenDownloads,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text("离线下载库: ${dlState.tracks.size} 首 (${dlState.formattedTotalSize()})", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item {
                        Button(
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text("默认音质: $currentQualityLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item {
                        Button(
                            onClick = { PlaybackManager.cycleEqPreset() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text("音效 EQ: ${playbackState.eqPreset.label}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item {
                        Button(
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text("VIP 签名: $currentSignerLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item {
                        Button(
                            onClick = onOpenThemePicker,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text("外观配色: ${currentPreset.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    item {
                        val statsLabel = cacheStats?.let { "${it.formattedSize()} (${it.fileCount} 文件)" } ?: "计算中..."
                        Button(
                            onClick = {
                                if (!clearingCache) {
                                    scope.launch {
                                        clearingCache = true
                                        cacheStats = withContext(Dispatchers.IO) { NativeBridge.clearAudioCache() }
                                        clearingCache = false
                                    }
                                }
                            },
                            enabled = !clearingCache,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text(
                                text = if (clearingCache) "清理中..." else "清临时缓存: $statsLabel",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    item {
                        val kernelText = listOf(
                            "内核: libresoda v${engineInfo?.engineVersion ?: "0.8.0"} + QuickJS 32-bit",
                            "架构: ${engineInfo?.arch ?: "arm"} (${engineInfo?.pointerBits ?: 32}-bit)",
                            "签名: $signShort",
                        ).joinToString(separator = "\n")

                        TitleCard(
                            onClick = {},
                            title = { Text("内核与签名", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                titleColor = MaterialTheme.colorScheme.secondary,
                            ),
                        ) {
                            Text(text = kernelText, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    item {
                        Button(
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Text(if (confirmLogout) "再次点击确认退出" else "退出汽水账号")
                        }
                    }
                }
            }
        }
    }
}
