package com.qishui.watch.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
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
import com.qishui.watch.ui.components.VectorArrowBackIcon
import com.qishui.watch.ui.components.VectorFileJsIcon
import com.qishui.watch.ui.components.VectorFolderIcon
import com.qishui.watch.ui.components.VectorLockIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearCompactBadge
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearInfoCard
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearM3ListSubHeader
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearToastHost
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class StorageRootItem(
    val id: String,
    val label: String,
    val subtitle: String,
    val directory: File,
    val requiresAllFiles: Boolean,
    val recommended: Boolean = false,
)

private fun hasAllFilesAccess(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true

private fun openAllFilesSettings(context: Context): Boolean {
    val pkgUri = Uri.parse("package:${context.packageName}")
    val intents = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkgUri))
            add(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri))
    }
    for (intent in intents) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
    }
    return false
}

private fun formatFileSizeShort(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    return if (kb < 1024.0) "%.1f KB".format(kb) else "%.1f MB".format(kb / 1024.0)
}

@Composable
fun LocalFileBrowserScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val sdRoot = remember { Environment.getExternalStorageDirectory() }
    val appImportDir = remember { LxSourceManager.getAppImportDir(context) }
    val mediaImportDir = remember { LxSourceManager.getMediaImportDir(context) }

    // 推荐免权限目录置顶，常用系统目录翻译为人话名称
    val roots = remember(sdRoot, appImportDir, mediaImportDir) {
        buildList {
            if (mediaImportDir != null) {
                add(StorageRootItem("media", "专属导入文件夹", "免授权 · 传文件到这里最方便", mediaImportDir, false, recommended = true))
            }
            add(StorageRootItem("download", "下载目录", "手机或浏览器传过来的文件", File(sdRoot, "Download"), true, recommended = true))
            add(StorageRootItem("music", "音乐目录", "手表 Music 文件夹", File(sdRoot, "Music"), true))
            add(StorageRootItem("documents", "文档目录", "手表 Documents 文件夹", File(sdRoot, "Documents"), true))
            add(StorageRootItem("app", "内置脚本目录", "免授权 · 应用内部目录", appImportDir, false))
            add(StorageRootItem("root", "全部存储目录", "从手表根目录浏览", sdRoot, true))
        }
    }

    var allFilesGranted by remember { mutableStateOf(hasAllFilesAccess()) }
    var activeRoot by remember { mutableStateOf<StorageRootItem?>(null) }
    var currentDir by remember { mutableStateOf<File?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var jsCountInDir by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }

    val safPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            val batchRes = withContext(Dispatchers.IO) { LxSourceManager.importFromUris(context, uris) }
            importing = false
            WearHaptics.confirm(view)
            WearToastHost.show(batchRes.summary)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            allFilesGranted = hasAllFilesAccess()
            refreshTick += 1
        }
    }

    LaunchedEffect(currentDir, refreshTick) {
        val dir = currentDir
        if (dir == null) { entries = emptyList(); jsCountInDir = 0; return@LaunchedEffect }
        val (list, jsCount) = withContext(Dispatchers.IO) {
            val raw = runCatching { dir.listFiles() }.getOrNull().orEmpty()
            val jsOnlyCount = raw.count { it.isFile && it.name.endsWith(".js", ignoreCase = true) }
            val filtered = raw
                .filter { f -> !f.name.startsWith(".") && (f.isDirectory || f.name.endsWith(".js", ignoreCase = true)) }
                .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            filtered to jsOnlyCount
        }
        entries = list
        jsCountInDir = jsCount
    }

    val showingRoots = currentDir == null
    val showGrantEdge = showingRoots && !allFilesGranted
    val showBatchEdge = !showingRoots && jsCountInDir > 0

    val listBody: @Composable (PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(
            state = listState, contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(
                        text = if (showingRoots) "本地导入音源" else (if (currentDir?.absolutePath == activeRoot?.directory?.absolutePath) activeRoot?.label ?: "文件夹" else currentDir?.name ?: "文件夹"),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (importing) {
                item {
                    WearInfoCard(
                        title = "正在校验并导入...",
                        highlighted = true,
                        leading = { CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) },
                    )
                }
            }

            if (showingRoots) {
                item {
                    WearM3ListButton(
                        label = "直接挑选 .js 文件",
                        secondaryLabel = "推荐 · 无需文件权限",
                        highlighted = true,
                        onClick = {
                            if (!importing) {
                                WearHaptics.click(view)
                                runCatching { safPickerLauncher.launch(arrayOf("*/*")) }.onFailure {
                                    WearHaptics.reject(view)
                                    WearToastHost.show("手表未带文件选择器，请选下方目录", isError = true)
                                }
                            }
                        },
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorFileJsIcon(color = scheme.primary, size = 18.dp) },
                    )
                }

                item { WearM3ListSubHeader("常用位置", transformation = SurfaceTransformation(spec)) }

                items(roots, key = { it.id }) { root ->
                    val locked = root.requiresAllFiles && !allFilesGranted
                    WearM3ListButton(
                        label = root.label,
                        secondaryLabel = if (locked) "点此开启文件权限后可浏览" else root.subtitle,
                        showChevron = !locked,
                        onClick = {
                            WearHaptics.click(view)
                            if (locked) {
                                if (!openAllFilesSettings(context)) {
                                    WearToastHost.show("请用上方免权限入口或扫码传源")
                                }
                            } else {
                                activeRoot = root
                                currentDir = root.directory
                            }
                        },
                        transformation = SurfaceTransformation(spec),
                        modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = {
                            if (locked) VectorLockIcon(color = scheme.onSurfaceVariant, size = 17.dp)
                            else VectorFolderIcon(color = if (root.recommended) scheme.primary else scheme.onSurfaceVariant, size = 18.dp)
                        },
                        trailingContent = if (root.recommended && !locked) {
                            { WearCompactBadge("推荐", scheme.primaryContainer, scheme.primary) }
                        } else null,
                    )
                }
            } else {
                item {
                    WearM3ListButton(
                        label = "返回上一级",
                        onClick = {
                            val dir = currentDir; val rootDir = activeRoot?.directory
                            if (dir == null || rootDir == null || dir.absolutePath == rootDir.absolutePath) {
                                currentDir = null; activeRoot = null
                            } else currentDir = dir.parentFile
                        },
                        transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        leadingIcon = { VectorArrowBackIcon(color = scheme.onSurface, size = 17.dp) },
                    )
                }

                if (entries.isEmpty()) {
                    item {
                        WearInfoCard(
                            title = "这里还没有 .js 音源文件",
                            subtitle = "把落雪 .js 文件传到此目录，或点左上角/右滑换其他目录看看。",
                        )
                    }
                } else {
                    items(entries, key = { it.absolutePath }) { file ->
                        val isDir = file.isDirectory
                        WearM3ListButton(
                            label = file.name,
                            secondaryLabel = if (isDir) "文件夹" else formatFileSizeShort(file.length()),
                            showChevron = isDir,
                            onClick = {
                                if (!importing) {
                                    if (isDir) { WearHaptics.click(view); currentDir = file }
                                    else {
                                        scope.launch {
                                            importing = true
                                            val res = withContext(Dispatchers.IO) { LxSourceManager.importFromFile(file) }
                                            importing = false
                                            val ok = res.message.contains("成功") || res.message.contains("导入")
                                            if (ok) WearHaptics.confirm(view) else WearHaptics.reject(view)
                                            WearToastHost.show(res.message, isError = !ok)
                                        }
                                    }
                                }
                            },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = {
                                if (isDir) VectorFolderIcon(color = scheme.primary, size = 18.dp)
                                else VectorFileJsIcon(color = scheme.onSurface, size = 18.dp)
                            },
                        )
                    }
                }
            }
        }
    }

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = {
            if (currentDir != null) {
                val dir = currentDir; val rootDir = activeRoot?.directory
                if (dir == null || rootDir == null || dir.absolutePath == rootDir.absolutePath) {
                    currentDir = null; activeRoot = null
                } else currentDir = dir.parentFile
            } else onBack()
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            if (showBatchEdge || showGrantEdge) {
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = {
                                if (!importing) {
                                    if (showBatchEdge) {
                                        val targetDir = currentDir
                                        if (targetDir != null) {
                                            scope.launch {
                                                importing = true
                                                val res = withContext(Dispatchers.IO) { LxSourceManager.importDirectory(targetDir) }
                                                importing = false
                                                WearHaptics.confirm(view)
                                                WearToastHost.show(res.summary)
                                            }
                                        }
                                    } else {
                                        if (!openAllFilesSettings(context)) {
                                            WearToastHost.show("请用顶部「直接挑选 .js 文件」或专属导入夹")
                                        }
                                    }
                                }
                            },
                            enabled = !importing,
                            buttonSize = EdgeButtonSize.Small,
                            colors = ButtonDefaults.buttonColors(scheme.primary, scheme.onPrimary),
                        ) {
                            Text(
                                text = when {
                                    importing -> "导入中..."
                                    showBatchEdge -> "导入全部 ($jsCountInDir)"
                                    else -> "去开启文件权限"
                                },
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                ) { listBody(it) }
            } else {
                ScreenScaffold(scrollState = listState) { listBody(it) }
            }
        }
    }
}
