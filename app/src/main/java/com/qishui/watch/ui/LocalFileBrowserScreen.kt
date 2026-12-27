package com.qishui.watch.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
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
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.lx.LxSourceManager
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorFileJsIcon
import com.qishui.watch.ui.components.VectorFolderIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DirBookmark(val label: String, val dir: File)

private fun hasExternalStoragePermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        if (Environment.isExternalStorageManager()) return true
    }
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_EXTERNAL_STORAGE,
    ) == PackageManager.PERMISSION_GRANTED
}

private fun openStoragePermissionSettings(context: Context) {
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
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (ok) return
    }
}

private fun formatFileSizeShort(bytes: Long): String {
    if (bytes < 1024L) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1fKB".format(kb)
    return "%.1fMB".format(kb / 1024.0)
}

@Composable
fun LocalFileBrowserScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val lxState by LxSourceManager.state.collectAsState()

    val sdRoot = remember { Environment.getExternalStorageDirectory() }
    val appImportDir = remember { LxSourceManager.getAppImportDir(context) }

    val bookmarks = remember(sdRoot, appImportDir) {
        listOf(
            DirBookmark("Download", File(sdRoot, "Download")),
            DirBookmark("Documents", File(sdRoot, "Documents")),
            DirBookmark("Music", File(sdRoot, "Music")),
            DirBookmark("专属目录", appImportDir),
            DirBookmark("根目录", sdRoot),
        )
    }

    var hasPermission by remember { mutableStateOf(hasExternalStoragePermission(context)) }
    val initialDir = remember(hasPermission) {
        val dl = File(sdRoot, "Download")
        when {
            hasPermission && dl.isDirectory && dl.canRead() -> dl
            hasPermission && sdRoot.isDirectory && sdRoot.canRead() -> sdRoot
            else -> appImportDir
        }
    }

    var currentDir by remember { mutableStateOf(initialDir) }
    var onlyShowJs by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var jsCountInDir by remember { mutableIntStateOf(0) }
    var dirReadable by remember { mutableStateOf(true) }
    var importing by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf("") }
    var statusIsError by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            hasPermission = hasExternalStoragePermission(context)
            refreshTick += 1
        }
    }

    LaunchedEffect(currentDir, onlyShowJs, refreshTick) {
        val (readable, list, jsCount) = withContext(Dispatchers.IO) {
            val rawFiles = runCatching { currentDir.listFiles() }.getOrNull()
            if (rawFiles == null) {
                Triple(false, emptyList<File>(), 0)
            } else {
                val jsFiles = rawFiles.count { it.isFile && it.name.endsWith(".js", ignoreCase = true) }
                val filtered = rawFiles
                    .filter { f ->
                        if (f.name.startsWith(".")) return@filter false
                        if (f.isDirectory) true
                        else if (onlyShowJs) f.name.endsWith(".js", ignoreCase = true)
                        else true
                    }
                    .sortedWith(
                        compareByDescending<File> { it.isDirectory }
                            .thenByDescending { it.name.endsWith(".js", ignoreCase = true) }
                            .thenBy { it.name.lowercase() }
                    )
                Triple(true, filtered, jsFiles)
            }
        }
        dirReadable = readable
        entries = list
        jsCountInDir = jsCount
    }

    val displayPath = remember(currentDir, sdRoot, appImportDir) {
        val abs = currentDir.absolutePath
        when {
            abs == appImportDir.absolutePath -> "专属目录/import_sources"
            abs.startsWith(sdRoot.absolutePath) -> {
                val rel = abs.removePrefix(sdRoot.absolutePath).ifBlank { "/" }
                "存储$rel"
            }
            else -> abs
        }
    }

    val canGoParent = remember(currentDir, sdRoot, appImportDir) {
        val parent = currentDir.parentFile
        parent != null &&
            currentDir.absolutePath != sdRoot.absolutePath &&
            currentDir.absolutePath != appImportDir.absolutePath &&
            parent.canRead()
    }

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
                        onClick = {
                            if (!importing) {
                                if (jsCountInDir > 0) {
                                scope.launch {
                                    importing = true
                                    statusIsError = false
                                    statusBanner = "正在批量校验导入 $jsCountInDir 个 .js..."
                                    val batchRes = withContext(Dispatchers.IO) {
                                        LxSourceManager.importDirectory(currentDir)
                                    }
                                    importing = false
                                    statusIsError = batchRes.importedCount == 0 && batchRes.duplicateCount == 0 && batchRes.failedCount > 0
                                    statusBanner = batchRes.summary
                                }
                                } else {
                                    onBack()
                                }
                            }
                        },
                        enabled = !importing,
                        buttonSize = EdgeButtonSize.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = when {
                                importing -> "导入中..."
                                jsCountInDir > 0 -> "导入本目录 ($jsCountInDir)"
                                else -> "完成返回"
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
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
                                    text = "本地音源文件",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = displayPath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 快捷目录书签条（Download / Documents / Music / 专属目录 / 根目录）
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            for (bm in bookmarks) {
                                val selected = currentDir.absolutePath == bm.dir.absolutePath
                                TactileGlassButton(
                                    onClick = {
                                        statusBanner = ""
                                        currentDir = bm.dir
                                    },
                                    shape = RoundedCornerShape(50),
                                    containerColor = if (selected) MaterialTheme.colorScheme.primary else Color(0xFF171A21),
                                    borderColor = if (selected) Color.Transparent else Color(0x28FFFFFF),
                                    modifier = Modifier.height(26.dp),
                                ) {
                                    Text(
                                        text = bm.label,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else Color(0xFFD6E2F0),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    // 导入结果反馈条
                    if (importing || statusBanner.isNotBlank()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (statusIsError) MaterialTheme.colorScheme.errorContainer else Color(0xFF171D26))
                                    .border(
                                        0.8.dp,
                                        if (statusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                        RoundedCornerShape(16.dp),
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                if (importing) {
                                    QishuiLoadingRing(size = 15.dp, strokeWidth = 2.dp)
                                }
                                Text(
                                    text = statusBanner.ifBlank { "正在校验脚本..." },
                                    color = if (statusIsError) MaterialTheme.colorScheme.onErrorContainer else Color.White,
                                    fontSize = 10.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 未授予外部存储权限时给出友好授权引导 + 免权限目录兜底
                    if (!hasPermission && currentDir.absolutePath != appImportDir.absolutePath) {
                        item {
                            Card(
                                onClick = { openStoragePermissionSettings(context) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                            ) {
                                Text(
                                    text = "点此开启全部文件读取权限",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "如需直接浏览 /sdcard/Download，请授权所有文件访问；或用 ADB 执行 appops 授权，也可直接点上方「专属目录」免权限导入。",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // 过滤器开关 + 返回上级
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (canGoParent) {
                                TactileGlassButton(
                                    onClick = {
                                        currentDir.parentFile?.let { currentDir = it }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    containerColor = Color(0xFF1A1E28),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(30.dp),
                                ) {
                                    Text(
                                        text = "↑ 上级目录",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            TactileGlassButton(
                                onClick = { onlyShowJs = !onlyShowJs },
                                shape = RoundedCornerShape(14.dp),
                                containerColor = Color(0xFF171A21),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(30.dp),
                            ) {
                                Text(
                                    text = if (onlyShowJs) "筛选: 仅 .js" else "筛选: 全部文件",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    if (!dirReadable) {
                        item {
                            Card(
                                onClick = {
                                    if (!hasPermission) {
                                        openStoragePermissionSettings(context)
                                    } else {
                                        currentDir = appImportDir
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                            ) {
                                Text(
                                    text = "该目录无读取权限",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "点此去开启存储权限，或将 .js 放入 Android/data/com.qishui.watch/files/import_sources/ 后切到「专属目录」。",
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    } else if (entries.isEmpty()) {
                        item {
                            Card(
                                onClick = { refreshTick += 1 },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                ),
                            ) {
                                Text(
                                    text = "当前目录为空（点此刷新）",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (onlyShowJs) "未发现 .js 音源或子文件夹，可切其他书签或把 .js 放进此目录。" else "目录下没有任何文件。",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(
                            items = entries,
                            key = { "f_${it.absolutePath}" },
                        ) { file ->
                            val isDir = file.isDirectory
                            val isJs = !isDir && file.name.endsWith(".js", ignoreCase = true)
                            val alreadyImported = isJs && lxState.sources.any {
                                it.name.equals(file.name.removeSuffix(".js"), ignoreCase = true)
                            }
                            Card(
                                onClick = {
                                    if (!importing) {
                                        if (isDir) {
                                        statusBanner = ""
                                        currentDir = file
                                    } else if (isJs) {
                                        scope.launch {
                                            importing = true
                                            statusIsError = false
                                            statusBanner = "正在校验 ${file.name}..."
                                            val res = withContext(Dispatchers.IO) {
                                                LxSourceManager.importFromFile(file)
                                            }
                                            importing = false
                                            statusIsError = !res.ok
                                            statusBanner = res.message
                                        }
                                        } else {
                                            statusIsError = true
                                            statusBanner = "仅支持导入落雪 .js 音源文件"
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, transformationSpec),
                                transformation = SurfaceTransformation(transformationSpec),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isDir) Color(0xFF232836)
                                                else if (isJs) MaterialTheme.colorScheme.primaryContainer
                                                else Color(0xFF1C2029)
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isDir) {
                                            VectorFolderIcon(color = Color(0xFFFFCA6C), size = 16.dp)
                                        } else {
                                            VectorFileJsIcon(
                                                color = if (isJs) MaterialTheme.colorScheme.primary else Color(0xFF9AA4B2),
                                                size = 15.dp,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = file.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = if (isJs) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (alreadyImported) {
                                                AccentBadge(label = "已有")
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(1.dp))
                                        Text(
                                            text = if (isDir) "文件夹 · 点此进入" else "${formatFileSizeShort(file.length())} · 点此导入校验",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Button(
                            onClick = { refreshTick += 1 },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec),
                            transformation = SurfaceTransformation(transformationSpec),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text("刷新当前目录")
                        }
                    }
                }
            }
        }
    }
}
