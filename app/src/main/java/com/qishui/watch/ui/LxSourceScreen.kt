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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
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
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorFolderIcon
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
                        onClick = onOpenLocalFileBrowser,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(text = "本地导入 .js", fontWeight = FontWeight.SemiBold)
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
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "落雪自定义音源",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (enabledCount > 0) {
                                        "已启用 $enabledCount 个 · ${activePlatforms.joinToString("/") { it.uppercase() }}"
                                    } else {
                                        "暂未启用音源"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 顶部双格导入入口：本地文件管理器 + 手机扫码推源
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TactileGlassButton(
                                onClick = onOpenLocalFileBrowser,
                                shape = RoundedCornerShape(18.dp),
                                containerColor = Color(0xFF171A21),
                                pressedColor = Color(0xFF232834),
                                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.40f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    VectorFolderIcon(color = MaterialTheme.colorScheme.primary, size = 15.dp)
                                    Text(
                                        text = "本地文件",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                            }
                            TactileGlassButton(
                                onClick = onOpenQrImport,
                                shape = RoundedCornerShape(18.dp),
                                containerColor = Color(0xFF171A21),
                                pressedColor = Color(0xFF232834),
                                borderColor = Color(0x26FFFFFF),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    VectorQrIcon(color = Color(0xFFD6E2F0), size = 15.dp)
                                    Text(
                                        text = "扫码推源",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    // 路由策略切换
                    item {
                        Button(
                            onClick = { LxSourceManager.cycleRoutePolicy() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text(
                                text = "策略: ${lxState.routePolicy.shortLabel}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (lxState.sources.isEmpty()) {
                        item {
                            Card(
                                onClick = onOpenLocalFileBrowser,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                ),
                            ) {
                                Text(
                                    text = "还没有导入落雪 .js 音源",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "点「本地文件」直接从手表目录批量导入 .js，或点「扫码推源」用手机上传。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = lxState.sources,
                            key = { _, item -> "lx_src_${item.id}" },
                        ) { index, src ->
                            val confirming = pendingDeleteId == src.id
                            val isError = src.status == "error"
                            Card(
                                onClick = {
                                    pendingDeleteId = null
                                    LxSourceManager.setSourceEnabled(src.id, !src.enabled)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (src.enabled) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = src.name,
                                            style = MaterialTheme.typography.titleSmall,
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
                                            containerColor = when {
                                                isError -> MaterialTheme.colorScheme.errorContainer
                                                src.enabled -> Color(0x33000000)
                                                else -> Color(0x28FFFFFF)
                                            },
                                            contentColor = when {
                                                isError -> MaterialTheme.colorScheme.error
                                                src.enabled -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val metaSub = buildString {
                                        append(src.platformBadgesSummary())
                                        if (src.version.isNotBlank()) append(" · v${src.version}")
                                    }
                                    Text(
                                        text = metaSub,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (src.lastError.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = src.lastError,
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(5.dp))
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
                                                    fontSize = 10.sp,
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
                                                fontSize = 10.sp,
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
                    }

                    // 诊断日志折叠卡（排查某 .js 脚本报错原因）
                    if (lxState.recentLogs.isNotEmpty()) {
                        item {
                            TitleCard(
                                onClick = { showLogs = !showLogs },
                                title = {
                                    Text(
                                        text = if (showLogs) "收起音源运行日志" else "查看音源日志 (${lxState.recentLogs.size})",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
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
                                val text = if (showLogs) {
                                    lxState.recentLogs.take(8).joinToString("\n")
                                } else {
                                    lxState.recentLogs.firstOrNull().orEmpty()
                                }
                                Text(
                                    text = text,
                                    fontSize = 10.sp,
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
