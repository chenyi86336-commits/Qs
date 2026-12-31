package com.qishui.watch.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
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
import com.qishui.watch.ui.components.VectorArrowBackIcon
import com.qishui.watch.ui.components.VectorFileJsIcon
import com.qishui.watch.ui.components.VectorFolderIcon
import com.qishui.watch.ui.components.VectorLockIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearM3ListButton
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
)

private fun hasAllFilesAccess(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}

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
    if (bytes < 1024L) return "${bytes} B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1f KB".format(kb)
    return "%.1f MB".format(kb / 1024.0)
}

/**
 * 1:1 复刻 lx-music-compose `WearFilePickerScreen.kt`：
 * - 根目录列表清晰展示权限锁状态（免权限 SAF 直选 + 媒体导入夹 + 专属目录 + Download/Documents/存储根目录）
 * - 支持目录内一键批量导入全部 .js
 */
@Composable
fun LocalFileBrowserScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme

    val sdRoot = remember { Environment.getExternalStorageDirectory() }
    val appImportDir = remember { LxSourceManager.getAppImportDir(context) }
    val mediaImportDir = remember { LxSourceManager.getMediaImportDir(context) }

    val roots = remember(sdRoot, appImportDir, mediaImportDir) {
        buildList {
            if (mediaImportDir != null) {
                add(StorageRootItem("media", "媒体导入夹", "Android/media/.../lx_sources", mediaImportDir, false))
            }
            add(StorageRootItem("app", "应用专属目录", "免权限导入目录", appImportDir, false))
            add(StorageRootItem("download", "Download 下载", "/sdcard/Download", File(sdRoot, "Download"), true))
            add(StorageRootItem("documents", "Documents 文档", "/sdcard/Documents", File(sdRoot, "Documents"), true))
            add(StorageRootItem("root", "内部存储根目录", "/sdcard", sdRoot, true))
        }
    }

    var allFilesGranted by remember { mutableStateOf(hasAllFilesAccess()) }
    var activeRoot by remember { mutableStateOf<StorageRootItem?>(null) }
    var currentDir by remember { mutableStateOf<File?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var jsCountInDir by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }

    val safPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            statusText = "正在校验 ${uris.size} 个文件..."
            val batchRes = withContext(Dispatchers.IO) { LxSourceManager.importFromUris(context, uris) }
            importing = false
            statusText = batchRes.summary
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
        if (dir == null) {
            entries = emptyList()
            jsCountInDir = 0
            return@LaunchedEffect
        }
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

    WatchSwipeDismissContainer(
        edgeOnly = false,
        onDismiss = {
            if (currentDir != null) {
                val dir = currentDir
                val rootDir = activeRoot?.directory
                if (dir == null || rootDir == null || dir.absolutePath == rootDir.absolutePath) {
                    currentDir = null
                    activeRoot = null
                } else {
                    currentDir = dir.parentFile
                }
            } else {
                onBack()
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize().background(scheme.background)) {
            AmbientBackdropCanvas(accentColor = scheme.primary, intensity = 0.55f)

            ScreenScaffold(
                scrollState = listState,
                contentPadding = PaddingValues(top = 36.dp, start = 10.dp, end = 10.dp, bottom = 18.dp),
                edgeButton = {
                    EdgeButton(
                        onClick = {
                            if (!importing) {
                                when {
                                    showBatchEdge -> {
                                        val targetDir = currentDir
                                        if (targetDir != null) {
                                            scope.launch {
                                                importing = true
                                                statusText = "正在批量导入 $jsCountInDir 个 .js..."
                                                val res = withContext(Dispatchers.IO) { LxSourceManager.importDirectory(targetDir) }
                                                importing = false
                                                statusText = res.summary
                                            }
                                        }
                                    }
                                    showGrantEdge -> {
                                        val ok = openAllFilesSettings(context)
                                        if (!ok) {
                                            statusText = "手表未开放系统权限页，请点顶部「系统直选」或使用媒体导入夹"
                                        }
                                    }
                                    else -> onBack()
                                }
                            }
                        },
                        enabled = !importing,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = when {
                                importing -> "导入中..."
                                showBatchEdge -> "导入全部 ($jsCountInDir)"
                                showGrantEdge -> "授权全部文件"
                                else -> "完成"
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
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
                            Text(
                                text = if (showingRoots) "选择存储位置" else (currentDir?.name?.ifBlank { activeRoot?.label } ?: "文件浏览"),
                                color = scheme.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (importing) {
                        item {
                            Box(modifier = Modifier.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                QishuiLoadingRing(size = 22.dp, color = scheme.primary)
                            }
                        }
                    }

                    if (statusText.isNotBlank()) {
                        item {
                            Text(
                                text = statusText,
                                color = scheme.primary,
                                fontSize = 10.5.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                            )
                        }
                    }

                    if (showingRoots) {
                        item {
                            WearM3ListButton(
                                label = "系统直选 .js（免权限）",
                                secondaryLabel = "直接勾选 Download 中的脚本",
                                highlighted = true,
                                onClick = {
                                    if (!importing) {
                                        runCatching { safPickerLauncher.launch(arrayOf("*/*")) }
                                            .onFailure { statusText = "系统未内置文件选择器，请使用下方目录或扫码推源" }
                                    }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorFileJsIcon(color = scheme.primary, size = 17.dp) },
                            )
                        }

                        items(roots, key = { it.id }) { root ->
                            val locked = root.requiresAllFiles && !allFilesGranted
                            WearM3ListButton(
                                label = root.label,
                                secondaryLabel = if (locked) "需开启全部文件访问权限" else root.subtitle,
                                onClick = {
                                    statusText = ""
                                    if (locked) {
                                        if (!openAllFilesSettings(context)) {
                                            statusText = "请用 ADB 授权 MANAGE_EXTERNAL_STORAGE 或将 .js 放进「媒体导入夹」"
                                        }
                                    } else {
                                        activeRoot = root
                                        currentDir = root.directory
                                    }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = {
                                    if (locked) {
                                        VectorLockIcon(color = scheme.onSurfaceVariant, size = 16.dp)
                                    } else {
                                        VectorFolderIcon(color = scheme.onSurface, size = 16.dp)
                                    }
                                },
                            )
                        }
                    } else {
                        item {
                            WearM3ListButton(
                                label = "返回上一级",
                                onClick = {
                                    val dir = currentDir
                                    val rootDir = activeRoot?.directory
                                    if (dir == null || rootDir == null || dir.absolutePath == rootDir.absolutePath) {
                                        currentDir = null
                                        activeRoot = null
                                    } else {
                                        currentDir = dir.parentFile
                                    }
                                },
                                transformation = SurfaceTransformation(spec),
                                modifier = Modifier.transformedHeight(this, spec),
                                leadingIcon = { VectorArrowBackIcon(color = scheme.onSurface, size = 16.dp) },
                            )
                        }

                        if (entries.isEmpty()) {
                            item {
                                Text(
                                    text = "当前目录没有 .js 音源文件",
                                    color = scheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                )
                            }
                        } else {
                            items(entries, key = { it.absolutePath }) { file ->
                                val isDir = file.isDirectory
                                WearM3ListButton(
                                    label = file.name,
                                    secondaryLabel = if (isDir) "文件夹" else formatFileSizeShort(file.length()),
                                    onClick = {
                                        if (!importing) {
                                            if (isDir) {
                                                statusText = ""
                                                currentDir = file
                                            } else {
                                                scope.launch {
                                                    importing = true
                                                    statusText = "正在导入 ${file.name}..."
                                                    val res = withContext(Dispatchers.IO) { LxSourceManager.importFromFile(file) }
                                                    importing = false
                                                    statusText = res.message
                                                }
                                            }
                                        }
                                    },
                                    transformation = SurfaceTransformation(spec),
                                    modifier = Modifier.transformedHeight(this, spec),
                                    leadingIcon = {
                                        if (isDir) {
                                            VectorFolderIcon(color = scheme.primary, size = 16.dp)
                                        } else {
                                            VectorFileJsIcon(color = scheme.onSurface, size = 16.dp)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
