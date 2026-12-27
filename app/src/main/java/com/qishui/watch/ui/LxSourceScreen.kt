package com.qishui.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
import com.qishui.watch.lx.LxPlatform
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.ObsidianGlassCard
import com.qishui.watch.ui.components.PlatformColorBadge
import com.qishui.watch.ui.components.SectionLabelRow
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorFolderIcon
import com.qishui.watch.ui.components.VectorPluginIcon
import com.qishui.watch.ui.components.VectorQrIcon
import com.qishui.watch.ui.components.VectorTrashIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer

@Composable
fun LxSourceScreen(
    onOpenLocalFileBrowser: () -> Unit,
    onOpenQrImport: () -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val lxState by LxSourceManager.state.collectAsState()
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var showLogs by remember { mutableStateOf(false) }

    val enabledCount = lxState.enabledSources().size
    val activePlatforms = lxState.activePlatformCodes()
    val primary = MaterialTheme.colorScheme.primary

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = onBack,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AmbientBackdropCanvas(
                accentColor = primary,
                secondaryColor = MaterialTheme.colorScheme.secondary,
                intensity = 0.9f,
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
                        onClick = onOpenLocalFileBrowser,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(text = "导入 .js 音源", fontWeight = FontWeight.SemiBold)
                    }
                },
            ) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "落雪音源引擎",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "QuickJS 32-bit · v2.x 兼容",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = primary,
                                )
                            }
                        }
                    }

                    // 顶部音源引擎状态仪表卡（点击切路由策略）
                    item {
                        ObsidianGlassCard(
                            onClick = { LxSourceManager.cycleRoutePolicy() },
                            highlighted = enabledCount > 0,
                            accentGlow = primary,
                            cornerRadius = 22.dp,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (enabledCount > 0) Color(0xFF47FFB8) else Color(0xFF6B7688)),
                                    )
                                    Text(
                                        text = if (enabledCount > 0) "$enabledCount 个音源运行中" else "未启用自定义音源",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                AccentBadge(label = lxState.routePolicy.shortLabel)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            if (activePlatforms.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    for (code in activePlatforms.take(5)) {
                                        PlatformColorBadge(code, LxPlatform.labelOf(code))
                                    }
                                }
                            } else {
                                Text(
                                    text = "点此切换换源策略 · 导入 .js 后自动解锁多平台",
                                    color = Color(0xFF9AA4B2),
                                    fontSize = 9.5.sp,
                                )
                            }
                        }
                    }

                    // 双通道高定导入瓷砖
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ObsidianGlassCard(
                                onClick = onOpenLocalFileBrowser,
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(primary.copy(alpha = 0.20f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        VectorFolderIcon(color = primary, size = 15.dp)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "本地导入",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "直选 / 文件库",
                                        color = Color(0xFF8C97A8),
                                        fontSize = 8.5.sp,
                                    )
                                }
                            }

                            ObsidianGlassCard(
                                onClick = onOpenQrImport,
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x288CC4FF)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        VectorQrIcon(color = Color(0xFF9ED0FF), size = 15.dp)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "扫码推源",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "手机网页传",
                                        color = Color(0xFF8C97A8),
                                        fontSize = 8.5.sp,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SectionLabelRow(
                            title = "已安装音源",
                            trailing = "${lxState.sources.size} 个",
                        )
                    }

                    if (lxState.sources.isEmpty()) {
                        item {
                            ObsidianGlassCard(onClick = onOpenLocalFileBrowser) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x22FFFFFF)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        VectorPluginIcon(color = Color(0xFFB4C0CE), size = 16.dp)
                                    }
                                    Spacer(modifier = Modifier.width(9.dp))
                                    Column {
                                        Text(
                                            text = "暂无落雪 .js 音源",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "点上方「本地导入」或「扫码推源」开始",
                                            color = Color(0xFF9AA4B2),
                                            fontSize = 9.5.sp,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = lxState.sources,
                            key = { _, item -> "lx_src_${item.id}" },
                        ) { index, src ->
                            val confirming = pendingDeleteId == src.id
                            val isError = src.status == "error"
                            val dotColor = when {
                                !src.enabled -> Color(0xFF6B7688)
                                isError -> Color(0xFFFF6B7A)
                                else -> Color(0xFF47FFB8)
                            }
                            ObsidianGlassCard(
                                onClick = {
                                    pendingDeleteId = null
                                    LxSourceManager.setSourceEnabled(src.id, !src.enabled)
                                },
                                highlighted = src.enabled,
                                accentGlow = if (isError) MaterialTheme.colorScheme.error else primary,
                                cornerRadius = 20.dp,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(dotColor),
                                    )
                                    Text(
                                        text = src.name,
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    AccentBadge(
                                        label = when {
                                            !src.enabled -> "已停"
                                            isError -> "异常"
                                            index == 0 -> "首选"
                                            else -> "启用"
                                        },
                                        containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else Color(0x30FFFFFF),
                                        contentColor = if (isError) MaterialTheme.colorScheme.error else Color.White,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                val codes = src.supportedPlatformCodes()
                                if (codes.isNotEmpty()) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        for (c in codes.take(5)) {
                                            PlatformColorBadge(c, LxPlatform.labelOf(c))
                                        }
                                        if (src.version.isNotBlank()) {
                                            Text(
                                                text = "v${src.version}",
                                                color = Color(0xFF8C97A8),
                                                fontSize = 9.sp,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                if (src.lastError.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = src.lastError,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (index > 0) {
                                        TactileGlassButton(
                                            onClick = { LxSourceManager.moveSourceToTop(src.id) },
                                            containerColor = Color(0x36FFFFFF),
                                            modifier = Modifier.height(24.dp),
                                        ) {
                                            Text(
                                                text = "置顶",
                                                color = Color.White,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 9.dp),
                                            )
                                        }
                                    }
                                    TactileGlassButton(
                                        onClick = { LxSourceManager.setSourceEnabled(src.id, !src.enabled) },
                                        containerColor = Color(0x28FFFFFF),
                                        modifier = Modifier.height(24.dp),
                                    ) {
                                        Text(
                                            text = if (src.enabled) "停用" else "启用",
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 9.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    TactileGlassButton(
                                        onClick = {
                                            if (confirming) {
                                                pendingDeleteId = null
                                                LxSourceManager.deleteSource(src.id)
                                            } else {
                                                pendingDeleteId = src.id
                                            }
                                        },
                                        shape = CircleShape,
                                        containerColor = if (confirming) MaterialTheme.colorScheme.errorContainer else Color(0x28FFFFFF),
                                        borderColor = if (confirming) MaterialTheme.colorScheme.error else Color(0x22FFFFFF),
                                        modifier = Modifier.size(26.dp),
                                    ) {
                                        if (confirming) {
                                            Text(
                                                text = "删",
                                                color = MaterialTheme.colorScheme.error,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        } else {
                                            VectorTrashIcon(color = Color(0xFFAAB4C2), size = 12.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (lxState.recentLogs.isNotEmpty()) {
                        item {
                            ObsidianGlassCard(
                                onClick = { showLogs = !showLogs },
                                cornerRadius = 18.dp,
                            ) {
                                Text(
                                    text = if (showLogs) "收起运行日志" else "查看引擎诊断日志 (${lxState.recentLogs.size})",
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = if (showLogs) {
                                        lxState.recentLogs.take(8).joinToString("\n")
                                    } else {
                                        lxState.recentLogs.firstOrNull().orEmpty()
                                    },
                                    color = Color(0xFF9AA4B2),
                                    fontSize = 9.5.sp,
                                    maxLines = if (showLogs) 14 else 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
