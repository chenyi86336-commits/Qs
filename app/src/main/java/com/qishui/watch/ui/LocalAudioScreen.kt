package com.qishui.watch.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.qishui.watch.bridge.TrackItem
import com.qishui.watch.player.CueSheetParser
import com.qishui.watch.player.PlaybackManager
import com.qishui.watch.ui.components.VectorAlbumIcon
import com.qishui.watch.ui.components.VectorArrowBackIcon
import com.qishui.watch.ui.components.VectorPersonIcon
import com.qishui.watch.ui.components.VectorPlayIcon
import com.qishui.watch.ui.components.VectorRefreshIcon
import com.qishui.watch.ui.components.VectorSortIcon
import com.qishui.watch.ui.components.VectorWaveformIcon
import com.qishui.watch.ui.components.WatchSwipeDismissContainer
import com.qishui.watch.ui.components.WearHaptics
import com.qishui.watch.ui.components.WearInfoCard
import com.qishui.watch.ui.components.WearM3ListButton
import com.qishui.watch.ui.components.WearPageSurfaceBackdrop
import com.qishui.watch.ui.components.WearSegmentedTabRow
import com.qishui.watch.ui.components.WearToastHost
import com.qishui.watch.ui.components.WearTrackRow
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class LocalGroupMode(val label: String) {
    ALL("歌曲"),
    ARTIST("歌手"),
    ALBUM("专辑"),
}

private enum class LocalSortMode(val label: String) {
    RECENT("默认"),
    TITLE("按歌名"),
    DURATION("按时长"),
}

private fun requiredAudioPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private fun hasLocalAudioPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) return true
    return ContextCompat.checkSelfPermission(context, requiredAudioPermission()) == PackageManager.PERMISSION_GRANTED
}

private fun scanDeviceAudioTracks(context: Context): List<TrackItem> {
    val result = ArrayList<TrackItem>()
    val projection = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION,
    )
    runCatching {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            while (cursor.moveToNext() && result.size < 200) {
                val id = cursor.getLong(idIdx)
                val title = cursor.getString(titleIdx)?.trim().orEmpty().ifBlank { "未知音频" }
                val rawArtist = cursor.getString(artistIdx)?.trim().orEmpty()
                val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "未知歌手" else rawArtist
                val rawAlbum = cursor.getString(albumIdx)?.trim().orEmpty()
                val album = if (rawAlbum.isBlank() || rawAlbum == "<unknown>") "未知专辑" else rawAlbum
                val durMs = cursor.getLong(durIdx).coerceAtLeast(0L)
                if (durMs in 1..4999) continue
                val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()
                result.add(TrackItem(PlaybackManager.LOCAL_URI_PREFIX + contentUri, title, artist, album, durMs, "", false, false))
            }
        }
    }
    return result
}

private fun scanCueTracks(): List<TrackItem> {
    val sdRoot = Environment.getExternalStorageDirectory()
    val dirs = listOf(File(sdRoot, "Music"), File(sdRoot, "Download"), File(sdRoot, "Documents"))
    val all = ArrayList<TrackItem>()
    for (d in dirs) {
        if (d.exists() && d.isDirectory) all.addAll(CueSheetParser.scanCueTracksInDirectory(d, maxDepth = 3))
    }
    return all.distinctBy { it.id }
}

@Composable
fun LocalAudioScreen(
    onPlayTrack: (List<TrackItem>, Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val playback by PlaybackManager.state.collectAsState()

    var permitted by remember { mutableStateOf(hasLocalAudioPermission(context)) }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = 本地音频, 1 = CUE 分轨
    var groupMode by remember { mutableStateOf(LocalGroupMode.ALL) }
    var sortMode by remember { mutableStateOf(LocalSortMode.RECENT) }
    var selectedGroupKey by remember { mutableStateOf<String?>(null) }

    var loading by remember { mutableStateOf(false) }
    var localTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var cueTracks by remember { mutableStateOf<List<TrackItem>>(emptyList()) }
    var reloadTick by remember { mutableIntStateOf(0) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permitted = granted || hasLocalAudioPermission(context)
        if (permitted) {
            WearHaptics.confirm(view)
            reloadTick += 1
        } else {
            WearHaptics.reject(view)
            WearToastHost.show("未授予音频权限", isError = true)
        }
    }

    LaunchedEffect(permitted, reloadTick) {
        if (!permitted) return@LaunchedEffect
        loading = true
        val (loc, cue) = withContext(Dispatchers.IO) { scanDeviceAudioTracks(context) to scanCueTracks() }
        localTracks = loc
        cueTracks = cue
        loading = false
    }

    val rawList = if (activeTab == 0) localTracks else cueTracks
    val sortedList = remember(rawList, sortMode) {
        when (sortMode) {
            LocalSortMode.RECENT -> rawList
            LocalSortMode.TITLE -> rawList.sortedBy { it.name.lowercase() }
            LocalSortMode.DURATION -> rawList.sortedByDescending { it.durationMs }
        }
    }
    val groupedMap = remember(sortedList, groupMode) {
        when (groupMode) {
            LocalGroupMode.ALL -> emptyMap()
            LocalGroupMode.ARTIST -> sortedList.groupBy { it.artist.ifBlank { "未知歌手" } }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
            LocalGroupMode.ALBUM -> sortedList.groupBy { it.album.ifBlank { "未知专辑" } }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        }
    }
    val activeTracksToShow = remember(sortedList, groupedMap, selectedGroupKey, groupMode) {
        if (groupMode == LocalGroupMode.ALL) sortedList
        else if (selectedGroupKey != null) groupedMap[selectedGroupKey].orEmpty()
        else emptyList()
    }

    val listBody: @Composable (PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(
            state = listState, contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(
                        text = selectedGroupKey ?: "本地与 CUE",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (permitted && selectedGroupKey == null) {
                item {
                    WearSegmentedTabRow(
                        leftLabel = "音频 (${localTracks.size})",
                        rightLabel = "CUE (${cueTracks.size})",
                        selectedIndex = activeTab,
                        onSelect = { activeTab = it; selectedGroupKey = null },
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }

            if (!permitted) {
                // 人话权限说明（说清楚为什么需要授权、授权后能干什么）
                item {
                    WearInfoCard(
                        title = "离线听手表本地歌曲",
                        subtitle = "开启后可自动扫描手表里的 MP3 / FLAC 音频与 .cue 无损分轨文件，仅本地读取、不上传数据。",
                        highlighted = true,
                        leading = { VectorWaveformIcon(color = scheme.primary, size = 22.dp) },
                    )
                }
            } else if (loading) {
                item { Box(modifier = Modifier.padding(vertical = 18.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(modifier = Modifier.size(24.dp)) } }
            } else if (rawList.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (activeTab == 0) "未扫描到手表音频\n请把歌曲传入 Music 或 Download 目录" else "未发现 .cue 分轨文件\n请把 .cue 与整轨无损放进同一目录",
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        )
                        WearM3ListButton(
                            label = "重新扫描", highlighted = true,
                            onClick = { WearHaptics.click(view); reloadTick += 1 },
                            leadingIcon = { VectorRefreshIcon(scheme.primary, 17.dp) },
                        )
                    }
                }
            } else {
                // 若正在看某个歌手/专辑子分组，提供一键返回上一级分类
                if (selectedGroupKey != null) {
                    item {
                        WearM3ListButton(
                            label = "返回${groupMode.label}列表",
                            onClick = { selectedGroupKey = null },
                            modifier = Modifier.height(42.dp),
                            leadingIcon = { VectorArrowBackIcon(scheme.onSurface, 17.dp) },
                        )
                    }
                } else {
                    // 歌曲 / 歌手 / 专辑 3 档整理胶囊条
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            for (gm in LocalGroupMode.entries) {
                                val selected = groupMode == gm
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerLow)
                                        .clickable {
                                            if (!selected) {
                                                WearHaptics.tick(view)
                                                groupMode = gm
                                                selectedGroupKey = null
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = gm.label,
                                        color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                // 当显示曲目列表时：播放全部 + 排序 + 刷新
                if (groupMode == LocalGroupMode.ALL || selectedGroupKey != null) {
                    item {
                        Row(modifier = Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            WearM3ListButton(
                                label = "播放 (${activeTracksToShow.size})", highlighted = true,
                                onClick = { if (activeTracksToShow.isNotEmpty()) { WearHaptics.click(view); onPlayTrack(activeTracksToShow, 0) } },
                                modifier = Modifier.weight(1f).height(44.dp),
                                leadingIcon = { VectorPlayIcon(color = scheme.primary, size = 18.dp) },
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    WearHaptics.tick(view)
                                    val modes = LocalSortMode.entries
                                    sortMode = modes[(sortMode.ordinal + 1) % modes.size]
                                    WearToastHost.show("排序: ${sortMode.label}")
                                },
                                modifier = Modifier.size(44.dp),
                            ) { VectorSortIcon(color = if (sortMode != LocalSortMode.RECENT) scheme.primary else scheme.onSurface, size = 18.dp) }
                            FilledTonalIconButton(
                                onClick = { WearHaptics.click(view); reloadTick += 1 },
                                modifier = Modifier.size(44.dp),
                            ) { VectorRefreshIcon(color = scheme.onSurface, size = 18.dp) }
                        }
                    }

                    itemsIndexed(activeTracksToShow, key = { idx, t -> "${t.id}_$idx" }) { index, track ->
                        val isCurrent = playback.currentTrack?.id == track.id
                        WearTrackRow(
                            track = track, onClick = { onPlayTrack(activeTracksToShow, index) },
                            isCurrent = isCurrent, isPlaying = isCurrent && playback.isPlaying,
                            sourceBadge = if (activeTab == 1) "CUE" else null,
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                        )
                    }
                } else {
                    // 歌手 / 专辑分组目录
                    items(groupedMap.entries.toList(), key = { "grp_${groupMode.name}_${it.key}" }) { (keyName, groupTracks) ->
                        WearM3ListButton(
                            label = keyName,
                            secondaryLabel = "${groupTracks.size} 首",
                            showChevron = true,
                            onClick = { WearHaptics.click(view); selectedGroupKey = keyName },
                            transformation = SurfaceTransformation(spec), modifier = Modifier.transformedHeight(this, spec),
                            leadingIcon = {
                                if (groupMode == LocalGroupMode.ARTIST) VectorPersonIcon(scheme.primary, 18.dp)
                                else VectorAlbumIcon(scheme.primary, 18.dp)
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
            if (selectedGroupKey != null) selectedGroupKey = null
            else onBack()
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WearPageSurfaceBackdrop()
            if (!permitted) {
                ScreenScaffold(
                    scrollState = listState,
                    edgeButton = {
                        EdgeButton(
                            onClick = { permLauncher.launch(requiredAudioPermission()) },
                            buttonSize = EdgeButtonSize.Small,
                            colors = ButtonDefaults.buttonColors(scheme.primary, scheme.onPrimary),
                        ) { Text(text = "授予音频权限") }
                    },
                ) { listBody(it) }
            } else {
                ScreenScaffold(scrollState = listState) { listBody(it) }
            }
        }
    }
}
