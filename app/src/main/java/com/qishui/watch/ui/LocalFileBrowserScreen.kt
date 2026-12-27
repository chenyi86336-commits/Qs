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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.qishui.watch.ui.components.AccentBadge
import com.qishui.watch.ui.components.AmbientBackdropCanvas
import com.qishui.watch.ui.components.ObsidianGlassCard
import com.qishui.watch.ui.components.QishuiLoadingRing
import com.qishui.watch.ui.components.SectionLabelRow
import com.qishui.watch.ui.components.TactileGlassButton
import com.qishui.watch.ui.components.VectorChevronRightIcon
import com.qishui.watch.ui.components.VectorFileJsIcon
import com.qishui.watch.ui.components.VectorFolderIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DirBookmark(
    val label: String,
    val dir: File,
    val exemptFromScopedStorage: Boolean = false,
)

/**
 * Android 11+ (Wear OS 4/5/6, API 30+) 读取 /sdcard/Download 中其他 App 放进来的 .js 文件
 * 唯一有效的权限是 MANAGE_EXTERNAL_STORAGE (Environment.isExternalStorageManager())。
 * 普通 READ_EXTERNAL_STORAGE 在 Android 11+ 上会导致 listFiles() 只返回子文件夹而把 .js 全部隐藏！
 */
private fun hasAllFilesAccess(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}

private fun openAllFilesPermissionSettings(context: Context): Boolean {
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
    val mediaImportDir = remember { LxSourceManager.getMediaImportDir(context) }

    val bookmarks = remember(sdRoot, appImportDir, mediaImportDir) {
        buildList {
            if (mediaImportDir != null) {
                add(DirBookmark("媒体导入夹", mediaImportDir, exemptFromScopedStorage = true))
            }
            add(DirBookmark("Download", File(sdRoot, "Download"), exemptFromScopedStorage = false))
            add(DirBookmark("Documents", File(sdRoot, "Documents"), exemptFromScopedStorage = false))
            add(DirBookmark("Music", File(sdRoot, "Music"), exemptFromScopedStorage = false))
            add(DirBookmark("专属目录", appImportDir, exemptFromScopedStorage = true))
            add(DirBookmark("根目录", sdRoot, exemptFromScopedStorage = false))
        }
    }

    var allFilesGranted by remember { mutableStateOf(hasAllFilesAccess()) }
    val initialDir = remember(allFilesGranted) {
        val dl = File(sdRoot, "Download")
        when {
            allFilesGranted && dl.isDirectory -> dl
            mediaImportDir != null && mediaImportDir.isDirectory -> mediaImportDir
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
    var showAdbHelp by remember { mutableStateOf(false) }

    // 路径 A：原生 SAF 多文件选择器（免权限直接穿透 Android 11+ 分区存储读取 Download 等任意目录的 .js）
    val safPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            statusIsError = false
            statusBanner = "正在校验所选 ${uris.size} 个文件..."
            val batchRes = withContext(Dispatchers.IO) {
                LxSourceManager.importFromUris(context, uris)
            }
            importing = false
            statusIsError = batchRes.importedCount == 0 && batchRes.duplicateCount == 0 && batchRes.failedCount > 0
            statusBanner = batchRes.summary
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            allFilesGranted = hasAllFilesAccess()
            refreshTick += 1
        }
    }

    val isInExemptDir = remember(currentDir, appImportDir, mediaImportDir) {
        val p = currentDir.absolutePath
        p.startsWith(appImportDir.absolutePath) ||
            (mediaImportDir != null && p.startsWith(mediaImportDir.absolutePath))
    }

    val isScopedHiddenLikely = !allFilesGranted && !isInExemptDir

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

    val displayPath = remember(currentDir, sdRoot, appImportDir, mediaImportDir) {
        val abs = currentDir.absolutePath
        when {
            mediaImportDir != null && abs == mediaImportDir.absolutePath -> "Android/media/.../lx_sources (免权)"
            abs == appImportDir.absolutePath -> "Android/data/.../import_sources (免权)"
            abs.startsWith(sdRoot.absolutePath) -> {
                val rel = abs.removePrefix(sdRoot.absolutePath).ifBlank { "/" }
                "存储$rel"
            }
            else -> abs
        }
    }

    val canGoParent = remember(currentDir, sdRoot, appImportDir, mediaImportDir) {
        val parent = currentDir.parentFile
        parent != null &&
            currentDir.absolutePath != sdRoot.absolutePath &&
            currentDir.absolutePath != appImportDir.absolutePath &&
            (mediaImportDir == null || currentDir.absolutePath != mediaImportDir.absolutePath) &&
            parent.canRead()
    }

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
                            containerColor = primary,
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
                                    text = "导入本地音源",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = displayPath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 通道 1（最省心）：系统 SAF 文件选择器直选 .js（免权限，直接看见 Download 里的 .js 且支持多选）
                    item {
                        ObsidianGlassCard(
                            onClick = {
                                if (!importing) {
                                    runCatching {
                                        safPickerLauncher.launch(arrayOf("*/*"))
                                    }.onFailure {
                                        statusIsError = true
                                        statusBanner = "手表精简了系统文件选择器，请使用下方「开启全部文件权限」或把 .js 放进「媒体导入夹」"
                                    }
                                }
                            },
                            highlighted = true,
                            accentGlow = primary,
                            cornerRadius = 20.dp,
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 9.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(primary.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    VectorFileJsIcon(color = primary, size = 16.dp)
                                }
                                Spacer(modifier = Modifier.width(9.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "系统直选 .js（免权限）",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "绕过系统限制，支持多选 Download 文件",
                                        color = Color(0xFFB8C4D4),
                                        fontSize = 9.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                VectorChevronRightIcon(color = primary, size = 13.dp)
                            }
                        }
                    }

                    // 关键诊断提示：解释为何 Android 11+ 在 Download 只显示文件夹不显示 .js，并给出一键解决入口
                    if (isScopedHiddenLikely) {
                        item {
                            ObsidianGlassCard(
                                onClick = {
                                    val opened = openAllFilesPermissionSettings(context)
                                    if (!opened) {
                                        showAdbHelp = true
                                        statusIsError = true
                                        statusBanner = "手表系统隐藏了权限开关，请用下方 ADB 命令或「媒体导入夹」"
                                    }
                                },
                                highlighted = true,
                                accentGlow = Color(0xFFFFB156),
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 9.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    AccentBadge(
                                        label = "系统限制",
                                        containerColor = Color(0x3DFF9F43),
                                        contentColor = Color(0xFFFFCA7A),
                                    )
                                    Text(
                                        text = "为何看不到 .js 文件？",
                                        color = Color(0xFFFFDFAA),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "安卓 11+ 未授「全部文件权限」时，公共目录只显示文件夹。点此开启权限，或把 .js 放进免权的「媒体导入夹」。",
                                    color = Color(0xFFD6DEE9),
                                    fontSize = 9.5.sp,
                                    lineHeight = 13.sp,
                                )
                                Spacer(modifier = Modifier.height(5.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    TactileGlassButton(
                                        onClick = { showAdbHelp = !showAdbHelp },
                                        containerColor = Color(0x36FFFFFF),
                                        modifier = Modifier.height(23.dp),
                                    ) {
                                        Text(
                                            text = if (showAdbHelp) "收起 ADB 命令" else "ADB 授权命令",
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp),
                                        )
                                    }
                                    if (mediaImportDir != null) {
                                        TactileGlassButton(
                                            onClick = { currentDir = mediaImportDir },
                                            containerColor = primary.copy(alpha = 0.25f),
                                            borderColor = primary.copy(alpha = 0.50f),
                                            modifier = Modifier.height(23.dp),
                                        ) {
                                            Text(
                                                text = "去媒体导入夹",
                                                color = primary,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp),
                                            )
                                        }
                                    }
                                }
                                if (showAdbHelp) {
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Text(
                                        text = "adb shell appops set --uid com.qishui.watch MANAGE_EXTERNAL_STORAGE allow\n执行后返回本页，Download 里所有 .js 立刻可见！",
                                        color = Color(0xFF8CE6FF),
                                        fontSize = 9.sp,
                                        lineHeight = 12.sp,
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
                                    .background(if (statusIsError) MaterialTheme.colorScheme.errorContainer else Color(0xD616212E))
                                    .border(
                                        0.8.dp,
                                        if (statusIsError) MaterialTheme.colorScheme.error else primary.copy(alpha = 0.50f),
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
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // 快捷目录书签条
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
                                    containerColor = if (selected) primary else Color(0xCC181C26),
                                    borderColor = if (selected) Color.Transparent else Color(0x2AFFFFFF),
                                    modifier = Modifier.height(27.dp),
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

                    // 导航栏：返回上级 + 筛选切换
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (canGoParent) {
                                TactileGlassButton(
                                    onClick = { currentDir.parentFile?.let { currentDir = it } },
                                    shape = RoundedCornerShape(14.dp),
                                    containerColor = Color(0xCC1B202C),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(30.dp),
                                ) {
                                    Text(
                                        text = "↑ 返回上级",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            TactileGlassButton(
                                onClick = { onlyShowJs = !onlyShowJs },
                                shape = RoundedCornerShape(14.dp),
                                containerColor = Color(0xCC181C26),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(30.dp),
                            ) {
                                Text(
                                    text = if (onlyShowJs) "仅看 .js" else "全部文件",
                                    color = primary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    item {
                        SectionLabelRow(
                            title = if (isInExemptDir) "免权限目录内容" else "目录列表",
                            trailing = if (jsCountInDir > 0) "$jsCountInDir 个 .js" else "${entries.size} 项",
                        )
                    }

                    if (!dirReadable) {
                        item {
                            ObsidianGlassCard(
                                onClick = {
                                    if (!allFilesGranted) {
                                        openAllFilesPermissionSettings(context)
                                    } else {
                                        currentDir = mediaImportDir ?: appImportDir
                                    }
                                },
                                highlighted = true,
                                accentGlow = MaterialTheme.colorScheme.error,
                            ) {
                                Text(
                                    text = "该目录暂无访问权限",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "请点击顶部「系统直选 .js」或切到免权的「媒体导入夹」。",
                                    color = Color(0xFFD0D8E4),
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    } else if (entries.isEmpty()) {
                        item {
                            ObsidianGlassCard(
                                onClick = { refreshTick += 1 },
                            ) {
                                Text(
                                    text = "此目录暂无可显示的 .js（点此刷新）",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (isInExemptDir) {
                                        "用文件管理器把落雪 .js 复制到\n/sdcard/Android/media/com.qishui.watch/lx_sources/\n回到此处点刷新即可一键批量导入。"
                                    } else {
                                        "未发现 .js 或被分区存储隐藏，请点最上方「系统直选 .js」。"
                                    },
                                    color = Color(0xFF9AA4B2),
                                    fontSize = 9.5.sp,
                                    lineHeight = 13.sp,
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
                            ObsidianGlassCard(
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
                                cornerRadius = 18.dp,
                                highlighted = isJs && !alreadyImported,
                                accentGlow = if (isJs) primary else Color(0xFFFFCA6C),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isDir) Brush.linearGradient(listOf(Color(0x38FFCA6C), Color(0x18FFCA6C)))
                                                else if (isJs) Brush.linearGradient(listOf(primary.copy(alpha = 0.28f), primary.copy(alpha = 0.10f)))
                                                else Brush.linearGradient(listOf(Color(0x28FFFFFF), Color(0x12FFFFFF)))
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isDir) {
                                            VectorFolderIcon(color = Color(0xFFFFCA6C), size = 16.dp)
                                        } else {
                                            VectorFileJsIcon(
                                                color = if (isJs) primary else Color(0xFF9AA4B2),
                                                size = 15.dp,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(9.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = file.name,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = if (isJs) FontWeight.Bold else FontWeight.Medium,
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
                                            text = if (isDir) "文件夹 · 点击进入" else "${formatFileSizeShort(file.length())} · 点击校验导入",
                                            fontSize = 9.5.sp,
                                            color = Color(0xFF9AA4B2),
                                            maxLines = 1,
                                        )
                                    }
                                    if (isDir) {
                                        VectorChevronRightIcon(color = Color(0xFF7D889A), size = 13.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
